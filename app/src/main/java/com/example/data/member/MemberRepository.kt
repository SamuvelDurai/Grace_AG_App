package com.example.data.member

import android.content.Context
import com.example.core.model.AccountStatus
import com.example.core.model.BelieverMember
import com.example.core.model.MembershipApplication
import com.example.core.util.ChurchIdGenerator
import com.example.core.util.FirestoreProvider
import com.example.core.util.OperationType
import com.example.core.util.handleFirestoreError
import com.example.data.family.FamilyRepository
import com.example.data.pastoralcare.CelebrationRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class MemberRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(FirestoreProvider.getInstance(context))

  private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
  val familyRepository: FamilyRepository = FamilyRepository(db)
  val celebrationRepository: CelebrationRepository = CelebrationRepository(db)

  // Local fallback used strictly when FirebaseAuth has no signed-in user (unit tests)
  private val inMemoryMembers = mutableListOf(
    BelieverMember(
      memberId = "mem_1",
      uid = "local_member_1",
      membershipId = "GAG-2026-0001",
      fullName = "David Thomas",
      phoneNumber = "9876543210",
      email = "david.thomas@example.com",
      dateOfBirth = "15/05/1990",
      gender = "Male",
      address = "42, Cross Street, Chennai",
      churchJoiningDate = "10/01/2023",
      membershipStatus = "ACTIVE",
      baptismStatus = "BAPTIZED",
      baptismDate = "12/04/2015",
      baptismPlace = "GRACE AG, Chennai",
      baptizedBy = "Rev. Dr. Thomas Paul",
      ministryGroup = "Worship & Choir",
      verificationToken = "GAG-VERIFY-GAG-2026-0001"
    ),
    BelieverMember(
      memberId = "mem_2",
      uid = "local_member_2",
      membershipId = "GAG-2026-0002",
      fullName = "Grace Priya",
      phoneNumber = "9876543211",
      email = "grace@example.com",
      dateOfBirth = "22/08/1994",
      gender = "Female",
      address = "18, Church Road, Chennai",
      churchJoiningDate = "05/03/2023",
      membershipStatus = "ACTIVE",
      baptismStatus = "BAPTIZED",
      baptismDate = "14/06/2018",
      baptismPlace = "Bethel Chapel",
      baptizedBy = "Pastor Stephen",
      ministryGroup = "Sunday School",
      verificationToken = "GAG-VERIFY-GAG-2026-0002"
    )
  )

  private val inMemoryApplications = mutableListOf<MembershipApplication>()
  private val _membersFlow = MutableStateFlow<List<BelieverMember>>(inMemoryMembers.toList())
  private val _pendingAppsFlow = MutableStateFlow<List<MembershipApplication>>(emptyList())

  fun observeMemberByUid(uid: String): Flow<BelieverMember?> {
    if (auth.currentUser == null) {
      return _membersFlow.map { list ->
        list.find { it.uid == uid } ?: list.firstOrNull()
      }
    }

    val query = db.collection("believers")
      .whereEqualTo("uid", uid)
      .limit(5)

    return query.snapshots()
      .map { snapshot ->
        val candidates = snapshot.documents.mapNotNull { doc ->
          doc.toObject(BelieverMember::class.java)?.let {
            if (it.memberId.isBlank()) it.copy(memberId = doc.id) else it
          }
        }
        if (candidates.isEmpty()) {
          null
        } else {
          val primary = candidates.firstOrNull { it.memberId == "mem_$uid" }
            ?: candidates.firstOrNull { com.example.core.util.ProfilePhotoHelper.isCrossDevicePhotoUrl(it.profilePhotoUrl) }
            ?: candidates.first()
          val mergedPhoto = com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(
            primary.profilePhotoUrl,
            *candidates.map { it.profilePhotoUrl }.toTypedArray()
          )
          primary.copy(profilePhotoUrl = mergedPhoto)
        }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.GET, "believers?uid=$uid")
        emit(null)
      }
  }

  suspend fun getMemberByUid(uid: String, churchId: String? = null): BelieverMember? {
    if (auth.currentUser == null) {
      return inMemoryMembers.find { it.uid == uid } ?: inMemoryMembers.firstOrNull()
    }
    return try {
      val directDoc = db.collection("believers").document("mem_$uid").get().await()
      if (directDoc.exists()) {
        return directDoc.toObject(BelieverMember::class.java)?.let {
          if (it.memberId.isBlank()) it.copy(memberId = directDoc.id) else it
        }
      }
      var query = db.collection("believers").whereEqualTo("uid", uid)
      if (!churchId.isNullOrBlank()) {
        query = query.whereEqualTo("churchId", churchId)
      }
      val snapshot = query.limit(1).get().await()
      snapshot.documents.firstOrNull()?.let { doc ->
        doc.toObject(BelieverMember::class.java)?.let {
          if (it.memberId.isBlank()) it.copy(memberId = doc.id) else it
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, "believers?uid=$uid")
      null
    }
  }

  suspend fun updateMemberPhoto(
    member: BelieverMember,
    photoDataUri: String
  ): Result<String> = runCatching {
    val cleanPhoto = photoDataUri.trim()
    require(com.example.core.util.ProfilePhotoHelper.isCrossDevicePhotoUrl(cleanPhoto)) {
      "Selected photo could not be processed. Please choose a different image."
    }
    require(cleanPhoto.length <= 195_000) {
      "Selected photo is too large to sync. Please pick a smaller image."
    }

    val currentUser = auth.currentUser
    val targetUid = member.uid.ifBlank { currentUser?.uid.orEmpty() }
    val docId = member.memberId.ifBlank { "mem_$targetUid" }
    val resolvedChurchId = member.churchId.ifBlank { "church_main" }
    val updatedLocal = member.copy(
      memberId = docId,
      uid = targetUid,
      churchId = resolvedChurchId,
      profilePhotoUrl = cleanPhoto
    )

    val idx = inMemoryMembers.indexOfFirst { it.uid == targetUid || it.memberId == docId }
    if (idx >= 0) {
      inMemoryMembers[idx] = updatedLocal
    } else {
      inMemoryMembers.add(updatedLocal)
    }
    _membersFlow.value = inMemoryMembers.toList()

    if (currentUser == null) {
      return@runCatching cleanPhoto
    }

    // 1. Write to canonical believers/{docId} (merge creates doc cleanly if missing)
    val believerRef = db.collection("believers").document(docId)
    val believerPatch = hashMapOf<String, Any?>(
      "memberId" to docId,
      "uid" to targetUid,
      "churchId" to resolvedChurchId,
      "fullName" to updatedLocal.fullName.ifBlank { "Church Member" },
      "profilePhotoUrl" to cleanPhoto,
      "updatedAt" to FieldValue.serverTimestamp()
    )
    if (updatedLocal.membershipId.isNotBlank()) believerPatch["membershipId"] = updatedLocal.membershipId
    if (updatedLocal.phoneNumber.isNotBlank()) believerPatch["phoneNumber"] = updatedLocal.phoneNumber
    if (updatedLocal.email.isNotBlank()) believerPatch["email"] = updatedLocal.email

    try {
      believerRef.set(believerPatch, SetOptions.merge()).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, believerRef.path)
      throw e
    }

    // 2. Sync any duplicate believers docs for the same uid so no stale copy hides the photo
    if (targetUid.isNotBlank()) {
      runCatching {
        val dupDocs = db.collection("believers")
          .whereEqualTo("uid", targetUid)
          .limit(5)
          .get()
          .await()
          .documents
        dupDocs.forEach { dup ->
          if (dup.id != docId) {
            dup.reference.set(
              mapOf(
                "profilePhotoUrl" to cleanPhoto,
                "updatedAt" to FieldValue.serverTimestamp()
              ),
              SetOptions.merge()
            ).await()
          }
        }
      }
    }

    // 3. Sync to users/{targetUid}.photoUrl so Pastor, Super Admin & Web Portal always see it
    if (targetUid.isNotBlank()) {
      val userRef = db.collection("users").document(targetUid)
      try {
        userRef.update(
          mapOf(
            "photoUrl" to cleanPhoto,
            "updatedAt" to FieldValue.serverTimestamp()
          )
        ).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, userRef.path)
      }
    }

    // 4. Sync to memberLookup, families, and churchCelebrations
    runCatching { syncMemberLookupKeys(updatedLocal) }
    runCatching { familyRepository.syncFromBelieverMember(updatedLocal) }
    runCatching { celebrationRepository.syncBirthdayFromBeliever(updatedLocal) }

    cleanPhoto
  }

  suspend fun saveMemberProfile(member: BelieverMember): Result<Unit> = runCatching {
    val isIndividual = member.familyRole.equals("INDIVIDUAL", ignoreCase = true) && member.familyId.isBlank()
    val resolvedFamilyId = if (isIndividual) "" else member.effectiveFamilyId()
    val resolvedFamilyName = if (isIndividual) "" else member.effectiveFamilyName()
    val cleanIncomingPhoto = com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(member.profilePhotoUrl)
    val normalizedMember = member.copy(
      familyId = resolvedFamilyId,
      familyName = resolvedFamilyName,
      profilePhotoUrl = cleanIncomingPhoto
    )

    val index = inMemoryMembers.indexOfFirst { it.uid == normalizedMember.uid || it.memberId == normalizedMember.memberId }
    val preservedLocalPhoto = if (cleanIncomingPhoto.isNotBlank()) {
      cleanIncomingPhoto
    } else if (index >= 0) {
      inMemoryMembers[index].profilePhotoUrl
    } else {
      ""
    }
    val localWithPhoto = normalizedMember.copy(profilePhotoUrl = preservedLocalPhoto)
    if (index >= 0) {
      inMemoryMembers[index] = localWithPhoto
    } else {
      inMemoryMembers.add(localWithPhoto)
    }
    _membersFlow.value = inMemoryMembers.toList()

    val currentUser = auth.currentUser
    if (currentUser == null) {
      if (!isIndividual && resolvedFamilyId.isNotBlank()) {
        familyRepository.syncFromBelieverMember(localWithPhoto)
      }
      return@runCatching
    }

    val targetUid = normalizedMember.uid.ifBlank { currentUser.uid }
    val docId = normalizedMember.memberId.ifBlank { "mem_$targetUid" }
    val docRef = db.collection("believers").document(docId)

    // Never wipe out an already-saved profile photo if caller passed blank
    val effectivePhoto = if (cleanIncomingPhoto.isNotBlank()) {
      cleanIncomingPhoto
    } else {
      runCatching {
        val existingSnap = docRef.get().await()
        val fromBeliever = existingSnap.getString("profilePhotoUrl")
        val fromUser = if (fromBeliever.isNullOrBlank() && targetUid.isNotBlank()) {
          db.collection("users").document(targetUid).get().await().getString("photoUrl")
        } else {
          null
        }
        com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(fromBeliever, fromUser)
      }.getOrDefault("")
    }

    val serializedFamilyMembers = normalizedMember.familyMembers.map { entry ->
      mapOf(
        "id" to entry.id.ifBlank { UUID.randomUUID().toString().take(8) },
        "name" to entry.name.trim(),
        "relationship" to entry.relationship.trim(),
        "dateOfBirth" to entry.dateOfBirth.trim(),
        "gender" to entry.gender.trim(),
        "baptismStatus" to entry.baptismStatus.ifBlank { "NOT_BAPTIZED" },
        "phoneNumber" to entry.phoneNumber.trim(),
        "linkedUid" to entry.linkedUid.trim(),
        "membershipId" to entry.membershipId.trim(),
        "profilePhotoUrl" to entry.profilePhotoUrl
      )
    }

    val serializedChildren = normalizedMember.children.mapIndexed { idx, child ->
      mapOf(
        "id" to child.id.ifBlank { "child_${idx + 1}" },
        "name" to child.name.trim(),
        "gender" to child.gender.trim(),
        "dateOfBirth" to child.dateOfBirth.trim()
      )
    }
    val cleanChildrenCount = normalizedMember.childrenCount.coerceIn(0, 10)
    val trimmedChildren = serializedChildren.take(cleanChildrenCount)
    val cleanVolunteeredGroups = normalizedMember.volunteeredGroups
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .distinct()

    val payload = hashMapOf<String, Any?>(
      "memberId" to docId,
      "uid" to targetUid,
      "churchId" to normalizedMember.churchId.ifBlank { "church_main" },
      "membershipId" to normalizedMember.membershipId,
      "phoneNumber" to normalizedMember.phoneNumber.trim(),
      "fullName" to normalizedMember.fullName.trim(),
      "email" to normalizedMember.email.trim(),
      "dateOfBirth" to normalizedMember.dateOfBirth.trim(),
      "gender" to normalizedMember.gender.trim(),
      "occupation" to normalizedMember.occupation.trim(),
      "address" to normalizedMember.address.trim(),
      "pincode" to normalizedMember.pincode.trim(),
      "maritalStatus" to normalizedMember.maritalStatus.ifBlank { "SINGLE" },
      "weddingAnniversary" to normalizedMember.weddingAnniversary.trim(),
      "fatherName" to normalizedMember.fatherName.trim(),
      "motherName" to normalizedMember.motherName.trim(),
      "parentsPhone" to normalizedMember.parentsPhone.trim(),
      "spouseName" to normalizedMember.spouseName.trim(),
      "childrenCount" to trimmedChildren.size,
      "children" to trimmedChildren,
      "familyId" to resolvedFamilyId,
      "familyName" to resolvedFamilyName,
      "familyRole" to normalizedMember.familyRole.ifBlank { "FAMILY_HEAD" },
      "familyMembers" to serializedFamilyMembers,
      "churchJoiningDate" to normalizedMember.churchJoiningDate,
      "membershipStatus" to normalizedMember.membershipStatus,
      "baptismStatus" to normalizedMember.baptismStatus.ifBlank { "NOT_BAPTIZED" },
      "baptismDate" to normalizedMember.baptismDate.trim(),
      "baptismPlace" to normalizedMember.baptismPlace.trim(),
      "baptizedBy" to normalizedMember.baptizedBy.trim(),
      "holySpiritBaptized" to normalizedMember.holySpiritBaptized,
      "acceptedChurchDoctrine" to normalizedMember.acceptedChurchDoctrine,
      "acceptedChurchDiscipline" to normalizedMember.acceptedChurchDiscipline,
      "committedToTitheOffering" to normalizedMember.committedToTitheOffering,
      "committedToMonthlyDues" to normalizedMember.committedToMonthlyDues,
      "volunteeredGroups" to cleanVolunteeredGroups,
      "ministryGroup" to normalizedMember.ministryGroup.trim().ifBlank { cleanVolunteeredGroups.joinToString(", ") },
      "verificationToken" to normalizedMember.verificationToken.ifBlank {
        ChurchIdGenerator.verificationTokenFor(normalizedMember.membershipId)
      },
      "updatedAt" to FieldValue.serverTimestamp()
    )
    if (effectivePhoto.isNotBlank()) {
      payload["profilePhotoUrl"] = effectivePhoto
    }

    try {
      docRef.set(payload, SetOptions.merge()).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docRef.path)
      throw e
    }

    // Also mirror updates to any legacy duplicate believers docs for the same uid so stale copies never override edits
    if (targetUid.isNotBlank()) {
      runCatching {
        val dupDocs = db.collection("believers")
          .whereEqualTo("uid", targetUid)
          .limit(5)
          .get()
          .await()
          .documents
        dupDocs.forEach { dup ->
          if (dup.id != docId) {
            val dupPayload = HashMap(payload)
            dupPayload["memberId"] = dup.id
            dup.reference.set(dupPayload, SetOptions.merge()).await()
          }
        }
      }
    }

    // Sync profile photo & basic details to /users/{uid} so Pastor & Super Admin see it across devices
    if (targetUid.isNotBlank()) {
      val userRef = db.collection("users").document(targetUid)
      val userUpdates = hashMapOf<String, Any?>(
        "profileCompleted" to true,
        "updatedAt" to FieldValue.serverTimestamp()
      )
      if (effectivePhoto.isNotBlank()) {
        userUpdates["photoUrl"] = effectivePhoto
      }
      if (normalizedMember.fullName.isNotBlank()) {
        userUpdates["displayName"] = normalizedMember.fullName.trim()
      }
      if (normalizedMember.phoneNumber.isNotBlank()) {
        userUpdates["phoneNumber"] = normalizedMember.phoneNumber.trim()
      }
      if (normalizedMember.email.isNotBlank()) {
        userUpdates["email"] = normalizedMember.email.trim()
      }
      try {
        userRef.update(userUpdates).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, userRef.path)
      }
    }

    val syncedMember = normalizedMember.copy(
      memberId = docId,
      uid = targetUid,
      profilePhotoUrl = effectivePhoto
    )

    // Sync exact lookup keys (Membership ID & 10-digit Phone) so Family Heads & joining relatives can connect cleanly
    runCatching {
      syncMemberLookupKeys(syncedMember)
    }

    if (!isIndividual && resolvedFamilyId.isNotBlank()) {
      runCatching {
        familyRepository.syncFromBelieverMember(syncedMember).getOrThrow()
      }
    }

    runCatching {
      celebrationRepository.syncBirthdayFromBeliever(syncedMember)
      celebrationRepository.syncAnniversaryFromBeliever(syncedMember)
    }
  }

  suspend fun ensureMemberLookup(member: BelieverMember) {
    if (auth.currentUser == null || member.uid.isBlank() || member.membershipId.isBlank()) return
    runCatching {
      syncMemberLookupKeys(member)
    }
  }

  private suspend fun syncMemberLookupKeys(member: BelieverMember) {
    val uid = member.uid.ifBlank { return }
    val churchId = member.churchId.ifBlank { "church_main" }
    val basePayload = hashMapOf<String, Any?>(
      "uid" to uid,
      "memberId" to member.memberId.ifBlank { "mem_$uid" },
      "membershipId" to member.membershipId.trim(),
      "churchId" to churchId,
      "fullName" to member.fullName.trim(),
      "phoneNumber" to member.phoneNumber.trim(),
      "baptismStatus" to member.baptismStatus.ifBlank { "NOT_BAPTIZED" },
      "gender" to member.gender.trim(),
      "dateOfBirth" to member.dateOfBirth.trim(),
      "profilePhotoUrl" to member.profilePhotoUrl,
      "familyId" to if (member.familyRole.equals("INDIVIDUAL", ignoreCase = true) && member.familyId.isBlank()) "" else member.effectiveFamilyId(),
      "familyName" to if (member.familyRole.equals("INDIVIDUAL", ignoreCase = true) && member.familyId.isBlank()) "" else member.effectiveFamilyName(),
      "updatedAt" to FieldValue.serverTimestamp()
    )

    val cleanId = member.membershipId.trim().uppercase()
    if (cleanId.isNotBlank() && cleanId != "PENDING ID") {
      db.collection("memberLookup").document("id_$cleanId")
        .set(basePayload, SetOptions.merge())
        .await()
    }

    val digits = member.phoneNumber.filter { it.isDigit() }
    if (digits.length >= 10) {
      db.collection("memberLookup").document("phone_${digits.takeLast(10)}")
        .set(basePayload, SetOptions.merge())
        .await()
    }
  }

  suspend fun lookupBelieverByIdOrPhone(
    query: String,
    churchId: String = "church_main"
  ): Result<BelieverMember?> = runCatching {
    val clean = query.trim()
    require(clean.isNotBlank()) { "Enter a Membership ID or 10-digit Mobile Number." }
    val cleanDigits = clean.filter { it.isDigit() }

    if (auth.currentUser == null) {
      val localMatch = inMemoryMembers.firstOrNull { m ->
        val mDigits = m.phoneNumber.filter { it.isDigit() }
        m.membershipId.equals(clean, ignoreCase = true) ||
          (cleanDigits.length >= 10 && mDigits.endsWith(cleanDigits.takeLast(10))) ||
          m.fullName.equals(clean, ignoreCase = true)
      }
      return@runCatching localMatch
    }

    val candidateKeys = buildList {
      add("id_${clean.uppercase()}")
      if (cleanDigits.length >= 10) {
        add("phone_${cleanDigits.takeLast(10)}")
      }
    }

    for (key in candidateKeys) {
      val snap = try {
        db.collection("memberLookup").document(key).get().await()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        null
      }
      if (snap != null && snap.exists()) {
        val docChurchId = snap.getString("churchId") ?: "church_main"
        if (docChurchId == churchId) {
          return@runCatching BelieverMember(
            memberId = snap.getString("memberId") ?: "mem_${snap.getString("uid").orEmpty()}",
            uid = snap.getString("uid") ?: "",
            churchId = docChurchId,
            membershipId = snap.getString("membershipId") ?: "",
            fullName = snap.getString("fullName") ?: "Church Member",
            profilePhotoUrl = snap.getString("profilePhotoUrl") ?: "",
            phoneNumber = snap.getString("phoneNumber") ?: "",
            dateOfBirth = snap.getString("dateOfBirth") ?: "",
            gender = snap.getString("gender") ?: "",
            familyId = snap.getString("familyId") ?: "",
            familyName = snap.getString("familyName") ?: "",
            baptismStatus = snap.getString("baptismStatus") ?: "NOT_BAPTIZED"
          )
        }
      }
    }

    // Fallback for Pastors/Admins querying believers collection directly
    val directMatches = runCatching {
      db.collection("believers")
        .whereEqualTo("churchId", churchId)
        .limit(250)
        .get()
        .await()
        .documents
        .mapNotNull { doc ->
          doc.toObject(BelieverMember::class.java)?.let {
            if (it.memberId.isBlank()) it.copy(memberId = doc.id) else it
          }
        }
    }.getOrDefault(emptyList())

    directMatches.firstOrNull { m ->
      val mDigits = m.phoneNumber.filter { it.isDigit() }
      m.membershipId.equals(clean, ignoreCase = true) ||
        (cleanDigits.length >= 10 && mDigits.endsWith(cleanDigits.takeLast(10)))
    }
  }

  suspend fun adoptLinkedFamilyForMember(
    member: BelieverMember,
    targetFamilyId: String,
    targetFamilyName: String,
    isHead: Boolean
  ): Result<Unit> = runCatching {
    val cleanFamilyId = targetFamilyId.trim()
    if (cleanFamilyId.isBlank()) return@runCatching
    val targetRole = if (isHead) "FAMILY_HEAD" else "FAMILY_MEMBER"
    val updatedLocal = member.copy(
      familyId = cleanFamilyId,
      familyName = targetFamilyName.ifBlank { member.familyName },
      familyRole = targetRole
    )
    val idx = inMemoryMembers.indexOfFirst { it.uid == member.uid || it.memberId == member.memberId }
    if (idx >= 0) {
      inMemoryMembers[idx] = updatedLocal
      _membersFlow.value = inMemoryMembers.toList()
    }

    val currentUser = auth.currentUser ?: return@runCatching
    val uid = member.uid.ifBlank { currentUser.uid }
    val docId = member.memberId.ifBlank { "mem_$uid" }
    db.collection("users").document(uid).update(
      mapOf(
        "familyId" to cleanFamilyId,
        "updatedAt" to FieldValue.serverTimestamp()
      )
    ).await()
    db.collection("believers").document(docId).set(
      mapOf(
        "familyId" to cleanFamilyId,
        "familyName" to targetFamilyName.ifBlank { member.effectiveFamilyName() },
        "familyRole" to targetRole,
        "updatedAt" to FieldValue.serverTimestamp()
      ),
      SetOptions.merge()
    ).await()

    // Automatically remove any stale solo family left behind when adopting a shared household
    runCatching {
      familyRepository.detachMemberFromOtherFamilies(
        memberUid = uid,
        keepFamilyId = cleanFamilyId,
        churchId = member.churchId.ifBlank { "church_main" }
      )
    }
    runCatching {
      syncMemberLookupKeys(updatedLocal.copy(uid = uid, memberId = docId))
    }
  }

  suspend fun updateMemberFamilyAssignment(
    member: BelieverMember,
    newFamilyId: String,
    newFamilyName: String,
    familyRole: String = ""
  ): Result<BelieverMember> = runCatching {
    val cleanFamilyId = newFamilyId.trim()
    if (cleanFamilyId.isBlank()) {
      // Detach to Individual (no family)
      familyRepository.detachMemberFromOtherFamilies(member.uid, keepFamilyId = "", churchId = member.churchId)
      val detached = member.copy(familyId = "", familyName = "", familyRole = "INDIVIDUAL")
      saveMemberProfile(detached).getOrThrow()
      if (auth.currentUser != null && member.uid.isNotBlank()) {
        db.collection("users").document(member.uid).update(
          mapOf("familyId" to "", "updatedAt" to FieldValue.serverTimestamp())
        ).await()
      }
      return@runCatching detached
    }

    val existingTarget = familyRepository.getFamilyById(cleanFamilyId)
    val targetAlreadyHasOtherHead = existingTarget != null &&
      existingTarget.headUid.isNotBlank() &&
      existingTarget.headUid != member.uid

    // NEVER hijack another existing household's head unless explicitly requested
    val resolvedRole = when {
      familyRole.isNotBlank() -> familyRole
      targetAlreadyHasOtherHead -> "FAMILY_MEMBER"
      else -> "FAMILY_HEAD"
    }
    val cleanFamilyName = newFamilyName.trim().ifBlank {
      existingTarget?.resolvedFamilyName() ?: "${member.fullName} Family"
    }

    if (targetAlreadyHasOtherHead && resolvedRole != "FAMILY_HEAD") {
      // Connect cleanly into the existing household as a Family Member and remove stale solo family
      val savedFam = familyRepository.connectBelieverToFamily(
        familyId = cleanFamilyId,
        targetMember = member,
        relationshipRole = "Family Member",
        makeHead = false
      ).getOrThrow()
      return@runCatching member.copy(
        familyId = savedFam.familyId,
        familyName = savedFam.resolvedFamilyName(),
        familyRole = "FAMILY_MEMBER"
      )
    }

    val updated = member.copy(
      familyId = cleanFamilyId,
      familyName = cleanFamilyName,
      familyRole = resolvedRole
    )
    saveMemberProfile(updated).getOrThrow()

    if (auth.currentUser != null && member.uid.isNotBlank()) {
      db.collection("users").document(member.uid).update(
        mapOf(
          "familyId" to cleanFamilyId,
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      runCatching {
        if (resolvedRole == "FAMILY_HEAD") {
          familyRepository.assignHouseholdHead(
            familyId = cleanFamilyId,
            headUid = updated.uid,
            headMemberId = updated.memberId,
            headName = updated.fullName,
            headPhone = updated.phoneNumber
          )
        } else {
          familyRepository.linkAccountUidToFamily(cleanFamilyId, updated.uid)
        }
        familyRepository.detachMemberFromOtherFamilies(
          memberUid = updated.uid,
          keepFamilyId = cleanFamilyId,
          churchId = updated.churchId
        )
      }
    }
    updated
  }

  fun observeAllMembers(churchId: String = "church_main"): Flow<List<BelieverMember>> {
    if (auth.currentUser == null) {
      return _membersFlow
    }

    return db.collection("believers")
      .whereEqualTo("churchId", churchId)
      .limit(250)
      .snapshots()
      .map { snapshot ->
        val raw = snapshot.documents.mapNotNull { doc ->
          doc.toObject(BelieverMember::class.java)?.let {
            if (it.memberId.isBlank()) it.copy(memberId = doc.id) else it
          }
        }
        // Deduplicate by uid (if multiple docs exist for same believer) while always preserving non-blank photo
        val byKey = linkedMapOf<String, BelieverMember>()
        raw.forEach { candidate ->
          val key = candidate.uid.ifBlank { candidate.memberId }
          val existing = byKey[key]
          if (existing == null) {
            byKey[key] = candidate.copy(
              profilePhotoUrl = com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(candidate.profilePhotoUrl)
            )
          } else {
            val preferred = when {
              candidate.memberId == "mem_${candidate.uid}" -> candidate
              existing.memberId == "mem_${existing.uid}" -> existing
              com.example.core.util.ProfilePhotoHelper.isCrossDevicePhotoUrl(candidate.profilePhotoUrl) &&
                !com.example.core.util.ProfilePhotoHelper.isCrossDevicePhotoUrl(existing.profilePhotoUrl) -> candidate
              else -> existing
            }
            val mergedPhoto = com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(
              preferred.profilePhotoUrl,
              candidate.profilePhotoUrl,
              existing.profilePhotoUrl
            )
            byKey[key] = preferred.copy(profilePhotoUrl = mergedPhoto)
          }
        }
        byKey.values.toList()
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "believers")
        emit(emptyList())
      }
  }

  fun observePendingApplications(churchId: String = "church_main"): Flow<List<MembershipApplication>> {
    if (auth.currentUser == null) {
      return _pendingAppsFlow
    }

    return db.collection("membershipApplications")
      .whereEqualTo("churchId", churchId)
      .limit(50)
      .snapshots()
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(MembershipApplication::class.java)?.let { app ->
            if (app.applicationId.isBlank()) app.copy(applicationId = doc.id) else app
          }
        }.filter { it.status == "PENDING" }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "membershipApplications")
        emit(emptyList())
      }
  }

  suspend fun allocateMembershipId(churchId: String = "church_main"): String =
    ChurchIdGenerator.nextMembershipId(db, churchId)

  suspend fun approveApplication(
    application: MembershipApplication,
    reviewerUid: String
  ): Result<BelieverMember> = runCatching {
    val resolvedChurchId = application.churchId.ifBlank { "church_main" }
    val existing = if (auth.currentUser != null) {
      getMemberByUid(application.uid, resolvedChurchId)
    } else {
      inMemoryMembers.find { it.uid == application.uid }
    }
    val newMembershipId = existing?.membershipId?.ifBlank { null }
      ?: ChurchIdGenerator.nextMembershipId(db, resolvedChurchId)
    val token = existing?.verificationToken?.ifBlank { null }
      ?: ChurchIdGenerator.verificationTokenFor(newMembershipId)
    val resolvedFamilyId = existing?.familyId?.ifBlank { null }
      ?: application.familyId.trim()
    val joiningExistingFamily = resolvedFamilyId.isNotBlank() && resolvedFamilyId != "fam_${application.uid}"
    val resolvedFamilyRole = when {
      !existing?.familyRole.isNullOrBlank() -> existing!!.familyRole
      joiningExistingFamily -> "FAMILY_MEMBER"
      resolvedFamilyId.isBlank() -> "INDIVIDUAL"
      else -> "FAMILY_HEAD"
    }
    val resolvedFamilyName = when {
      !existing?.familyName.isNullOrBlank() -> existing!!.familyName
      application.familyName.isNotBlank() -> application.familyName
      resolvedFamilyRole == "INDIVIDUAL" -> ""
      else -> "${application.fullName.ifBlank { existing?.fullName ?: "Member" }} Family"
    }
    val resolvedFamilyMembers = if (existing?.familyMembers?.isNotEmpty() == true) {
      existing.familyMembers
    } else {
      application.familyMembers
    }

    val userDocPhoto = if (auth.currentUser != null && application.uid.isNotBlank()) {
      runCatching {
        db.collection("users").document(application.uid).get().await().getString("photoUrl")
      }.getOrNull()
    } else {
      null
    }
    val resolvedPhoto = com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(
      existing?.profilePhotoUrl,
      application.profilePhotoUrl,
      userDocPhoto
    )

    val resolvedChildren = if (existing?.children?.isNotEmpty() == true) {
      existing.children
    } else {
      application.children
    }
    val resolvedVolunteeredGroups = if (existing?.volunteeredGroups?.isNotEmpty() == true) {
      existing.volunteeredGroups
    } else {
      application.volunteeredGroups
    }

    val newMember = BelieverMember(
      memberId = existing?.memberId?.ifBlank { null } ?: "mem_${application.uid}",
      uid = application.uid,
      churchId = application.churchId.ifBlank { existing?.churchId ?: "church_main" },
      membershipId = newMembershipId,
      fullName = application.fullName.ifBlank { existing?.fullName ?: "" },
      profilePhotoUrl = resolvedPhoto,
      phoneNumber = application.phoneNumber.ifBlank { existing?.phoneNumber ?: "" },
      email = application.email.ifBlank { existing?.email ?: "" },
      dateOfBirth = application.dateOfBirth.ifBlank { existing?.dateOfBirth ?: "" },
      gender = application.gender.ifBlank { existing?.gender ?: "" },
      occupation = existing?.occupation?.ifBlank { null } ?: application.occupation,
      address = application.address.ifBlank { existing?.address ?: "" },
      pincode = existing?.pincode?.ifBlank { null } ?: application.pincode,
      maritalStatus = existing?.maritalStatus?.takeIf { it.isNotBlank() && it != "SINGLE" }
        ?: application.maritalStatus.ifBlank { existing?.maritalStatus ?: "SINGLE" },
      weddingAnniversary = existing?.weddingAnniversary?.ifBlank { null } ?: application.weddingAnniversary,
      fatherName = existing?.fatherName?.ifBlank { null } ?: application.fatherName,
      motherName = existing?.motherName?.ifBlank { null } ?: application.motherName,
      parentsPhone = existing?.parentsPhone?.ifBlank { null } ?: application.parentsPhone,
      spouseName = existing?.spouseName?.ifBlank { null } ?: application.spouseName,
      childrenCount = maxOf(existing?.childrenCount ?: 0, application.childrenCount, resolvedChildren.size),
      children = resolvedChildren,
      familyId = resolvedFamilyId,
      familyName = resolvedFamilyName,
      familyRole = resolvedFamilyRole,
      familyMembers = resolvedFamilyMembers,
      churchJoiningDate = existing?.churchJoiningDate?.ifBlank { null } ?: "Today",
      membershipStatus = "ACTIVE",
      baptismStatus = existing?.baptismStatus?.ifBlank { null } ?: application.baptismStatus,
      baptismDate = existing?.baptismDate?.ifBlank { null } ?: application.baptismDate,
      baptismPlace = existing?.baptismPlace?.ifBlank { null } ?: application.baptismPlace,
      baptizedBy = existing?.baptizedBy?.ifBlank { null } ?: application.baptizedBy,
      holySpiritBaptized = (existing?.holySpiritBaptized == true) || application.holySpiritBaptized,
      acceptedChurchDoctrine = (existing?.acceptedChurchDoctrine == true) || application.acceptedChurchDoctrine,
      acceptedChurchDiscipline = (existing?.acceptedChurchDiscipline == true) || application.acceptedChurchDiscipline,
      committedToTitheOffering = (existing?.committedToTitheOffering == true) || application.committedToTitheOffering,
      committedToMonthlyDues = (existing?.committedToMonthlyDues == true) || application.committedToMonthlyDues,
      volunteeredGroups = resolvedVolunteeredGroups,
      ministryGroup = existing?.ministryGroup?.ifBlank { null }
        ?: application.ministryGroup.ifBlank { resolvedVolunteeredGroups.joinToString(", ") },
      verificationToken = token
    )

    val appIndex = inMemoryApplications.indexOfFirst { it.applicationId == application.applicationId }
    if (appIndex >= 0) {
      inMemoryApplications[appIndex] = application.copy(
        status = "APPROVED",
        reviewedBy = reviewerUid
      )
    }
    inMemoryMembers.removeAll { it.uid == newMember.uid }
    inMemoryMembers.add(newMember)
    _membersFlow.value = inMemoryMembers.toList()
    _pendingAppsFlow.value = inMemoryApplications.filter { it.status == "PENDING" }

    auth.currentUser ?: return@runCatching newMember

    val appRef = db.collection("membershipApplications").document(application.applicationId)
    appRef.update(
      mapOf(
        "status" to "APPROVED",
        "reviewedBy" to reviewerUid,
        "reviewedAt" to FieldValue.serverTimestamp()
      )
    ).await()

    saveMemberProfile(newMember).getOrThrow()

    val approvalUserUpdates = hashMapOf<String, Any?>(
      "accountStatus" to AccountStatus.APPROVED.name,
      "membershipId" to newMembershipId,
      "familyId" to resolvedFamilyId,
      "profileCompleted" to true,
      "updatedAt" to FieldValue.serverTimestamp()
    )
    if (resolvedPhoto.isNotBlank()) {
      approvalUserUpdates["photoUrl"] = resolvedPhoto
    }
    db.collection("users").document(application.uid).update(approvalUserUpdates).await()

    newMember
  }

  suspend fun rejectApplication(
    applicationId: String,
    reviewerUid: String,
    reason: String
  ): Result<Unit> = runCatching {
    val appIndex = inMemoryApplications.indexOfFirst { it.applicationId == applicationId }
    if (appIndex >= 0) {
      inMemoryApplications[appIndex] = inMemoryApplications[appIndex].copy(
        status = "REJECTED",
        reviewNote = reason,
        reviewedBy = reviewerUid
      )
    }
    _pendingAppsFlow.value = inMemoryApplications.filter { it.status == "PENDING" }

    auth.currentUser ?: return@runCatching
    db.collection("membershipApplications").document(applicationId).update(
      mapOf(
        "status" to "REJECTED",
        "reviewNote" to reason,
        "reviewedBy" to reviewerUid,
        "reviewedAt" to FieldValue.serverTimestamp()
      )
    ).await()
  }
}
