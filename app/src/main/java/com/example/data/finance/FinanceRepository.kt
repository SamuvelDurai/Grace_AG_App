package com.example.data.finance

import android.content.Context
import com.example.core.model.BelieverMember
import com.example.core.model.FinanceCalendar
import com.example.core.model.MonthlySubscription
import com.example.core.model.OfferingCategory
import com.example.core.model.OfferingTransaction
import com.example.core.model.PaymentMethod
import com.example.core.model.PaymentTransactionStatus
import com.example.core.model.SubscriptionStatus
import com.example.core.util.ChurchIdGenerator
import com.example.core.util.FirestoreProvider
import com.example.core.util.OperationType
import com.example.core.util.handleFirestoreError
import com.example.data.family.FamilyRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class FinanceRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(FirestoreProvider.getInstance(context))

  private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

  private val initialMonthKey = FinanceCalendar.currentMonthKey()
  private val initialMonthYm = FinanceCalendar.monthYmFromKey(initialMonthKey)

  private val defaultSubscriptions = mutableListOf(
    MonthlySubscription(
      subscriptionId = "sub_fam_local_member_1_$initialMonthKey",
      uid = "local_member_1",
      familyId = "fam_local_member_1",
      familyName = "David Thomas Family",
      familyMemberCount = 3,
      memberName = "David Thomas",
      membershipId = "GAG-2026-0001",
      monthKey = initialMonthKey,
      monthYear = FinanceCalendar.monthYearFromKey(initialMonthKey),
      amountDue = 500.0,
      amountPaid = 500.0,
      status = SubscriptionStatus.PAID,
      dueDate = FinanceCalendar.dueDateForMonthKey(initialMonthKey),
      paidDate = "05 ${SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date())}",
      paidByUid = "local_member_1",
      paidByName = "David Thomas",
      paymentMethod = PaymentMethod.UPI_ONLINE.name,
      receiptNumber = "REC-SUB-$initialMonthYm-0001"
    )
  )

  private val defaultOfferings = mutableListOf(
    OfferingTransaction(
      transactionId = "tx_1",
      uid = "local_member_1",
      donorName = "David Thomas",
      membershipId = "GAG-2026-0001",
      category = OfferingCategory.TITHE,
      amount = 3500.0,
      paymentMethod = PaymentMethod.UPI_ONLINE,
      status = PaymentTransactionStatus.SUCCESS,
      transactionDate = "05 ${SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date())}",
      note = "Monthly Tithe",
      receiptNumber = "REC-TITH-$initialMonthYm-0001"
    )
  )

  private val _subscriptionsFlow = MutableStateFlow<List<MonthlySubscription>>(defaultSubscriptions.toList())
  private val _offeringsFlow = MutableStateFlow<List<OfferingTransaction>>(defaultOfferings.toList())

  fun currentMonthKey(date: Date = Date()): String = FinanceCalendar.currentMonthKey(date)

  fun currentMonthYearLabel(date: Date = Date()): String = FinanceCalendar.currentMonthYearLabel(date)

  private fun todayLabel(date: Date = Date()): String =
    SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(date)

  private fun sanitizeIdSegment(raw: String): String =
    raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")

  fun subscriptionDocId(familyId: String, monthKey: String = currentMonthKey()): String =
    "sub_${sanitizeIdSegment(familyId)}_$monthKey"

  private fun MonthlySubscription.withNormalizedMonth(docId: String = subscriptionId): MonthlySubscription {
    val cleanId = subscriptionId.ifBlank { docId }
    val resolvedKey = FinanceCalendar.resolveMonthKey(
      monthKey = monthKey,
      monthYear = monthYear,
      subscriptionId = cleanId
    )
    val resolvedLabel = monthYear.trim().ifBlank {
      if (resolvedKey.isNotBlank()) FinanceCalendar.monthYearFromKey(resolvedKey) else ""
    }
    val resolvedDueDate = dueDate.trim().ifBlank {
      if (resolvedKey.isNotBlank()) FinanceCalendar.dueDateForMonthKey(resolvedKey) else ""
    }
    return copy(
      subscriptionId = cleanId,
      monthKey = resolvedKey,
      monthYear = resolvedLabel,
      dueDate = resolvedDueDate
    )
  }

  private fun isCurrentOrNewerMonth(monthKey: String): Boolean {
    val resolved = monthKey.trim()
    return resolved.isBlank() || resolved >= currentMonthKey()
  }

  fun observeSubscriptions(churchId: String = "church_main"): Flow<List<MonthlySubscription>> {
    if (auth.currentUser == null) {
      return _subscriptionsFlow.map { list ->
        list.map { it.withNormalizedMonth() }.sortedByDescending { it.resolvedMonthKey() }
      }
    }

    return db.collection("subscriptions")
      .whereEqualTo("churchId", churchId)
      .limit(500)
      .snapshots()
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(doc.id)
        }.sortedByDescending { it.resolvedMonthKey() }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "subscriptions")
        emit(emptyList())
      }
  }

  fun observeUserSubscriptions(uid: String, familyId: String = ""): Flow<List<MonthlySubscription>> {
    val cleanPrefFamily = familyId.trim()
    val effectiveFamily = cleanPrefFamily.ifBlank { if (uid.isNotBlank()) "fam_$uid" else "" }

    if (auth.currentUser == null) {
      return _subscriptionsFlow.map { list ->
        list.filter { sub ->
          if (cleanPrefFamily.isNotBlank()) {
            sub.familyId == cleanPrefFamily || (sub.familyId.isBlank() && sub.uid == uid)
          } else {
            sub.uid == uid || (effectiveFamily.isNotBlank() && sub.familyId == effectiveFamily)
          }
        }
          .map { it.withNormalizedMonth() }
          .sortedByDescending { it.resolvedMonthKey() }
      }
    }

    val byUidFlow = db.collection("subscriptions")
      .whereEqualTo("uid", uid)
      .limit(100)
      .snapshots()
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(doc.id)
        }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "subscriptions?uid=$uid")
        emit(emptyList())
      }

    if (effectiveFamily.isBlank()) {
      return byUidFlow.map { list -> list.sortedByDescending { it.resolvedMonthKey() } }
    }

    val byFamilyFlow = db.collection("subscriptions")
      .whereEqualTo("familyId", effectiveFamily)
      .limit(100)
      .snapshots()
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(doc.id)
        }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "subscriptions?familyId=$effectiveFamily")
        emit(emptyList())
      }

    return combine(byFamilyFlow, byUidFlow) { familyList, uidList ->
      val scopedUidList = if (cleanPrefFamily.isNotBlank()) {
        // When the believer belongs to a known household, avoid leaking old solo fam_<uid> bills
        uidList.filter { it.familyId == effectiveFamily || it.familyId.isBlank() }
      } else {
        uidList
      }
      (familyList + scopedUidList)
        .distinctBy { it.subscriptionId.ifBlank { "${it.familyId}_${it.resolvedMonthKey()}" } }
        .sortedByDescending { it.resolvedMonthKey() }
    }
  }

  fun observeOfferings(churchId: String = "church_main"): Flow<List<OfferingTransaction>> {
    if (auth.currentUser == null) {
      return _offeringsFlow.asStateFlow()
    }

    return db.collection("offerings")
      .whereEqualTo("churchId", churchId)
      .limit(250)
      .snapshots()
      .map { snapshot ->
        snapshot.documents
          .sortedByDescending { doc -> doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L }
          .mapNotNull { doc ->
            doc.toObject(OfferingTransaction::class.java)?.let {
              if (it.transactionId.isBlank()) it.copy(transactionId = doc.id) else it
            }
          }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "offerings")
        emit(emptyList())
      }
  }

  fun observeUserOfferings(uid: String): Flow<List<OfferingTransaction>> {
    if (auth.currentUser == null) {
      return _offeringsFlow.map { list -> list.filter { it.uid == uid } }
    }

    return db.collection("offerings")
      .whereEqualTo("uid", uid)
      .limit(100)
      .snapshots()
      .map { snapshot ->
        snapshot.documents
          .sortedByDescending { doc -> doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L }
          .mapNotNull { doc ->
            doc.toObject(OfferingTransaction::class.java)?.let {
              if (it.transactionId.isBlank()) it.copy(transactionId = doc.id) else it
            }
          }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "offerings?uid=$uid")
        emit(emptyList())
      }
  }

  /**
   * Generates at most ONE monthly subscription bill per family (grouped by effectiveFamilyId),
   * never per individual family member.
   * Returns the number of newly created family bills for the specified month.
   */
  suspend fun generateMonthlyFamilySubscriptions(
    members: List<BelieverMember>,
    amountDue: Double,
    churchId: String = "church_main",
    monthKey: String = currentMonthKey(),
    monthYear: String = currentMonthYearLabel()
  ): Result<Int> = runCatching {
    val cleanAmountDue = amountDue.coerceIn(0.0, FinanceCalendar.MAX_DUES_AMOUNT)
    val resolvedMonthKey = FinanceCalendar.resolveMonthKey(monthKey = monthKey, monthYear = monthYear)
      .ifBlank { currentMonthKey() }
    val resolvedMonthYear = monthYear.trim().ifBlank { FinanceCalendar.monthYearFromKey(resolvedMonthKey) }

    val activeMembers = members.filter {
      it.membershipStatus != "REJECTED" && it.membershipStatus != "SUSPENDED"
    }
    if (activeMembers.isEmpty()) return@runCatching 0

    // Resolve authoritative household mapping from /families so members linked into a shared family
    // NEVER receive a duplicate individual monthly bill even if their profile hasn't re-synced yet.
    val familyDocs = if (auth.currentUser != null) {
      runCatching {
        db.collection("families")
          .whereEqualTo("churchId", churchId)
          .limit(250)
          .get()
          .await()
          .documents
          .mapNotNull { doc ->
            doc.toObject(com.example.core.model.Family::class.java)?.let {
              if (it.familyId.isBlank()) it.copy(familyId = doc.id) else it
            }
          }
      }.getOrDefault(emptyList())
    } else {
      emptyList()
    }

    val familiesByDocId = familyDocs.associateBy { it.familyId }
    val families = activeMembers.groupBy { member ->
      val resolvedFam = if (familyDocs.isNotEmpty() && member.uid.isNotBlank()) {
        FamilyRepository.resolveBestFamilyForMember(familyDocs, member.uid, member.familyId)
      } else {
        null
      }
      resolvedFam?.familyId?.ifBlank { null } ?: member.effectiveFamilyId()
    }
    val dueText = FinanceCalendar.dueDateForMonthKey(resolvedMonthKey)
    val initialStatus = if (cleanAmountDue <= 0.0) SubscriptionStatus.WAIVED else SubscriptionStatus.PENDING
    var createdCount = 0

    for ((familyId, familyAccounts) in families) {
      if (familyId.isBlank()) continue
      val famDoc = familiesByDocId[familyId]
      val head = famDoc?.headUid?.takeIf { it.isNotBlank() }?.let { hUid ->
        familyAccounts.firstOrNull { it.uid == hUid }
      } ?: familyAccounts.firstOrNull { it.familyRole == "FAMILY_HEAD" } ?: familyAccounts.first()
      val totalPersons = maxOf(
        familyAccounts.size,
        famDoc?.totalHouseholdCount() ?: 0,
        head.totalFamilyMembersCount()
      )
      val docId = subscriptionDocId(familyId, resolvedMonthKey)
      val famName = famDoc?.resolvedFamilyName()?.ifBlank { null } ?: head.effectiveFamilyName()

      if (auth.currentUser == null) {
        val existsInMem = defaultSubscriptions.any {
          it.subscriptionId == docId ||
            (it.familyId == familyId && (it.resolvedMonthKey() == resolvedMonthKey || it.monthYear == resolvedMonthYear))
        }
        if (!existsInMem) {
          defaultSubscriptions.add(
            0,
            MonthlySubscription(
              subscriptionId = docId,
              churchId = churchId,
              uid = head.uid.ifBlank { head.memberId },
              familyId = familyId,
              familyName = famName,
              familyMemberCount = totalPersons,
              memberName = head.fullName,
              membershipId = head.membershipId,
              monthKey = resolvedMonthKey,
              monthYear = resolvedMonthYear,
              amountDue = cleanAmountDue,
              amountPaid = 0.0,
              status = initialStatus,
              dueDate = dueText
            )
          )
          createdCount++
        }
        continue
      }

      val docRef = db.collection("subscriptions").document(docId)
      val existingSnap = docRef.get().await()
      if (!existingSnap.exists()) {
        val payload = hashMapOf<String, Any?>(
          "subscriptionId" to docId,
          "churchId" to churchId,
          "uid" to head.uid.ifBlank { head.memberId },
          "familyId" to familyId,
          "familyName" to famName,
          "familyMemberCount" to totalPersons,
          "memberName" to head.fullName,
          "membershipId" to head.membershipId,
          "monthKey" to resolvedMonthKey,
          "monthYear" to resolvedMonthYear,
          "amountDue" to cleanAmountDue,
          "amountPaid" to 0.0,
          "status" to initialStatus.name,
          "dueDate" to dueText,
          "paidDate" to "",
          "paidByUid" to "",
          "paidByName" to "",
          "paymentMethod" to "",
          "transactionReference" to "",
          "receiptNumber" to "",
          "rejectionReason" to "",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
          docRef.set(payload).await()
          createdCount++
          runCatching {
            FamilyRepository(db).updateSharedSubscriptionStatus(
              familyId = familyId,
              status = initialStatus,
              subscriptionId = docId,
              monthYear = resolvedMonthYear,
              monthlyDuesAmount = cleanAmountDue
            )
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          handleFirestoreError(e, OperationType.CREATE, docRef.path)
          throw e
        }
      }
    }

    if (auth.currentUser == null && createdCount > 0) {
      _subscriptionsFlow.value = defaultSubscriptions.toList()
    }
    createdCount
  }

  /**
   * Believer submits payment proof (UTR/Transaction Reference or Cash handover request)
   * for their household's monthly subscription for [targetMonthKey]/[targetMonthYear].
   * Status becomes PENDING_VERIFICATION until a Pastor or Super Admin verifies the payment.
   */
  suspend fun submitFamilySubscriptionPayment(
    existingSubscriptionId: String?,
    familyId: String,
    familyName: String,
    familyMemberCount: Int,
    payerUid: String,
    payerName: String,
    membershipId: String,
    amountDue: Double,
    paymentMethod: PaymentMethod = PaymentMethod.UPI_ONLINE,
    transactionReference: String = "",
    churchId: String = "church_main",
    targetMonthKey: String = "",
    targetMonthYear: String = ""
  ): Result<MonthlySubscription> = runCatching {
    require(amountDue > 0.0) { "No dues are payable for this month." }
    require(amountDue <= FinanceCalendar.MAX_DUES_AMOUNT) { "Dues amount exceeds the allowed maximum limit." }
    val cleanRef = transactionReference.trim()
    if (paymentMethod != PaymentMethod.CASH_OFFLINE) {
      require(cleanRef.length >= 6) {
        "Enter your UPI / Bank Transaction Reference ID (minimum 6 characters)."
      }
    }

    val effectiveUid = auth.currentUser?.uid ?: payerUid
    val effectiveFamilyId = familyId.ifBlank { "fam_$effectiveUid" }
    val resolvedMonthKey = FinanceCalendar.resolveMonthKey(
      monthKey = targetMonthKey,
      monthYear = targetMonthYear,
      subscriptionId = existingSubscriptionId.orEmpty()
    ).ifBlank { currentMonthKey() }
    val resolvedMonthYear = targetMonthYear.trim().ifBlank {
      FinanceCalendar.monthYearFromKey(resolvedMonthKey)
    }
    val docId = existingSubscriptionId?.takeIf { it.isNotBlank() }
      ?: subscriptionDocId(effectiveFamilyId, resolvedMonthKey)
    val submissionRef = ChurchIdGenerator.nextSubscriptionRequestId(
      db = db,
      churchId = churchId,
      monthYm = FinanceCalendar.monthYmFromKey(resolvedMonthKey)
    )
    val today = todayLabel()
    val dueText = FinanceCalendar.dueDateForMonthKey(resolvedMonthKey)

    if (auth.currentUser != null) {
      val docRef = db.collection("subscriptions").document(docId)
      val snap = try {
        docRef.get().await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, docRef.path)
        throw e
      }

      if (snap.exists()) {
        val existing = snap.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(docId)
          ?: throw IllegalStateException("Subscription not found")
        if (existing.status == SubscriptionStatus.PAID || existing.status == SubscriptionStatus.WAIVED) {
          return@runCatching existing
        }

        val updated = existing.copy(
          monthKey = existing.resolvedMonthKey().ifBlank { resolvedMonthKey },
          monthYear = existing.resolvedMonthYear().ifBlank { resolvedMonthYear },
          amountPaid = 0.0,
          status = SubscriptionStatus.PENDING_VERIFICATION,
          paidDate = today,
          paidByUid = effectiveUid,
          paidByName = payerName.ifBlank { existing.memberName },
          paymentMethod = paymentMethod.name,
          transactionReference = cleanRef.ifBlank { "CASH_AT_OFFICE" },
          receiptNumber = existing.receiptNumber.ifBlank { submissionRef },
          rejectionReason = ""
        )

        try {
          docRef.update(
            mapOf(
              "monthKey" to updated.monthKey,
              "monthYear" to updated.monthYear,
              "amountPaid" to 0.0,
              "status" to SubscriptionStatus.PENDING_VERIFICATION.name,
              "paidDate" to today,
              "paidByUid" to updated.paidByUid,
              "paidByName" to updated.paidByName,
              "paymentMethod" to updated.paymentMethod,
              "transactionReference" to updated.transactionReference,
              "receiptNumber" to updated.receiptNumber,
              "rejectionReason" to "",
              "updatedAt" to FieldValue.serverTimestamp()
            )
          ).await()
          runCatching {
            FamilyRepository(db).updateSharedSubscriptionStatus(
              familyId = updated.familyId.ifBlank { effectiveFamilyId },
              status = SubscriptionStatus.PENDING_VERIFICATION,
              subscriptionId = updated.subscriptionId,
              monthYear = updated.monthYear,
              paidDate = today,
              paidByUid = updated.paidByUid,
              paidByName = updated.paidByName,
              monthlyDuesAmount = updated.amountDue
            )
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          handleFirestoreError(e, OperationType.UPDATE, docRef.path)
          throw e
        }
        return@runCatching updated
      }

      val sub = MonthlySubscription(
        subscriptionId = docId,
        churchId = churchId,
        uid = effectiveUid,
        familyId = effectiveFamilyId,
        familyName = familyName.ifBlank { "${payerName.ifBlank { "Member" }} Family" },
        familyMemberCount = familyMemberCount.coerceAtLeast(1),
        memberName = payerName,
        membershipId = membershipId,
        monthKey = resolvedMonthKey,
        monthYear = resolvedMonthYear,
        amountDue = amountDue,
        amountPaid = 0.0,
        status = SubscriptionStatus.PENDING_VERIFICATION,
        dueDate = dueText,
        paidDate = today,
        paidByUid = effectiveUid,
        paidByName = payerName,
        paymentMethod = paymentMethod.name,
        transactionReference = cleanRef.ifBlank { "CASH_AT_OFFICE" },
        receiptNumber = submissionRef,
        rejectionReason = ""
      )
      val payload = hashMapOf<String, Any?>(
        "subscriptionId" to sub.subscriptionId,
        "churchId" to sub.churchId,
        "uid" to sub.uid,
        "familyId" to sub.familyId,
        "familyName" to sub.familyName,
        "familyMemberCount" to sub.familyMemberCount,
        "memberName" to sub.memberName,
        "membershipId" to sub.membershipId,
        "monthKey" to sub.monthKey,
        "monthYear" to sub.monthYear,
        "amountDue" to sub.amountDue,
        "amountPaid" to 0.0,
        "status" to SubscriptionStatus.PENDING_VERIFICATION.name,
        "dueDate" to sub.dueDate,
        "paidDate" to sub.paidDate,
        "paidByUid" to sub.paidByUid,
        "paidByName" to sub.paidByName,
        "paymentMethod" to sub.paymentMethod,
        "transactionReference" to sub.transactionReference,
        "receiptNumber" to sub.receiptNumber,
        "rejectionReason" to "",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
      )
      try {
        docRef.set(payload).await()
        runCatching {
          FamilyRepository(db).updateSharedSubscriptionStatus(
            familyId = effectiveFamilyId,
            status = SubscriptionStatus.PENDING_VERIFICATION,
            subscriptionId = docId,
            monthYear = resolvedMonthYear,
            paidDate = today,
            paidByUid = effectiveUid,
            paidByName = payerName,
            monthlyDuesAmount = amountDue
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, docRef.path)
        throw e
      }
      return@runCatching sub
    }

    val existingIdx = defaultSubscriptions.indexOfFirst {
      it.subscriptionId == docId ||
        (it.familyId == effectiveFamilyId && (it.resolvedMonthKey() == resolvedMonthKey || it.monthYear == resolvedMonthYear))
    }
    if (existingIdx >= 0) {
      val existing = defaultSubscriptions[existingIdx]
      if (existing.status == SubscriptionStatus.PAID || existing.status == SubscriptionStatus.WAIVED) {
        return@runCatching existing
      }
      val updated = existing.copy(
        monthKey = existing.resolvedMonthKey().ifBlank { resolvedMonthKey },
        monthYear = existing.resolvedMonthYear().ifBlank { resolvedMonthYear },
        amountPaid = 0.0,
        status = SubscriptionStatus.PENDING_VERIFICATION,
        paidDate = today,
        paidByUid = effectiveUid,
        paidByName = payerName,
        paymentMethod = paymentMethod.name,
        transactionReference = cleanRef.ifBlank { "CASH_AT_OFFICE" },
        receiptNumber = submissionRef,
        rejectionReason = ""
      )
      defaultSubscriptions[existingIdx] = updated
      _subscriptionsFlow.value = defaultSubscriptions.toList()
      return@runCatching updated
    }

    val created = MonthlySubscription(
      subscriptionId = docId,
      churchId = churchId,
      uid = effectiveUid,
      familyId = effectiveFamilyId,
      familyName = familyName.ifBlank { "${payerName.ifBlank { "Member" }} Family" },
      familyMemberCount = familyMemberCount.coerceAtLeast(1),
      memberName = payerName,
      membershipId = membershipId,
      monthKey = resolvedMonthKey,
      monthYear = resolvedMonthYear,
      amountDue = amountDue,
      amountPaid = 0.0,
      status = SubscriptionStatus.PENDING_VERIFICATION,
      dueDate = dueText,
      paidDate = today,
      paidByUid = effectiveUid,
      paidByName = payerName,
      paymentMethod = paymentMethod.name,
      transactionReference = cleanRef.ifBlank { "CASH_AT_OFFICE" },
      receiptNumber = submissionRef,
      rejectionReason = ""
    )
    defaultSubscriptions.add(0, created)
    _subscriptionsFlow.value = defaultSubscriptions.toList()
    created
  }

  /**
   * Pastor or Super Admin verifies a submitted family payment (or collects cash in person)
   * and officially marks the household subscription as PAID.
   */
  suspend fun paySubscription(
    subscriptionId: String,
    paidByUid: String = auth.currentUser?.uid ?: "",
    paidByName: String = "",
    paymentMethod: String = PaymentMethod.CASH_OFFLINE.name
  ): Result<MonthlySubscription> = runCatching {
    val today = todayLabel()

    if (auth.currentUser != null) {
      val docRef = db.collection("subscriptions").document(subscriptionId)
      val snap = try {
        docRef.get().await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, docRef.path)
        throw e
      }

      val existing = snap.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(subscriptionId)
        ?: throw IllegalStateException("Subscription not found")

      if (existing.status == SubscriptionStatus.PAID) {
        return@runCatching existing
      }

      val receipt = ChurchIdGenerator.nextSubscriptionReceiptId(
        db = db,
        churchId = existing.churchId.ifBlank { "church_main" },
        monthYm = FinanceCalendar.monthYmFromKey(existing.resolvedMonthKey())
      )
      val payerDisplay = existing.paidByName.ifBlank { paidByName.ifBlank { existing.memberName } }
      val resolvedMethod = existing.paymentMethod.ifBlank { paymentMethod }
      val resolvedPaidByUid = existing.paidByUid.ifBlank { paidByUid.ifBlank { auth.currentUser?.uid ?: existing.uid } }
      val updated = existing.copy(
        amountPaid = existing.amountDue,
        status = SubscriptionStatus.PAID,
        paidDate = today,
        paidByUid = resolvedPaidByUid,
        paidByName = payerDisplay,
        paymentMethod = resolvedMethod,
        receiptNumber = receipt,
        rejectionReason = ""
      )

      try {
        docRef.update(
          mapOf(
            "monthKey" to updated.monthKey,
            "monthYear" to updated.monthYear,
            "amountPaid" to updated.amountPaid,
            "status" to SubscriptionStatus.PAID.name,
            "paidDate" to today,
            "paidByUid" to updated.paidByUid,
            "paidByName" to payerDisplay,
            "paymentMethod" to resolvedMethod,
            "receiptNumber" to receipt,
            "rejectionReason" to "",
            "updatedAt" to FieldValue.serverTimestamp()
          )
        ).await()
        if (updated.familyId.isNotBlank()) {
          runCatching {
            FamilyRepository(db).updateSharedSubscriptionStatus(
              familyId = updated.familyId,
              status = SubscriptionStatus.PAID,
              subscriptionId = updated.subscriptionId,
              monthYear = updated.resolvedMonthYear(),
              paidDate = today,
              paidByUid = updated.paidByUid,
              paidByName = payerDisplay,
              monthlyDuesAmount = updated.amountDue
            )
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, docRef.path)
        throw e
      }

      return@runCatching updated
    }

    val idx = defaultSubscriptions.indexOfFirst { it.subscriptionId == subscriptionId }
    if (idx != -1) {
      val existing = defaultSubscriptions[idx].withNormalizedMonth()
      if (existing.status == SubscriptionStatus.PAID) {
        return@runCatching existing
      }
      val receipt = ChurchIdGenerator.nextSubscriptionReceiptId(
        db = db,
        churchId = existing.churchId.ifBlank { "church_main" },
        monthYm = FinanceCalendar.monthYmFromKey(existing.resolvedMonthKey())
      )
      val payerDisplay = existing.paidByName.ifBlank { paidByName.ifBlank { existing.memberName } }
      val updated = existing.copy(
        amountPaid = existing.amountDue,
        status = SubscriptionStatus.PAID,
        paidDate = today,
        paidByUid = existing.paidByUid.ifBlank { paidByUid.ifBlank { existing.uid } },
        paidByName = payerDisplay,
        paymentMethod = existing.paymentMethod.ifBlank { paymentMethod },
        receiptNumber = receipt,
        rejectionReason = ""
      )
      defaultSubscriptions[idx] = updated
      _subscriptionsFlow.value = defaultSubscriptions.toList()
      updated
    } else {
      throw IllegalStateException("Subscription not found")
    }
  }

  /**
   * Pastor or Super Admin rejects an unverified payment claim and returns the bill to PENDING.
   */
  suspend fun rejectSubscriptionPayment(
    subscriptionId: String,
    reason: String = "Payment could not be verified. Please verify your UTR / reference ID and resubmit."
  ): Result<MonthlySubscription> = runCatching {
    val cleanReason = reason.trim().take(240)
    if (auth.currentUser != null) {
      val docRef = db.collection("subscriptions").document(subscriptionId)
      val snap = docRef.get().await()
      val existing = snap.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(subscriptionId)
        ?: throw IllegalStateException("Subscription not found")
      val updated = existing.copy(
        amountPaid = 0.0,
        status = SubscriptionStatus.PENDING,
        paidDate = "",
        paidByUid = "",
        paidByName = "",
        paymentMethod = "",
        transactionReference = "",
        receiptNumber = "",
        rejectionReason = cleanReason
      )
      docRef.update(
        mapOf(
          "amountPaid" to 0.0,
          "status" to SubscriptionStatus.PENDING.name,
          "paidDate" to "",
          "paidByUid" to "",
          "paidByName" to "",
          "paymentMethod" to "",
          "transactionReference" to "",
          "receiptNumber" to "",
          "rejectionReason" to cleanReason,
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      if (updated.familyId.isNotBlank()) {
        runCatching {
          FamilyRepository(db).updateSharedSubscriptionStatus(
            familyId = updated.familyId,
            status = SubscriptionStatus.PENDING,
            subscriptionId = updated.subscriptionId,
            monthYear = updated.resolvedMonthYear(),
            monthlyDuesAmount = updated.amountDue
          )
        }
      }
      return@runCatching updated
    }

    val idx = defaultSubscriptions.indexOfFirst { it.subscriptionId == subscriptionId }
    if (idx != -1) {
      val updated = defaultSubscriptions[idx].withNormalizedMonth().copy(
        amountPaid = 0.0,
        status = SubscriptionStatus.PENDING,
        paidDate = "",
        paidByUid = "",
        paidByName = "",
        paymentMethod = "",
        transactionReference = "",
        receiptNumber = "",
        rejectionReason = cleanReason
      )
      defaultSubscriptions[idx] = updated
      _subscriptionsFlow.value = defaultSubscriptions.toList()
      updated
    } else {
      throw IllegalStateException("Subscription not found")
    }
  }

  /**
   * Pastor or Super Admin waives a household's monthly due (e.g. hardship / pastoral exemption).
   */
  suspend fun waiveSubscription(
    subscriptionId: String,
    note: String = "Waived by church office"
  ): Result<MonthlySubscription> = runCatching {
    val cleanNote = note.trim().ifBlank { "Waived by church office" }.take(120)
    val today = todayLabel()
    if (auth.currentUser != null) {
      val docRef = db.collection("subscriptions").document(subscriptionId)
      val snap = docRef.get().await()
      val existing = snap.toObject(MonthlySubscription::class.java)?.withNormalizedMonth(subscriptionId)
        ?: throw IllegalStateException("Subscription not found")
      if (existing.status == SubscriptionStatus.PAID) {
        return@runCatching existing
      }
      val updated = existing.copy(
        amountPaid = 0.0,
        status = SubscriptionStatus.WAIVED,
        paidDate = today,
        paidByName = cleanNote,
        paymentMethod = "WAIVED",
        rejectionReason = ""
      )
      docRef.update(
        mapOf(
          "amountPaid" to 0.0,
          "status" to SubscriptionStatus.WAIVED.name,
          "paidDate" to today,
          "paidByName" to cleanNote,
          "paymentMethod" to "WAIVED",
          "rejectionReason" to "",
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      if (updated.familyId.isNotBlank()) {
        runCatching {
          FamilyRepository(db).updateSharedSubscriptionStatus(
            familyId = updated.familyId,
            status = SubscriptionStatus.WAIVED,
            subscriptionId = updated.subscriptionId,
            monthYear = updated.resolvedMonthYear(),
            monthlyDuesAmount = updated.amountDue
          )
        }
      }
      return@runCatching updated
    }

    val idx = defaultSubscriptions.indexOfFirst { it.subscriptionId == subscriptionId }
    if (idx != -1) {
      val existing = defaultSubscriptions[idx].withNormalizedMonth()
      if (existing.status == SubscriptionStatus.PAID) return@runCatching existing
      val updated = existing.copy(
        amountPaid = 0.0,
        status = SubscriptionStatus.WAIVED,
        paidDate = today,
        paidByName = cleanNote,
        paymentMethod = "WAIVED",
        rejectionReason = ""
      )
      defaultSubscriptions[idx] = updated
      _subscriptionsFlow.value = defaultSubscriptions.toList()
      updated
    } else {
      throw IllegalStateException("Subscription not found")
    }
  }

  /**
   * Believer submits an offering transfer/handover request.
   * Created as PENDING until verified by a Pastor or Super Admin.
   */
  suspend fun submitOffering(
    uid: String,
    donorName: String,
    membershipId: String,
    category: OfferingCategory,
    amount: Double,
    paymentMethod: PaymentMethod,
    note: String,
    transactionReference: String = "",
    churchId: String = "church_main"
  ): Result<OfferingTransaction> = runCatching {
    require(amount > 0.0) { "Offering amount must be greater than zero." }
    require(amount <= FinanceCalendar.MAX_OFFERING_AMOUNT) {
      "Maximum single offering amount is ₹1,00,00,000."
    }
    val cleanRef = transactionReference.trim()
    if (paymentMethod != PaymentMethod.CASH_OFFLINE) {
      require(cleanRef.length >= 6) {
        "Enter your UPI / Bank Transaction Reference ID (minimum 6 characters)."
      }
    }

    val effectiveUid = auth.currentUser?.uid ?: uid
    val trackingId = ChurchIdGenerator.nextOfferingRequestId(db, churchId, category)
    val tx = OfferingTransaction(
      transactionId = UUID.randomUUID().toString(),
      churchId = churchId,
      uid = effectiveUid,
      donorName = donorName,
      membershipId = membershipId,
      category = category,
      amount = amount,
      paymentMethod = paymentMethod,
      status = PaymentTransactionStatus.PENDING,
      transactionDate = todayLabel(),
      note = note.trim(),
      transactionReference = cleanRef.ifBlank { "CASH_AT_OFFICE" },
      receiptNumber = trackingId
    )
    defaultOfferings.add(0, tx)
    _offeringsFlow.value = defaultOfferings.toList()

    if (auth.currentUser != null) {
      val docRef = db.collection("offerings").document(tx.transactionId)
      val payload = hashMapOf<String, Any?>(
        "transactionId" to tx.transactionId,
        "churchId" to churchId,
        "uid" to effectiveUid,
        "donorName" to donorName,
        "membershipId" to membershipId,
        "category" to category.name,
        "amount" to amount,
        "paymentMethod" to paymentMethod.name,
        "status" to PaymentTransactionStatus.PENDING.name,
        "transactionDate" to tx.transactionDate,
        "note" to tx.note,
        "transactionReference" to tx.transactionReference,
        "receiptNumber" to trackingId,
        "createdAt" to FieldValue.serverTimestamp()
      )
      try {
        docRef.set(payload).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, docRef.path)
        throw e
      }
    }
    tx
  }

  /**
   * Pastor or Super Admin verifies (SUCCESS) or rejects (FAILED) a believer's offering submission.
   */
  suspend fun verifyOfferingTransaction(
    transactionId: String,
    approve: Boolean
  ): Result<OfferingTransaction> = runCatching {
    val nextStatus = if (approve) PaymentTransactionStatus.SUCCESS else PaymentTransactionStatus.FAILED
    if (auth.currentUser != null) {
      val docRef = db.collection("offerings").document(transactionId)
      val snap = docRef.get().await()
      val existing = snap.toObject(OfferingTransaction::class.java)
        ?: throw IllegalStateException("Offering transaction not found")
      val verifiedReceipt = if (approve) {
        ChurchIdGenerator.nextOfferingReceiptId(db, existing.churchId.ifBlank { "church_main" }, existing.category)
      } else {
        existing.receiptNumber
      }
      docRef.update(
        mapOf(
          "status" to nextStatus.name,
          "receiptNumber" to verifiedReceipt,
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      return@runCatching existing.copy(status = nextStatus, receiptNumber = verifiedReceipt)
    }

    val idx = defaultOfferings.indexOfFirst { it.transactionId == transactionId }
    if (idx != -1) {
      val existing = defaultOfferings[idx]
      val verifiedReceipt = if (approve) {
        ChurchIdGenerator.nextOfferingReceiptId(db, existing.churchId.ifBlank { "church_main" }, existing.category)
      } else {
        existing.receiptNumber
      }
      val updated = existing.copy(status = nextStatus, receiptNumber = verifiedReceipt)
      defaultOfferings[idx] = updated
      _offeringsFlow.value = defaultOfferings.toList()
      updated
    } else {
      throw IllegalStateException("Offering transaction not found")
    }
  }
}
