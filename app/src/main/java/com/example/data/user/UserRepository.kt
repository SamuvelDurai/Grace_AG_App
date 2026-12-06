package com.example.data.user

import android.content.Context
import com.example.core.model.AccountStatus
import com.example.core.model.UserProfile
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UserRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(FirestoreProvider.getInstance(context))

  private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

  data class UserProfileFetchResult(
    val profile: UserProfile?,
    val confirmedFromServer: Boolean
  )

  data class UserProfileSnapshot(
    val profile: UserProfile?,
    val isFromCache: Boolean
  )

  fun observeUserProfile(uid: String): Flow<UserProfile?> {
    return observeUserProfileWithServerStatus(uid).map { it.profile }
  }

  fun observeUserProfileWithServerStatus(uid: String): Flow<UserProfileSnapshot> {
    val docRef = db.collection("users").document(uid)
    return docRef.snapshots()
      .map { snapshot ->
        val profile = if (snapshot.exists()) {
          snapshot.toObject(UserProfile::class.java)?.let {
            if (it.uid.isBlank()) it.copy(uid = snapshot.id) else it
          }
        } else {
          null
        }
        UserProfileSnapshot(
          profile = profile,
          isFromCache = snapshot.metadata.isFromCache
        )
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.GET, docRef.path)
        emit(UserProfileSnapshot(profile = null, isFromCache = true))
      }
  }

  suspend fun getUserProfile(uid: String): UserProfile? = getUserProfileFromServer(uid).profile

  suspend fun getUserProfileFromServer(uid: String): UserProfileFetchResult {
    if (auth.currentUser == null) return UserProfileFetchResult(null, false)
    val docRef = db.collection("users").document(uid)
    return try {
      val snapshot = docRef.get(com.google.firebase.firestore.Source.SERVER).await()
      val profile = if (snapshot.exists()) {
        snapshot.toObject(UserProfile::class.java)?.let {
          if (it.uid.isBlank()) it.copy(uid = snapshot.id) else it
        }
      } else {
        null
      }
      UserProfileFetchResult(profile = profile, confirmedFromServer = true)
    } catch (e: CancellationException) {
      throw e
    } catch (serverErr: Exception) {
      try {
        val cached = docRef.get().await()
        val profile = if (cached.exists()) {
          cached.toObject(UserProfile::class.java)?.let {
            if (it.uid.isBlank()) it.copy(uid = cached.id) else it
          }
        } else {
          null
        }
        UserProfileFetchResult(profile = profile, confirmedFromServer = !cached.metadata.isFromCache)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(serverErr, OperationType.GET, docRef.path)
        UserProfileFetchResult(profile = null, confirmedFromServer = false)
      }
    }
  }

  suspend fun isAccountDeleted(uid: String): Boolean {
    if (auth.currentUser == null || uid.isBlank()) return false
    val docRef = db.collection("deletedAccounts").document(uid)
    return try {
      docRef.get(com.google.firebase.firestore.Source.SERVER).await().exists()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      try {
        docRef.get().await().exists()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        false
      }
    }
  }

  suspend fun clearDeletedAccountTombstone(uid: String) {
    if (auth.currentUser == null || uid.isBlank()) return
    try {
      db.collection("deletedAccounts").document(uid).delete().await()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Best-effort cleanup when user explicitly re-registers
    }
  }

  suspend fun isChurchAdminClaimed(churchId: String = "church_main"): Boolean {
    if (auth.currentUser == null) return true
    val docRef = db.collection("churches").document(churchId)
    return try {
      val snapshot = docRef.get().await()
      if (!snapshot.exists()) {
        false
      } else {
        !snapshot.getString("adminUid").isNullOrBlank()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, docRef.path)
      true
    }
  }

  suspend fun hasMembershipApplication(uid: String): Boolean {
    if (auth.currentUser == null) return false
    return try {
      val snapshot = db.collection("membershipApplications")
        .whereEqualTo("uid", uid)
        .limit(1)
        .get()
        .await()
      !snapshot.isEmpty
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, "membershipApplications?uid=$uid")
      false
    }
  }

  suspend fun allocatePastorId(churchId: String = "church_main"): String =
    com.example.core.util.ChurchIdGenerator.nextPastorId(db, churchId)

  suspend fun findMatchingPastorInvite(email: String?, phoneNumber: String?): Map<String, Any?>? {
    if (auth.currentUser == null) return null
    val emailLower = email?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    if (emailLower != null) {
      val emailDocRef = db.collection("pastorInvites").document("email_$emailLower")
      try {
        val snap = emailDocRef.get().await()
        if (snap.exists()) return snap.data
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // Ignore if not matching or missing
      }
    }

    val normalizedRawPhone = phoneNumber?.trim()?.takeIf { it.isNotBlank() }
    val cleanDigits = normalizedRawPhone?.filter { it.isDigit() } ?: ""
    val phoneCandidates = buildSet {
      if (normalizedRawPhone != null) add(normalizedRawPhone)
      if (cleanDigits.length == 10) add("+91$cleanDigits")
      if (cleanDigits.length > 10 && !normalizedRawPhone.orEmpty().startsWith("+")) {
        add("+$cleanDigits")
        add("+91${cleanDigits.takeLast(10)}")
      }
    }
    for (candidate in phoneCandidates) {
      val phoneDocRef = db.collection("pastorInvites").document("phone_$candidate")
      try {
        val snap = phoneDocRef.get().await()
        if (snap.exists()) return snap.data
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // Ignore if not matching or missing
      }
    }
    return null
  }

  suspend fun createUserProfile(profile: UserProfile): Result<Unit> = runCatching {
    val currentUid = auth.currentUser?.uid ?: return@runCatching
    val uid = profile.uid.ifBlank { currentUid }
    val docRef = db.collection("users").document(uid)
    val resolvedFamilyId = profile.familyId.ifBlank {
      if (profile.userRole == com.example.core.model.UserRole.BELIEVER) "fam_$uid" else ""
    }

    val payload = hashMapOf<String, Any?>(
      "uid" to uid,
      "phoneNumber" to profile.phoneNumber,
      "email" to profile.email,
      "displayName" to profile.displayName,
      "role" to profile.role,
      "churchId" to profile.churchId,
      "accountStatus" to profile.accountStatus,
      "membershipId" to profile.membershipId,
      "familyId" to resolvedFamilyId,
      "photoUrl" to profile.photoUrl,
      "profileCompleted" to profile.profileCompleted,
      "createdAt" to FieldValue.serverTimestamp(),
      "updatedAt" to FieldValue.serverTimestamp()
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

  suspend fun updateUserProfile(profile: UserProfile): Result<Unit> = runCatching {
    val currentUid = auth.currentUser?.uid ?: return@runCatching
    val uid = profile.uid.ifBlank { currentUid }
    val docRef = db.collection("users").document(uid)

    val payload = hashMapOf<String, Any?>(
      "uid" to uid,
      "displayName" to profile.displayName,
      "phoneNumber" to profile.phoneNumber,
      "email" to profile.email,
      "role" to profile.role,
      "churchId" to profile.churchId,
      "accountStatus" to profile.accountStatus,
      "membershipId" to profile.membershipId,
      "profileCompleted" to profile.profileCompleted,
      "updatedAt" to FieldValue.serverTimestamp()
    )
    if (profile.familyId.isNotBlank()) {
      payload["familyId"] = profile.familyId
    }
    if (profile.photoUrl.isNotBlank()) {
      payload["photoUrl"] = profile.photoUrl
    }
    if (profile.designation.isNotBlank()) payload["designation"] = profile.designation
    if (profile.bio.isNotBlank()) payload["bio"] = profile.bio
    if (profile.dateOfBirth.isNotBlank()) payload["dateOfBirth"] = profile.dateOfBirth
    if (profile.officeHours.isNotBlank()) payload["officeHours"] = profile.officeHours
    if (profile.address.isNotBlank()) payload["address"] = profile.address
    if (profile.ministryFocus.isNotBlank()) payload["ministryFocus"] = profile.ministryFocus
    if (profile.servingSince.isNotBlank()) payload["servingSince"] = profile.servingSince

    try {
      docRef.set(payload, SetOptions.merge()).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docRef.path)
      throw e
    }
  }

  suspend fun updateStaffProfileDetails(profile: UserProfile): Result<Unit> = runCatching {
    val currentUid = auth.currentUser?.uid ?: throw IllegalStateException("Not signed in")
    val uid = profile.uid.ifBlank { currentUid }
    val docRef = db.collection("users").document(uid)

    val payload = hashMapOf<String, Any?>(
      "displayName" to profile.displayName.trim(),
      "phoneNumber" to profile.phoneNumber.trim(),
      "email" to profile.email.trim(),
      "designation" to profile.designation.trim(),
      "bio" to profile.bio.trim(),
      "dateOfBirth" to profile.dateOfBirth.trim(),
      "officeHours" to profile.officeHours.trim(),
      "address" to profile.address.trim(),
      "ministryFocus" to profile.ministryFocus.trim(),
      "servingSince" to profile.servingSince.trim(),
      "profileCompleted" to true,
      "updatedAt" to FieldValue.serverTimestamp()
    )
    if (profile.photoUrl.isNotBlank()) {
      payload["photoUrl"] = profile.photoUrl
    }

    try {
      docRef.set(payload, SetOptions.merge()).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docRef.path)
      throw e
    }
  }

  suspend fun updateUserPhoto(uid: String, photoUrl: String): Result<Unit> = runCatching {
    val targetUid = uid.ifBlank { auth.currentUser?.uid ?: throw IllegalStateException("Not signed in") }
    val docRef = db.collection("users").document(targetUid)
    val payload = hashMapOf<String, Any?>(
      "photoUrl" to photoUrl,
      "updatedAt" to FieldValue.serverTimestamp()
    )
    try {
      docRef.set(payload, SetOptions.merge()).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docRef.path)
      throw e
    }
  }

  suspend fun submitMembershipApplication(
    fullName: String,
    phoneNumber: String,
    email: String,
    address: String,
    dateOfBirth: String = "",
    gender: String = "",
    baptismStatus: String = "NOT_BAPTIZED",
    churchId: String = "church_main",
    familyId: String = "",
    familyName: String = "",
    familyMembers: List<com.example.core.model.FamilyMemberEntry> = emptyList(),
    profilePhotoUrl: String = "",
    pincode: String = "",
    occupation: String = "",
    maritalStatus: String = "SINGLE",
    weddingAnniversary: String = "",
    spouseName: String = "",
    childrenCount: Int = 0,
    children: List<com.example.core.model.ChildEntry> = emptyList(),
    fatherName: String = "",
    motherName: String = "",
    parentsPhone: String = "",
    baptismDate: String = "",
    baptismPlace: String = "",
    baptizedBy: String = "",
    holySpiritBaptized: Boolean = false,
    acceptedChurchDoctrine: Boolean = false,
    acceptedChurchDiscipline: Boolean = false,
    committedToTitheOffering: Boolean = false,
    committedToMonthlyDues: Boolean = false,
    volunteeredGroups: List<String> = emptyList(),
    ministryGroup: String = ""
  ): Result<String> = runCatching {
    val uid = auth.currentUser?.uid ?: return@runCatching ""
    val docRef = db.collection("membershipApplications").document(uid)
    val resolvedFamilyId = familyId.trim()
    val resolvedFamilyName = familyName.trim()
    val serializedMembers = familyMembers.map { entry ->
      mapOf(
        "id" to entry.id,
        "name" to entry.name,
        "relationship" to entry.relationship,
        "dateOfBirth" to entry.dateOfBirth,
        "gender" to entry.gender,
        "baptismStatus" to entry.baptismStatus,
        "phoneNumber" to entry.phoneNumber
      )
    }
    val serializedChildren = children.mapIndexed { idx, child ->
      mapOf(
        "id" to child.id.ifBlank { "child_${idx + 1}" },
        "name" to child.name.trim(),
        "gender" to child.gender.trim(),
        "dateOfBirth" to child.dateOfBirth.trim()
      )
    }
    val cleanGroups = volunteeredGroups.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val payload = hashMapOf<String, Any?>(
      "applicationId" to uid,
      "uid" to uid,
      "churchId" to churchId,
      "fullName" to fullName.trim(),
      "phoneNumber" to phoneNumber.trim(),
      "email" to email.trim(),
      "dateOfBirth" to dateOfBirth.trim(),
      "gender" to gender.trim(),
      "occupation" to occupation.trim(),
      "address" to address.trim(),
      "pincode" to pincode.trim(),
      "maritalStatus" to maritalStatus.ifBlank { "SINGLE" },
      "weddingAnniversary" to weddingAnniversary.trim(),
      "spouseName" to spouseName.trim(),
      "childrenCount" to childrenCount.coerceAtLeast(serializedChildren.size),
      "children" to serializedChildren,
      "fatherName" to fatherName.trim(),
      "motherName" to motherName.trim(),
      "parentsPhone" to parentsPhone.trim(),
      "baptismStatus" to baptismStatus.ifBlank { "NOT_BAPTIZED" },
      "baptismDate" to baptismDate.trim(),
      "baptismPlace" to baptismPlace.trim(),
      "baptizedBy" to baptizedBy.trim(),
      "holySpiritBaptized" to holySpiritBaptized,
      "acceptedChurchDoctrine" to acceptedChurchDoctrine,
      "acceptedChurchDiscipline" to acceptedChurchDiscipline,
      "committedToTitheOffering" to committedToTitheOffering,
      "committedToMonthlyDues" to committedToMonthlyDues,
      "volunteeredGroups" to cleanGroups,
      "ministryGroup" to ministryGroup.trim().ifBlank { cleanGroups.joinToString(", ") },
      "familyId" to resolvedFamilyId,
      "familyName" to resolvedFamilyName,
      "familyMembersCount" to (1 + familyMembers.size),
      "familyMembers" to serializedMembers,
      "status" to AccountStatus.PENDING.name,
      "submittedAt" to FieldValue.serverTimestamp()
    )
    if (profilePhotoUrl.isNotBlank()) {
      payload["profilePhotoUrl"] = profilePhotoUrl
    }

    try {
      docRef.set(payload, SetOptions.merge()).await()
      uid
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docRef.path)
      throw e
    }
  }

  suspend fun seedDefaultChurchInfo(
    adminUid: String = auth.currentUser?.uid ?: "",
    adminEmail: String = auth.currentUser?.email ?: ""
  ): Result<Unit> = runCatching {
    if (auth.currentUser == null) return Result.success(Unit)
    val docRef = db.collection("churches").document("church_main")
    val payload = hashMapOf<String, Any?>(
      "churchId" to "church_main",
      "name" to "GRACE AG",
      "address" to "123 Faith Avenue, Chennai, Tamil Nadu",
      "phone" to "+91 44 2456 7890",
      "email" to adminEmail.ifBlank { "office@gracechurch.org" },
      "defaultLanguage" to "en",
      "serviceTimings" to "Sunday 09:00 AM (Tamil), 11:00 AM (English)",
      "monthlyDuesAmount" to 500.0,
      "adminUid" to adminUid,
      "adminEmail" to adminEmail,
      "createdAt" to FieldValue.serverTimestamp()
    )
    try {
      docRef.set(payload, SetOptions.merge()).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docRef.path)
      throw e
    }
  }
}
