package com.example.data.family

import android.content.Context
import com.example.core.model.BelieverMember
import com.example.core.model.Family
import com.example.core.model.FamilyMemberEntry
import com.example.core.model.MonthlySubscription
import com.example.core.model.SubscriptionStatus
import com.example.core.util.FirestoreProvider
import com.example.core.util.OperationType
import com.example.core.util.handleFirestoreError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class FamilyRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(FirestoreProvider.getInstance(context))

  private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

  private val inMemoryFamilies = mutableListOf(
    Family(
      familyId = "fam_local_member_1",
      churchId = "church_main",
      familyName = "David Thomas Family",
      headUid = "local_member_1",
      headMemberId = "mem_1",
      headName = "David Thomas",
      headPhone = "9876543210",
      address = "42, Cross Street, Chennai",
      dependentMembers = listOf(
        FamilyMemberEntry(
          id = "dep_1",
          name = "Rachel Thomas",
          relationship = "Spouse",
          gender = "Female",
          baptismStatus = "BAPTIZED"
        ),
        FamilyMemberEntry(
          id = "dep_2",
          name = "Daniel Thomas",
          relationship = "Son",
          gender = "Male",
          baptismStatus = "NOT_BAPTIZED"
        )
      ),
      linkedMemberUids = listOf("local_member_1"),
      sharedSubscriptionStatus = SubscriptionStatus.PAID,
      lastSubscriptionId = "sub_fam_local_member_1_2026_11",
      lastPaidByUid = "local_member_1",
      lastPaidByName = "David Thomas",
      monthlyDuesAmount = 500.0
    )
  )

  private val _familiesFlow = MutableStateFlow<List<Family>>(inMemoryFamilies.toList())

  fun observeAllFamilies(churchId: String = "church_main"): Flow<List<Family>> {
    if (auth.currentUser == null) {
      return _familiesFlow.asStateFlow()
    }
    return db.collection("families")
      .whereEqualTo("churchId", churchId)
      .limit(250)
      .snapshots()
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(Family::class.java)?.let {
            if (it.familyId.isBlank()) it.copy(familyId = doc.id) else it
          }
        }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "families")
        emit(emptyList())
      }
  }

  fun observeFamilyById(familyId: String): Flow<Family?> {
    val cleanId = familyId.trim()
    if (cleanId.isBlank()) {
      return MutableStateFlow(null)
    }
    if (auth.currentUser == null) {
      return _familiesFlow.map { list -> list.find { it.familyId == cleanId } }
    }

    val docRef = db.collection("families").document(cleanId)
    return docRef.snapshots()
      .map { snapshot ->
        if (snapshot.exists()) {
          snapshot.toObject(Family::class.java)?.let {
            if (it.familyId.isBlank()) it.copy(familyId = snapshot.id) else it
          }
        } else {
          null
        }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.GET, docRef.path)
        emit(null)
      }
  }

  fun observeFamilyForMember(uid: String, fallbackFamilyId: String = ""): Flow<Family?> {
    val cleanUid = uid.trim()
    if (cleanUid.isBlank()) {
      return observeFamilyById(fallbackFamilyId)
    }
    if (auth.currentUser == null) {
      return _familiesFlow.map { list ->
        pickBestFamilyForMember(list, cleanUid, fallbackFamilyId)
      }
    }

    return db.collection("families")
      .whereArrayContains("linkedMemberUids", cleanUid)
      .limit(10)
      .snapshots()
      .map { snapshot ->
        val matches = snapshot.documents.mapNotNull { doc ->
          doc.toObject(Family::class.java)?.let {
            if (it.familyId.isBlank()) it.copy(familyId = doc.id) else it
          }
        }
        pickBestFamilyForMember(matches, cleanUid, fallbackFamilyId)
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "families?linkedMemberUids=$cleanUid")
        emit(null)
      }
  }

  private fun pickBestFamilyForMember(
    candidates: List<Family>,
    uid: String,
    fallbackFamilyId: String
  ): Family? = resolveBestFamilyForMember(candidates, uid, fallbackFamilyId)

  companion object {
    fun resolveBestFamilyForMember(
      candidates: List<Family>,
      uid: String,
      preferredFamilyId: String = ""
    ): Family? {
      val cleanUid = uid.trim()
      val cleanPref = preferredFamilyId.trim()
      val matching = candidates.filter { fam ->
        (cleanUid.isNotBlank() && (fam.headUid == cleanUid || fam.linkedMemberUids.contains(cleanUid))) ||
          (cleanPref.isNotBlank() && fam.familyId == cleanPref)
      }
      if (matching.isEmpty()) return null

      // 1. Prefer a shared household where this member joined under another Head
      val joinedShared = matching.filter { fam ->
        cleanUid.isNotBlank() && fam.headUid.isNotBlank() && fam.headUid != cleanUid && fam.linkedMemberUids.contains(cleanUid)
      }
      if (joinedShared.isNotEmpty()) {
        return joinedShared.firstOrNull { it.familyId == cleanPref }
          ?: joinedShared.maxByOrNull { it.totalHouseholdCount() }
      }

      // 2. Next prefer a multi-member household (even if this member is the Head)
      val multiMember = matching.filter { fam ->
        fam.totalHouseholdCount() > 1 || fam.dependentMembers.isNotEmpty() || fam.linkedMemberUids.distinct().size > 1
      }
      if (multiMember.isNotEmpty()) {
        return multiMember.firstOrNull { it.familyId == cleanPref }
          ?: multiMember.maxByOrNull { it.totalHouseholdCount() }
      }

      // 3. Fallback to explicit preferredFamilyId or first match
      return matching.firstOrNull { cleanPref.isNotBlank() && it.familyId == cleanPref }
        ?: matching.first()
    }
  }

  suspend fun getFamilyById(familyId: String): Family? {
    val cleanId = familyId.trim()
    if (cleanId.isBlank()) return null
    if (auth.currentUser == null) {
      return inMemoryFamilies.find { it.familyId == cleanId }
    }
    val docRef = db.collection("families").document(cleanId)
    return try {
      val snapshot = docRef.get().await()
      if (snapshot.exists()) {
        snapshot.toObject(Family::class.java)?.let {
          if (it.familyId.isBlank()) it.copy(familyId = snapshot.id) else it
        }
      } else {
        null
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, docRef.path)
      null
    }
  }

  suspend fun upsertFamily(family: Family): Result<Family> = runCatching {
    val callerUid = auth.currentUser?.uid ?: ""
    val effectiveHeadUid = family.headUid.ifBlank { callerUid }
    val resolvedId = family.familyId.ifBlank {
      if (effectiveHeadUid.isNotBlank()) "fam_$effectiveHeadUid" else "fam_${UUID.randomUUID().toString().take(8)}"
    }
    val normalizedDependents = family.dependentMembers.map { entry ->
      entry.copy(
        id = entry.id.ifBlank { UUID.randomUUID().toString().take(8) },
        name = entry.name.trim(),
        relationship = entry.relationship.trim().ifBlank { "Family Member" },
        dateOfBirth = entry.dateOfBirth.trim(),
        gender = entry.gender.trim(),
        baptismStatus = entry.baptismStatus.ifBlank { "NOT_BAPTIZED" },
        phoneNumber = entry.phoneNumber.trim(),
        linkedUid = entry.linkedUid.trim(),
        membershipId = entry.membershipId.trim(),
        profilePhotoUrl = entry.profilePhotoUrl
      )
    }
    val linkedFromEntries = normalizedDependents.mapNotNull { it.linkedUid.takeIf { uid -> uid.isNotBlank() } }
    val normalizedLinked = (family.linkedMemberUids + effectiveHeadUid + linkedFromEntries)
      .filter { it.isNotBlank() }
      .distinct()

    val normalized = family.copy(
      familyId = resolvedId,
      churchId = family.churchId.ifBlank { "church_main" },
      familyName = family.familyName.trim().ifBlank {
        if (family.headName.isNotBlank()) "${family.headName.trim()} Family" else "Church Family"
      },
      headUid = effectiveHeadUid,
      dependentMembers = normalizedDependents,
      linkedMemberUids = normalizedLinked
    )

    val existingIdx = inMemoryFamilies.indexOfFirst { it.familyId == resolvedId }
    if (existingIdx >= 0) {
      inMemoryFamilies[existingIdx] = normalized
    } else {
      inMemoryFamilies.add(0, normalized)
    }
    _familiesFlow.value = inMemoryFamilies.toList()

    if (auth.currentUser != null) {
      val docRef = db.collection("families").document(resolvedId)
      val serializedDependents = normalized.dependentMembers.map { entry ->
        mapOf(
          "id" to entry.id,
          "name" to entry.name,
          "relationship" to entry.relationship,
          "dateOfBirth" to entry.dateOfBirth,
          "gender" to entry.gender,
          "baptismStatus" to entry.baptismStatus,
          "phoneNumber" to entry.phoneNumber,
          "linkedUid" to entry.linkedUid,
          "membershipId" to entry.membershipId,
          "profilePhotoUrl" to entry.profilePhotoUrl
        )
      }
      val payload = hashMapOf<String, Any?>(
        "familyId" to normalized.familyId,
        "churchId" to normalized.churchId,
        "familyName" to normalized.familyName,
        "headUid" to normalized.headUid,
        "headMemberId" to normalized.headMemberId,
        "headName" to normalized.headName,
        "headPhone" to normalized.headPhone,
        "address" to normalized.address,
        "dependentMembers" to serializedDependents,
        "linkedMemberUids" to normalized.linkedMemberUids,
        "sharedSubscriptionStatus" to normalized.sharedSubscriptionStatus.name,
        "lastSubscriptionId" to normalized.lastSubscriptionId,
        "lastPaidMonthYear" to normalized.lastPaidMonthYear,
        "lastPaidDate" to normalized.lastPaidDate,
        "lastPaidByUid" to normalized.lastPaidByUid,
        "lastPaidByName" to normalized.lastPaidByName,
        "monthlyDuesAmount" to normalized.monthlyDuesAmount,
        "updatedAt" to FieldValue.serverTimestamp()
      )
      if (existingIdx < 0) {
        payload["createdAt"] = FieldValue.serverTimestamp()
      }
      try {
        docRef.set(payload, SetOptions.merge()).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, docRef.path)
        throw e
      }
    }

    normalized
  }

  suspend fun addDependentMember(
    familyId: String,
    member: FamilyMemberEntry
  ): Result<Family> = runCatching {
    require(member.name.isNotBlank()) { "Dependent member name is required" }
    val existing = getFamilyById(familyId) ?: Family(familyId = familyId)
    val entry = member.copy(
      id = member.id.ifBlank { UUID.randomUUID().toString().take(8) },
      name = member.name.trim(),
      relationship = member.relationship.trim().ifBlank { "Family Member" }
    )
    val updatedList = existing.dependentMembers.filterNot {
      it.id == entry.id || (entry.linkedUid.isNotBlank() && it.linkedUid == entry.linkedUid)
    } + entry
    upsertFamily(existing.copy(dependentMembers = updatedList)).getOrThrow()
  }

  suspend fun connectBelieverToFamily(
    familyId: String,
    targetMember: BelieverMember,
    relationshipRole: String,
    makeHead: Boolean = false,
    defaultHeadMember: BelieverMember? = null
  ): Result<Family> = runCatching {
    require(targetMember.uid.isNotBlank()) { "Selected believer account has no user ID." }
    val cleanRole = relationshipRole.trim().ifBlank { "Family Member" }
    val existing = getFamilyById(familyId) ?: Family(
      familyId = familyId,
      churchId = targetMember.churchId.ifBlank { defaultHeadMember?.churchId ?: "church_main" },
      familyName = defaultHeadMember?.effectiveFamilyName() ?: targetMember.effectiveFamilyName(),
      headUid = defaultHeadMember?.uid ?: "",
      headMemberId = defaultHeadMember?.memberId ?: "",
      headName = defaultHeadMember?.fullName ?: "",
      headPhone = defaultHeadMember?.phoneNumber ?: "",
      address = defaultHeadMember?.address ?: ""
    )

    val promoteToHead = makeHead || cleanRole.equals("Head", ignoreCase = true)
    val previousHeadUid = existing.headUid
    val targetNameNorm = targetMember.fullName.trim()
    val targetPhoneDigits = targetMember.phoneNumber.filter { it.isDigit() }.takeLast(10)
    val matchedManualEntry = existing.dependentMembers.firstOrNull { entry ->
      entry.linkedUid.isBlank() && (
        (targetNameNorm.isNotBlank() && entry.name.trim().equals(targetNameNorm, ignoreCase = true)) ||
          (targetPhoneDigits.length >= 10 && entry.phoneNumber.filter { it.isDigit() }.takeLast(10) == targetPhoneDigits)
        )
    }
    val effectiveRole = when {
      promoteToHead -> "Head"
      cleanRole.equals("Family Member", ignoreCase = true) && !matchedManualEntry?.relationship.isNullOrBlank() ->
        matchedManualEntry!!.relationship.trim()
      else -> cleanRole
    }
    val targetEntry = FamilyMemberEntry(
      id = "linked_${targetMember.uid}",
      name = targetMember.fullName.ifBlank { matchedManualEntry?.name ?: "Church Member" },
      relationship = effectiveRole,
      dateOfBirth = targetMember.dateOfBirth.ifBlank { matchedManualEntry?.dateOfBirth ?: "" },
      gender = targetMember.gender.ifBlank { matchedManualEntry?.gender ?: "" },
      baptismStatus = targetMember.baptismStatus.ifBlank { matchedManualEntry?.baptismStatus ?: "NOT_BAPTIZED" },
      phoneNumber = targetMember.phoneNumber.ifBlank { matchedManualEntry?.phoneNumber ?: "" },
      linkedUid = targetMember.uid,
      membershipId = targetMember.membershipId.ifBlank { matchedManualEntry?.membershipId ?: "" },
      profilePhotoUrl = targetMember.profilePhotoUrl.ifBlank { matchedManualEntry?.profilePhotoUrl ?: "" }
    )

    val baseList = existing.dependentMembers
      .filterNot {
        it.linkedUid == targetMember.uid ||
          (matchedManualEntry != null && it.id == matchedManualEntry.id) ||
          (targetMember.membershipId.isNotBlank() && it.membershipId == targetMember.membershipId) ||
          (promoteToHead && it.relationship.equals("Head", ignoreCase = true) && it.linkedUid != targetMember.uid)
      }
      .toMutableList()

    // When transferring Head to another connected member, preserve the former Head in the roster
    if (promoteToHead &&
      previousHeadUid.isNotBlank() &&
      previousHeadUid != targetMember.uid &&
      baseList.none { it.linkedUid == previousHeadUid }
    ) {
      baseList.add(
        FamilyMemberEntry(
          id = "linked_$previousHeadUid",
          name = existing.headName.ifBlank { defaultHeadMember?.fullName ?: "Former Head" },
          relationship = "Family Member",
          phoneNumber = existing.headPhone.ifBlank { defaultHeadMember?.phoneNumber ?: "" },
          baptismStatus = defaultHeadMember?.baptismStatus ?: "BAPTIZED",
          linkedUid = previousHeadUid,
          membershipId = defaultHeadMember?.membershipId ?: "",
          profilePhotoUrl = defaultHeadMember?.profilePhotoUrl ?: ""
        )
      )
    }

    if (!promoteToHead || targetMember.uid != previousHeadUid) {
      // Keep non-head connected accounts in dependentMembers; if promoted head replaces old head,
      // head metadata sits in headUid/headName and doesn't duplicate if head isn't in dependentMembers.
      if (!promoteToHead) {
        baseList.add(targetEntry)
      }
    }

    val updatedLinked = (existing.linkedMemberUids + targetMember.uid + existing.headUid)
      .filter { it.isNotBlank() }
      .distinct()

    val updatedFamily = existing.copy(
      headUid = if (promoteToHead || existing.headUid.isBlank()) targetMember.uid else existing.headUid,
      headMemberId = if (promoteToHead || existing.headMemberId.isBlank()) targetMember.memberId else existing.headMemberId,
      headName = if (promoteToHead || existing.headName.isBlank()) targetMember.fullName else existing.headName,
      headPhone = if (promoteToHead || existing.headPhone.isBlank()) targetMember.phoneNumber else existing.headPhone,
      dependentMembers = baseList,
      linkedMemberUids = updatedLinked
    )

    val saved = upsertFamily(updatedFamily).getOrThrow()

    // Always detach target member from any stale solo or previous family so no duplicate households remain
    runCatching {
      detachMemberFromOtherFamilies(
        memberUid = targetMember.uid,
        keepFamilyId = saved.familyId,
        churchId = saved.churchId
      )
    }

    // Best-effort Pastor/Admin cross-user sync (silently ignored when executed by a regular Family Head,
    // whose relative adopts the familyId & cleans up their own solo family automatically on load).
    if (auth.currentUser != null) {
      runCatching {
        db.collection("users").document(targetMember.uid).update(
          mapOf(
            "familyId" to saved.familyId,
            "updatedAt" to FieldValue.serverTimestamp()
          )
        ).await()
        val memberDocId = targetMember.memberId.ifBlank { "mem_${targetMember.uid}" }
        db.collection("believers").document(memberDocId).set(
          mapOf(
            "familyId" to saved.familyId,
            "familyName" to saved.resolvedFamilyName(),
            "familyRole" to if (saved.headUid == targetMember.uid) "FAMILY_HEAD" else "FAMILY_MEMBER",
            "updatedAt" to FieldValue.serverTimestamp()
          ),
          SetOptions.merge()
        ).await()
        syncLookupFamilyReference(
          membershipId = targetMember.membershipId,
          phoneNumber = targetMember.phoneNumber,
          familyId = saved.familyId,
          familyName = saved.resolvedFamilyName()
        )
      }
    }

    saved
  }

  /**
   * Removes [memberUid] from every other Family document except [keepFamilyId].
   * If an old family becomes empty (solo household with no other linked members or dependents),
   * that ghost family document is deleted completely.
   */
  suspend fun detachMemberFromOtherFamilies(
    memberUid: String,
    keepFamilyId: String,
    churchId: String = "church_main"
  ) {
    val cleanUid = memberUid.trim()
    val cleanKeep = keepFamilyId.trim()
    if (cleanUid.isBlank()) return

    // In-memory cleanup
    val inMemIterator = inMemoryFamilies.iterator()
    var memChanged = false
    val memUpdates = mutableListOf<Pair<Int, Family>>()
    while (inMemIterator.hasNext()) {
      val fam = inMemIterator.next()
      if (fam.familyId == cleanKeep) continue
      val involves = fam.headUid == cleanUid ||
        fam.linkedMemberUids.contains(cleanUid) ||
        fam.dependentMembers.any { it.linkedUid == cleanUid }
      if (!involves) continue
      val nextLinked = fam.linkedMemberUids.filter { it.isNotBlank() && it != cleanUid }.distinct()
      val nextDeps = fam.dependentMembers.filterNot { it.linkedUid == cleanUid }
      if (nextLinked.isEmpty() && nextDeps.isEmpty()) {
        inMemIterator.remove()
        memChanged = true
      } else {
        val nextHead = if (fam.headUid == cleanUid) nextLinked.firstOrNull().orEmpty() else fam.headUid
        val nextHeadEntry = nextDeps.firstOrNull { it.linkedUid == nextHead }
        val updatedFam = fam.copy(
          headUid = nextHead,
          headName = if (fam.headUid == cleanUid) (nextHeadEntry?.name ?: fam.headName) else fam.headName,
          headPhone = if (fam.headUid == cleanUid) (nextHeadEntry?.phoneNumber ?: "") else fam.headPhone,
          dependentMembers = nextDeps.filterNot { it.linkedUid.isNotBlank() && it.linkedUid == nextHead },
          linkedMemberUids = nextLinked
        )
        memUpdates.add(inMemoryFamilies.indexOf(fam) to updatedFam)
      }
    }
    memUpdates.forEach { (idx, fam) ->
      if (idx in inMemoryFamilies.indices) {
        inMemoryFamilies[idx] = fam
        memChanged = true
      }
    }
    if (memChanged) {
      _familiesFlow.value = inMemoryFamilies.toList()
    }

    if (auth.currentUser == null) return

    val candidateFamilies = linkedMapOf<String, Family>()

    // 1. Direct check on default solo doc fam_<uid>
    val soloId = "fam_$cleanUid"
    if (soloId != cleanKeep) {
      runCatching {
        val snap = db.collection("families").document(soloId).get().await()
        if (snap.exists()) {
          snap.toObject(Family::class.java)?.let {
            candidateFamilies[snap.id] = if (it.familyId.isBlank()) it.copy(familyId = snap.id) else it
          }
        }
      }
    }

    // 2. Query any family where linkedMemberUids contains memberUid
    runCatching {
      val snap = db.collection("families")
        .whereArrayContains("linkedMemberUids", cleanUid)
        .limit(10)
        .get()
        .await()
      snap.documents.forEach { doc ->
        if (doc.id != cleanKeep) {
          doc.toObject(Family::class.java)?.let {
            candidateFamilies[doc.id] = if (it.familyId.isBlank()) it.copy(familyId = doc.id) else it
          }
        }
      }
    }

    // 3. Process each stale family
    for ((docId, oldFam) in candidateFamilies) {
      if (docId == cleanKeep) continue
      val nextLinked = oldFam.linkedMemberUids.filter { it.isNotBlank() && it != cleanUid }.distinct()
      val nextDeps = oldFam.dependentMembers.filterNot { it.linkedUid == cleanUid }
      val docRef = db.collection("families").document(docId)
      if (nextLinked.isEmpty() && nextDeps.isEmpty()) {
        runCatching { docRef.delete().await() }
      } else {
        val nextHeadUid = if (oldFam.headUid == cleanUid) nextLinked.firstOrNull().orEmpty() else oldFam.headUid
        val promotedEntry = nextDeps.firstOrNull { it.linkedUid == nextHeadUid }
        val remainingDeps = nextDeps.filterNot { it.linkedUid.isNotBlank() && it.linkedUid == nextHeadUid }
        val serializedDeps = remainingDeps.map { entry ->
          mapOf(
            "id" to entry.id,
            "name" to entry.name,
            "relationship" to entry.relationship,
            "dateOfBirth" to entry.dateOfBirth,
            "gender" to entry.gender,
            "baptismStatus" to entry.baptismStatus,
            "phoneNumber" to entry.phoneNumber,
            "linkedUid" to entry.linkedUid,
            "membershipId" to entry.membershipId,
            "profilePhotoUrl" to entry.profilePhotoUrl
          )
        }
        val patch = hashMapOf<String, Any>(
          "headUid" to nextHeadUid,
          "linkedMemberUids" to nextLinked,
          "dependentMembers" to serializedDeps,
          "updatedAt" to FieldValue.serverTimestamp()
        )
        if (oldFam.headUid == cleanUid && promotedEntry != null) {
          patch["headName"] = promotedEntry.name
          patch["headMemberId"] = "mem_$nextHeadUid"
          patch["headPhone"] = promotedEntry.phoneNumber
        }
        runCatching { docRef.update(patch).await() }
      }
    }
  }

  /**
   * Allows a believer to self-join an existing church household as a non-head member
   * (e.g., Spouse, Son, Daughter, Father, Mother, Brother, Sister) and automatically removes
   * their own stale solo family document so duplicate families are never left behind.
   */
  suspend fun joinExistingFamily(
    targetFamilyId: String,
    joiningMember: BelieverMember,
    relationshipRole: String
  ): Result<Family> = runCatching {
    val cleanTargetId = targetFamilyId.trim()
    val cleanUid = joiningMember.uid.trim()
    require(cleanTargetId.isNotBlank()) { "Target family ID is required." }
    require(cleanUid.isNotBlank()) { "Your account UID is missing. Please sign in again." }
    require(cleanTargetId != "fam_$cleanUid") { "You cannot join your own solo household ID. Search for your Family Head instead." }

    val cleanRole = relationshipRole.trim()
      .takeIf { it.isNotBlank() && !it.equals("Head", ignoreCase = true) }
      ?: "Family Member"

    val memberEntry = FamilyMemberEntry(
      id = "linked_$cleanUid",
      name = joiningMember.fullName.ifBlank { "Church Member" },
      relationship = cleanRole,
      dateOfBirth = joiningMember.dateOfBirth,
      gender = joiningMember.gender,
      baptismStatus = joiningMember.baptismStatus.ifBlank { "NOT_BAPTIZED" },
      phoneNumber = joiningMember.phoneNumber,
      linkedUid = cleanUid,
      membershipId = joiningMember.membershipId,
      profilePhotoUrl = joiningMember.profilePhotoUrl
    )

    if (auth.currentUser == null) {
      val existing = inMemoryFamilies.firstOrNull { it.familyId == cleanTargetId }
        ?: throw IllegalStateException("That church household has not been created yet.")
      val updated = existing.copy(
        dependentMembers = existing.dependentMembers.filterNot { it.linkedUid == cleanUid } + memberEntry,
        linkedMemberUids = (existing.linkedMemberUids + cleanUid).filter { it.isNotBlank() }.distinct()
      )
      val saved = upsertFamily(updated).getOrThrow()
      detachMemberFromOtherFamilies(cleanUid, saved.familyId, saved.churchId)
      return@runCatching saved
    }

    val entryMap = mapOf(
      "id" to memberEntry.id,
      "name" to memberEntry.name,
      "relationship" to memberEntry.relationship,
      "dateOfBirth" to memberEntry.dateOfBirth,
      "gender" to memberEntry.gender,
      "baptismStatus" to memberEntry.baptismStatus,
      "phoneNumber" to memberEntry.phoneNumber,
      "linkedUid" to memberEntry.linkedUid,
      "membershipId" to memberEntry.membershipId,
      "profilePhotoUrl" to memberEntry.profilePhotoUrl
    )

    val targetRef = db.collection("families").document(cleanTargetId)
    try {
      targetRef.update(
        mapOf(
          "linkedMemberUids" to FieldValue.arrayUnion(cleanUid),
          "dependentMembers" to FieldValue.arrayUnion(entryMap),
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
      if (e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.NOT_FOUND) {
        throw IllegalStateException(
          "That member has not started a church household yet. Ask them to tap 'Start Household' in My Church Family, or ask your Pastor to link your family."
        )
      }
      handleFirestoreError(e, OperationType.UPDATE, targetRef.path)
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, targetRef.path)
      throw e
    }

    val joinedFamily = getFamilyById(cleanTargetId)
      ?: Family(familyId = cleanTargetId, churchId = joiningMember.churchId.ifBlank { "church_main" })

    // Delete any stale solo family owned by this believer
    runCatching {
      detachMemberFromOtherFamilies(cleanUid, cleanTargetId, joinedFamily.churchId)
    }

    // Update this believer's own user, believer, and lookup records to the shared family
    db.collection("users").document(cleanUid).update(
      mapOf(
        "familyId" to cleanTargetId,
        "updatedAt" to FieldValue.serverTimestamp()
      )
    ).await()

    val memberDocId = joiningMember.memberId.ifBlank { "mem_$cleanUid" }
    db.collection("believers").document(memberDocId).set(
      mapOf(
        "familyId" to cleanTargetId,
        "familyName" to joinedFamily.resolvedFamilyName(),
        "familyRole" to if (joinedFamily.headUid == cleanUid) "FAMILY_HEAD" else "FAMILY_MEMBER",
        "updatedAt" to FieldValue.serverTimestamp()
      ),
      SetOptions.merge()
    ).await()

    runCatching {
      syncLookupFamilyReference(
        membershipId = joiningMember.membershipId,
        phoneNumber = joiningMember.phoneNumber,
        familyId = cleanTargetId,
        familyName = joinedFamily.resolvedFamilyName()
      )
    }

    joinedFamily
  }

  /**
   * Allows a member to leave a family household cleanly (if they are Head with other linked
   * members, they must transfer Head first). Resets them to an Individual state with no ghost family.
   */
  suspend fun leaveFamily(
    familyId: String,
    member: BelieverMember
  ): Result<Unit> = runCatching {
    val cleanId = familyId.trim()
    val cleanUid = member.uid.trim()
    require(cleanId.isNotBlank() && cleanUid.isNotBlank()) { "Family and member IDs are required." }

    val existing = getFamilyById(cleanId) ?: throw IllegalStateException("Family record not found.")
    val otherLinked = existing.linkedMemberUids.filter { it.isNotBlank() && it != cleanUid }.distinct()
    if (existing.headUid == cleanUid && otherLinked.isNotEmpty()) {
      throw IllegalStateException("You are the Household Head. Transfer Head to another member first before leaving this family.")
    }

    val remainingDeps = existing.dependentMembers.filterNot { it.linkedUid == cleanUid }
    if (existing.headUid == cleanUid && otherLinked.isEmpty() && remainingDeps.isEmpty()) {
      deleteFamily(cleanId).getOrThrow()
    } else {
      upsertFamily(
        existing.copy(
          dependentMembers = remainingDeps,
          linkedMemberUids = otherLinked
        )
      ).getOrThrow()
    }

    if (auth.currentUser != null) {
      db.collection("users").document(cleanUid).update(
        mapOf(
          "familyId" to "",
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      val memberDocId = member.memberId.ifBlank { "mem_$cleanUid" }
      db.collection("believers").document(memberDocId).set(
        mapOf(
          "familyId" to "",
          "familyName" to "",
          "familyRole" to "INDIVIDUAL",
          "updatedAt" to FieldValue.serverTimestamp()
        ),
        SetOptions.merge()
      ).await()
      runCatching {
        syncLookupFamilyReference(
          membershipId = member.membershipId,
          phoneNumber = member.phoneNumber,
          familyId = "",
          familyName = ""
        )
      }
    }
  }

  suspend fun deleteFamily(familyId: String): Result<Unit> = runCatching {
    val cleanId = familyId.trim()
    require(cleanId.isNotBlank()) { "Family ID is required." }
    inMemoryFamilies.removeAll { it.familyId == cleanId }
    _familiesFlow.value = inMemoryFamilies.toList()
    if (auth.currentUser != null) {
      val docRef = db.collection("families").document(cleanId)
      try {
        docRef.delete().await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, docRef.path)
        throw e
      }
    }
  }

  /**
   * Pastor/Admin maintenance tool: removes stale solo/duplicate family docs for members who
   * already belong to a shared multi-member household, and re-syncs their user/believer familyId.
   */
  suspend fun cleanupDuplicateFamilies(churchId: String = "church_main"): Result<Int> = runCatching {
    val all = if (auth.currentUser == null) {
      inMemoryFamilies.filter { it.churchId == churchId }.toList()
    } else {
      db.collection("families")
        .whereEqualTo("churchId", churchId)
        .limit(250)
        .get()
        .await()
        .documents
        .mapNotNull { doc ->
          doc.toObject(Family::class.java)?.let {
            if (it.familyId.isBlank()) it.copy(familyId = doc.id) else it
          }
        }
    }

    // Map each uid to all families containing them
    val uidToFamilies = mutableMapOf<String, MutableList<Family>>()
    all.forEach { fam ->
      val uids = (fam.linkedMemberUids + fam.headUid).filter { it.isNotBlank() }.distinct()
      uids.forEach { uid ->
        uidToFamilies.getOrPut(uid) { mutableListOf() }.add(fam)
      }
    }

    val deletedIds = mutableSetOf<String>()
    var cleanedCount = 0

    // 1. Delete completely empty families
    all.forEach { fam ->
      if (fam.headUid.isBlank() && fam.linkedMemberUids.isEmpty() && fam.dependentMembers.isEmpty()) {
        runCatching { deleteFamily(fam.familyId).getOrThrow() }.onSuccess {
          deletedIds.add(fam.familyId)
          cleanedCount++
        }
      }
    }

    // 2. For any user appearing in 2+ families, keep their authoritative shared household and remove solo ghost docs
    uidToFamilies.forEach { (uid, fams) ->
      val activeFams = fams.filterNot { it.familyId in deletedIds }
      if (activeFams.size < 2) return@forEach
      val best = resolveBestFamilyForMember(activeFams, uid) ?: return@forEach
      activeFams.filter { it.familyId != best.familyId }.forEach { other ->
        val otherLinked = other.linkedMemberUids.filter { it.isNotBlank() && it != uid }.distinct()
        val otherDeps = other.dependentMembers.filterNot { it.linkedUid == uid }
        if (otherLinked.isEmpty() && otherDeps.isEmpty()) {
          runCatching { deleteFamily(other.familyId).getOrThrow() }.onSuccess {
            deletedIds.add(other.familyId)
            cleanedCount++
          }
        }
      }
      if (auth.currentUser != null) {
        runCatching {
          db.collection("users").document(uid).update(
            mapOf("familyId" to best.familyId, "updatedAt" to FieldValue.serverTimestamp())
          ).await()
          db.collection("believers").document("mem_$uid").set(
            mapOf(
              "familyId" to best.familyId,
              "familyName" to best.resolvedFamilyName(),
              "familyRole" to if (best.headUid == uid) "FAMILY_HEAD" else "FAMILY_MEMBER",
              "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
          ).await()
        }
      }
    }

    cleanedCount
  }

  private suspend fun syncLookupFamilyReference(
    membershipId: String,
    phoneNumber: String,
    familyId: String,
    familyName: String
  ) {
    val patch = mapOf(
      "familyId" to familyId,
      "familyName" to familyName,
      "updatedAt" to FieldValue.serverTimestamp()
    )
    val cleanId = membershipId.trim().uppercase()
    if (cleanId.isNotBlank() && cleanId != "PENDING ID") {
      runCatching {
        db.collection("memberLookup").document("id_$cleanId").update(patch).await()
      }
    }
    val digits = phoneNumber.filter { it.isDigit() }
    if (digits.length >= 10) {
      runCatching {
        db.collection("memberLookup").document("phone_${digits.takeLast(10)}").update(patch).await()
      }
    }
  }

  suspend fun updateMemberRoleInFamily(
    familyId: String,
    entryIdOrUid: String,
    newRole: String,
    promoteToHead: Boolean = false
  ): Result<Family> = runCatching {
    val cleanRole = newRole.trim().ifBlank { "Family Member" }
    val existing = getFamilyById(familyId) ?: throw IllegalStateException("Family not found")
    val targetEntry = existing.dependentMembers.firstOrNull {
      it.id == entryIdOrUid || (entryIdOrUid.isNotBlank() && it.linkedUid == entryIdOrUid)
    } ?: throw IllegalStateException("Family member entry not found")

    val shouldPromote = (promoteToHead || cleanRole.equals("Head", ignoreCase = true)) &&
      targetEntry.linkedUid.isNotBlank()

    val updated = if (shouldPromote) {
      val prevHeadUid = existing.headUid
      val remaining = existing.dependentMembers
        .filterNot { it.id == targetEntry.id || it.linkedUid == targetEntry.linkedUid }
        .toMutableList()
      if (prevHeadUid.isNotBlank() && prevHeadUid != targetEntry.linkedUid && remaining.none { it.linkedUid == prevHeadUid }) {
        remaining.add(
          FamilyMemberEntry(
            id = "linked_$prevHeadUid",
            name = existing.headName.ifBlank { "Former Head" },
            relationship = "Family Member",
            phoneNumber = existing.headPhone,
            linkedUid = prevHeadUid
          )
        )
      }
      existing.copy(
        headUid = targetEntry.linkedUid,
        headMemberId = "mem_${targetEntry.linkedUid}",
        headName = targetEntry.name,
        headPhone = targetEntry.phoneNumber,
        dependentMembers = remaining,
        linkedMemberUids = (existing.linkedMemberUids + targetEntry.linkedUid + prevHeadUid)
          .filter { it.isNotBlank() }
          .distinct()
      )
    } else {
      val updatedDependents = existing.dependentMembers.map { entry ->
        if (entry.id == targetEntry.id) entry.copy(relationship = cleanRole) else entry
      }
      existing.copy(dependentMembers = updatedDependents)
    }

    val saved = upsertFamily(updated).getOrThrow()

    if (auth.currentUser != null && shouldPromote && targetEntry.linkedUid.isNotBlank()) {
      runCatching {
        db.collection("believers").document("mem_${targetEntry.linkedUid}").set(
          mapOf("familyRole" to "FAMILY_HEAD", "updatedAt" to FieldValue.serverTimestamp()),
          SetOptions.merge()
        ).await()
        if (existing.headUid.isNotBlank() && existing.headUid != targetEntry.linkedUid) {
          db.collection("believers").document("mem_${existing.headUid}").set(
            mapOf("familyRole" to "FAMILY_MEMBER", "updatedAt" to FieldValue.serverTimestamp()),
            SetOptions.merge()
          ).await()
        }
      }
    }

    saved
  }

  suspend fun removeDependentMember(
    familyId: String,
    dependentId: String
  ): Result<Family> = runCatching {
    val existing = getFamilyById(familyId)
      ?: throw IllegalStateException("Family not found")
    val targetEntry = existing.dependentMembers.firstOrNull {
      it.id == dependentId || (dependentId.isNotBlank() && it.linkedUid == dependentId)
    }
    val updatedList = existing.dependentMembers.filterNot {
      it.id == dependentId || (dependentId.isNotBlank() && it.linkedUid == dependentId)
    }
    val removedUid = targetEntry?.linkedUid?.takeIf { it.isNotBlank() && it != existing.headUid }
    val updatedLinked = if (removedUid != null) {
      existing.linkedMemberUids.filterNot { it == removedUid }
    } else {
      existing.linkedMemberUids
    }
    val saved = upsertFamily(
      existing.copy(
        dependentMembers = updatedList,
        linkedMemberUids = updatedLinked
      )
    ).getOrThrow()

    if (auth.currentUser != null && removedUid != null) {
      runCatching {
        db.collection("users").document(removedUid).update(
          mapOf("familyId" to "", "updatedAt" to FieldValue.serverTimestamp())
        ).await()
        db.collection("believers").document("mem_$removedUid").set(
          mapOf(
            "familyId" to "",
            "familyName" to "",
            "familyRole" to "INDIVIDUAL",
            "updatedAt" to FieldValue.serverTimestamp()
          ),
          SetOptions.merge()
        ).await()
      }
    }

    saved
  }

  suspend fun assignHouseholdHead(
    familyId: String,
    headUid: String,
    headMemberId: String,
    headName: String,
    headPhone: String = ""
  ): Result<Family> = runCatching {
    require(headUid.isNotBlank()) { "Household head UID is required" }
    val existing = getFamilyById(familyId) ?: Family(familyId = familyId)
    val prevHeadUid = existing.headUid
    val cleanedDependents = existing.dependentMembers
      .filterNot { it.linkedUid == headUid }
      .toMutableList()
    if (prevHeadUid.isNotBlank() && prevHeadUid != headUid && cleanedDependents.none { it.linkedUid == prevHeadUid }) {
      cleanedDependents.add(
        FamilyMemberEntry(
          id = "linked_$prevHeadUid",
          name = existing.headName.ifBlank { "Former Head" },
          relationship = "Family Member",
          phoneNumber = existing.headPhone,
          linkedUid = prevHeadUid
        )
      )
    }
    val updated = existing.copy(
      headUid = headUid,
      headMemberId = headMemberId,
      headName = headName.trim(),
      headPhone = headPhone.trim(),
      dependentMembers = cleanedDependents,
      linkedMemberUids = (existing.linkedMemberUids + headUid).filter { it.isNotBlank() }.distinct()
    )
    upsertFamily(updated).getOrThrow()
  }

  suspend fun linkAccountUidToFamily(
    familyId: String,
    uid: String
  ): Result<Family> = runCatching {
    require(uid.isNotBlank()) { "Member UID is required" }
    val existing = getFamilyById(familyId) ?: Family(familyId = familyId)
    val updatedLinked = (existing.linkedMemberUids + uid).filter { it.isNotBlank() }.distinct()
    upsertFamily(existing.copy(linkedMemberUids = updatedLinked)).getOrThrow()
  }

  suspend fun updateSharedSubscriptionStatus(
    familyId: String,
    status: SubscriptionStatus,
    subscriptionId: String = "",
    monthYear: String = "",
    paidDate: String = "",
    paidByUid: String = "",
    paidByName: String = "",
    monthlyDuesAmount: Double? = null
  ): Result<Family> = runCatching {
    val existing = getFamilyById(familyId) ?: Family(familyId = familyId)
    val incomingKey = com.example.core.model.FinanceCalendar.resolveMonthKey(
      monthYear = monthYear,
      subscriptionId = subscriptionId
    )
    val existingKey = com.example.core.model.FinanceCalendar.resolveMonthKey(
      monthYear = existing.lastPaidMonthYear,
      subscriptionId = existing.lastSubscriptionId
    )
    val curKey = com.example.core.model.FinanceCalendar.currentMonthKey()
    val shouldUpdateCycleStatus = incomingKey.isBlank() ||
      incomingKey >= curKey ||
      existingKey.isBlank() ||
      incomingKey >= existingKey

    val updated = if (shouldUpdateCycleStatus) {
      existing.copy(
        sharedSubscriptionStatus = status,
        lastSubscriptionId = subscriptionId.ifBlank { existing.lastSubscriptionId },
        lastPaidMonthYear = monthYear.ifBlank { existing.lastPaidMonthYear },
        lastPaidDate = paidDate.ifBlank { existing.lastPaidDate },
        lastPaidByUid = paidByUid.ifBlank { existing.lastPaidByUid },
        lastPaidByName = paidByName.ifBlank { existing.lastPaidByName },
        monthlyDuesAmount = monthlyDuesAmount ?: existing.monthlyDuesAmount
      )
    } else {
      existing.copy(
        monthlyDuesAmount = monthlyDuesAmount ?: existing.monthlyDuesAmount
      )
    }
    upsertFamily(updated).getOrThrow()
  }

  suspend fun syncFromBelieverMember(
    member: BelieverMember,
    subscription: MonthlySubscription? = null
  ): Result<Family> = runCatching {
    val famId = member.effectiveFamilyId()
    val existing = getFamilyById(famId)
    val isHead = existing == null || existing.headUid.isBlank() || existing.headUid == member.uid

    val mergedDependents = if (!isHead) {
      // Preserve household roster; refresh only this linked member's synced name/phone/photo/baptism
      val currentExisting = existing!!
      val hasEntry = currentExisting.dependentMembers.any { it.linkedUid == member.uid }
      if (hasEntry) {
        currentExisting.dependentMembers.map { entry ->
          if (entry.linkedUid == member.uid) {
            entry.copy(
              name = member.fullName.ifBlank { entry.name },
              phoneNumber = member.phoneNumber.ifBlank { entry.phoneNumber },
              baptismStatus = member.baptismStatus.ifBlank { entry.baptismStatus },
              gender = member.gender.ifBlank { entry.gender },
              dateOfBirth = member.dateOfBirth.ifBlank { entry.dateOfBirth },
              membershipId = member.membershipId.ifBlank { entry.membershipId },
              profilePhotoUrl = member.profilePhotoUrl.ifBlank { entry.profilePhotoUrl }
            )
          } else {
            entry
          }
        }
      } else {
        existing.dependentMembers
      }
    } else if (member.familyMembers.isNotEmpty()) {
      val connectedInExisting = existing?.dependentMembers
        ?.filter { it.linkedUid.isNotBlank() && it.linkedUid != member.uid }
        .orEmpty()
      val merged = member.familyMembers.toMutableList()
      connectedInExisting.forEach { connected ->
        if (merged.none { it.linkedUid == connected.linkedUid || it.id == connected.id }) {
          merged.add(connected)
        }
      }
      merged
    } else {
      existing?.dependentMembers ?: emptyList()
    }

    val mergedLinked = ((existing?.linkedMemberUids ?: emptyList()) + member.uid)
      .filter { it.isNotBlank() }
      .distinct()

    val family = Family(
      familyId = famId,
      churchId = member.churchId.ifBlank { existing?.churchId ?: "church_main" },
      familyName = if (isHead) member.effectiveFamilyName() else (existing?.familyName?.ifBlank { member.effectiveFamilyName() } ?: member.effectiveFamilyName()),
      headUid = if (isHead) member.uid.ifBlank { existing?.headUid ?: "" } else existing?.headUid ?: member.uid,
      headMemberId = if (isHead) member.memberId.ifBlank { existing?.headMemberId ?: "" } else existing?.headMemberId ?: member.memberId,
      headName = if (isHead) member.fullName.ifBlank { existing?.headName ?: "" } else existing?.headName ?: member.fullName,
      headPhone = if (isHead) member.phoneNumber.ifBlank { existing?.headPhone ?: "" } else existing?.headPhone ?: member.phoneNumber,
      address = if (isHead) member.address.ifBlank { existing?.address ?: "" } else (existing?.address?.ifBlank { member.address } ?: member.address),
      dependentMembers = mergedDependents,
      linkedMemberUids = mergedLinked,
      sharedSubscriptionStatus = subscription?.status ?: existing?.sharedSubscriptionStatus ?: SubscriptionStatus.PENDING,
      lastSubscriptionId = subscription?.subscriptionId?.ifBlank { existing?.lastSubscriptionId ?: "" } ?: existing?.lastSubscriptionId ?: "",
      lastPaidMonthYear = subscription?.monthYear?.ifBlank { existing?.lastPaidMonthYear ?: "" } ?: existing?.lastPaidMonthYear ?: "",
      lastPaidDate = subscription?.paidDate?.ifBlank { existing?.lastPaidDate ?: "" } ?: existing?.lastPaidDate ?: "",
      lastPaidByUid = subscription?.paidByUid?.ifBlank { existing?.lastPaidByUid ?: "" } ?: existing?.lastPaidByUid ?: "",
      lastPaidByName = subscription?.paidByName?.ifBlank { existing?.lastPaidByName ?: "" } ?: existing?.lastPaidByName ?: "",
      monthlyDuesAmount = subscription?.amountDue ?: existing?.monthlyDuesAmount ?: 500.0
    )

    upsertFamily(family).getOrThrow()
  }
}
