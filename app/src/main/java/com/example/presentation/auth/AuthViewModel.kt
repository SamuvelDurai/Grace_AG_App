package com.example.presentation.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.AccountStatus
import com.example.core.model.BelieverMember
import com.example.core.model.UserProfile
import com.example.core.model.UserRole
import com.example.data.auth.AuthRepository
import com.example.data.auth.SessionManager
import com.example.data.member.MemberRepository
import com.example.data.user.UserRepository
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthProvider
import com.example.core.util.ChurchIdGenerator
import com.example.core.util.toFriendlyMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
  data object Initial : AuthUiState
  data object Loading : AuthUiState
  data class Unauthenticated(val message: String? = null) : AuthUiState
  data class Authenticated(val profile: UserProfile) : AuthUiState
  data class Error(val message: String) : AuthUiState
}

class AuthViewModel(
  private val authRepository: AuthRepository,
  private val userRepository: UserRepository,
  private val memberRepository: MemberRepository,
  private val sessionManager: SessionManager
) : ViewModel() {

  private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Initial)
  val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

  // Phone Verification State (Firebase PhoneAuthProvider)
  val phoneNumber = MutableStateFlow("")
  val otpCode = MutableStateFlow("")
  val isOtpSent = MutableStateFlow(false)
  val timerSeconds = MutableStateFlow(60)
  val isPhoneLoading = MutableStateFlow(false)
  val phoneError = MutableStateFlow<String?>(null)

  // Email Sign-In / Sign-Up & Registration State
  val isEmailLoading = MutableStateFlow(false)
  val authActionError = MutableStateFlow<String?>(null)
  val authInfoMessage = MutableStateFlow<String?>(null)
  val isSubmittingRegistration = MutableStateFlow(false)
  val registrationError = MutableStateFlow<String?>(null)

  private var phoneVerificationId: String? = null
  private var phoneResendToken: PhoneAuthProvider.ForceResendingToken? = null
  private var timerJob: Job? = null

  private enum class LoginOrigin {
    AUTO_RESTORE,
    SIGN_IN,
    SIGN_UP,
    GOOGLE_OR_PHONE
  }

  private var pendingLoginOrigin: LoginOrigin = LoginOrigin.AUTO_RESTORE
  private var profileWatchJob: Job? = null
  private var inFlightProfileUid: String? = null

  init {
    restoreSavedSessionIfFirebaseAuthenticated()
    observeAuthState()
  }

  private fun restoreSavedSessionIfFirebaseAuthenticated() {
    val firebaseUser = authRepository.currentUser
    if (firebaseUser == null) {
      sessionManager.clearSession()
      return
    }
    // Wait for server-verified profile check in observeAuthState() before entering dashboard,
    // so an admin-deleted account can never auto-login from stale local cache.
    _uiState.value = AuthUiState.Loading
  }

  private fun observeAuthState() {
    viewModelScope.launch {
      authRepository.observeAuthState().collect { firebaseUser ->
        if (firebaseUser != null) {
          val origin = pendingLoginOrigin
          pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
          loadUserProfile(firebaseUser, origin)
        } else {
          profileWatchJob?.cancel()
          profileWatchJob = null
          inFlightProfileUid = null
          sessionManager.clearSession()
          val existingMessage = authActionError.value
          _uiState.value = AuthUiState.Unauthenticated(existingMessage)
        }
      }
    }
  }

  private fun applyAuthenticatedProfile(profile: UserProfile) {
    sessionManager.saveSession(profile)
    _uiState.value = AuthUiState.Authenticated(profile)
    startWatchingUserProfile(profile.uid)
  }

  private fun startWatchingUserProfile(uid: String) {
    if (uid.isBlank()) return
    profileWatchJob?.cancel()
    profileWatchJob = viewModelScope.launch {
      userRepository.observeUserProfileWithServerStatus(uid).collect { snap ->
        if (authRepository.currentUser?.uid != uid) return@collect
        if (snap.profile == null && !snap.isFromCache) {
          forceSignOutDeletedAccount(
            reason = "Your account was removed by the church admin. Please sign up to create a new account."
          )
        } else if (snap.profile != null) {
          val currentProfile = (_uiState.value as? AuthUiState.Authenticated)?.profile
          if (currentProfile != null && currentProfile.uid == uid && currentProfile != snap.profile) {
            sessionManager.saveSession(snap.profile)
            _uiState.value = AuthUiState.Authenticated(snap.profile)
          }
        }
      }
    }
  }

  private suspend fun forceSignOutDeletedAccount(reason: String) {
    profileWatchJob?.cancel()
    profileWatchJob = null
    inFlightProfileUid = null
    sessionManager.clearSession()
    phoneNumber.value = ""
    otpCode.value = ""
    isOtpSent.value = false
    phoneVerificationId = null
    phoneResendToken = null
    timerJob?.cancel()
    authActionError.value = reason
    _uiState.value = AuthUiState.Unauthenticated(reason)
    authRepository.deleteCurrentAuthUserQuietly()
    authRepository.signOutLocal()
  }

  fun clearAuthMessages() {
    authActionError.value = null
    authInfoMessage.value = null
    phoneError.value = null
  }

  fun loadUserProfile(firebaseUser: FirebaseUser) {
    loadUserProfile(firebaseUser, LoginOrigin.AUTO_RESTORE)
  }

  private fun loadUserProfile(firebaseUser: FirebaseUser, origin: LoginOrigin) {
    if (inFlightProfileUid == firebaseUser.uid) return
    inFlightProfileUid = firebaseUser.uid
    val existingAuth = (_uiState.value as? AuthUiState.Authenticated)?.profile
    if (existingAuth == null) {
      _uiState.value = AuthUiState.Loading
    }
    viewModelScope.launch {
      try {
        val fetchResult = userRepository.getUserProfileFromServer(firebaseUser.uid)
        val fetched = fetchResult.profile
        val confirmedFromServer = fetchResult.confirmedFromServer
        val isDeletedTombstone = userRepository.isAccountDeleted(firebaseUser.uid)
        val email = firebaseUser.email ?: ""
        val displayName = firebaseUser.displayName ?: ""
        val phone = firebaseUser.phoneNumber ?: phoneNumber.value
        val isBootstrapOwner = OWNER_EMAILS.any { it.equals(email, ignoreCase = true) }

        // If this account was deleted by an Admin/Pastor (tombstone present or server confirmed /users/{uid} missing),
        // stay logged out and require a fresh Sign Up instead of auto-logging in or silently recreating the profile.
        if (fetched == null && isDeletedTombstone && origin != LoginOrigin.SIGN_UP && !isBootstrapOwner) {
          forceSignOutDeletedAccount(
            reason = "Your account was deleted by the church admin. Please tap Sign Up to create a new account."
          )
          return@launch
        }
        if (fetched == null && confirmedFromServer && (origin == LoginOrigin.AUTO_RESTORE || origin == LoginOrigin.SIGN_IN) && !isBootstrapOwner) {
          val pastorInviteCheck = userRepository.findMatchingPastorInvite(email, phone)
          val adminClaimedCheck = userRepository.isChurchAdminClaimed()
          if (pastorInviteCheck == null && adminClaimedCheck) {
            forceSignOutDeletedAccount(
              reason = if (origin == LoginOrigin.SIGN_IN) {
                "No active account found for this login. Your account may have been removed — please tap Sign Up to register."
              } else {
                "Your account was removed by the church admin. Please sign up to create a new account."
              }
            )
            return@launch
          }
        }
        if (fetched == null && !confirmedFromServer && origin == LoginOrigin.AUTO_RESTORE) {
          val savedProfile = sessionManager.getSavedProfile()
          if (savedProfile != null && savedProfile.uid == firebaseUser.uid && !isDeletedTombstone) {
            applyAuthenticatedProfile(savedProfile)
            return@launch
          }
        }

        val resolvedProfile = if (fetched != null) {
          when {
            isBootstrapOwner &&
              (fetched.userRole != UserRole.SUPER_ADMIN || fetched.status != AccountStatus.APPROVED || !fetched.profileCompleted) -> {
              val upgraded = fetched.copy(
                role = UserRole.SUPER_ADMIN.name,
                accountStatus = AccountStatus.APPROVED.name,
                displayName = fetched.displayName.ifBlank { displayName.ifBlank { "Church Admin" } },
                email = fetched.email.ifBlank { email },
                profileCompleted = true
              )
              userRepository.updateUserProfile(upgraded)
              userRepository.seedDefaultChurchInfo(adminUid = firebaseUser.uid, adminEmail = email)
              upgraded
            }
            fetched.userRole == UserRole.BELIEVER -> {
              val invite = userRepository.findMatchingPastorInvite(email, phone)
              if (invite != null) {
                val promoted = fetched.copy(
                  role = UserRole.PASTOR.name,
                  accountStatus = AccountStatus.APPROVED.name,
                  displayName = fetched.displayName.ifBlank { (invite["displayName"] as? String) ?: displayName.ifBlank { "Pastor" } },
                  phoneNumber = fetched.phoneNumber.ifBlank { (invite["phoneNormalized"] as? String) ?: phone },
                  email = fetched.email.ifBlank { email },
                  membershipId = fetched.membershipId.ifBlank {
                    (invite["membershipId"] as? String)?.takeIf { it.isNotBlank() }
                      ?: userRepository.allocatePastorId(fetched.churchId.ifBlank { "church_main" })
                  },
                  profileCompleted = true
                )
                userRepository.updateUserProfile(promoted)
                promoted
              } else if (!fetched.profileCompleted &&
                (fetched.status == AccountStatus.APPROVED || userRepository.hasMembershipApplication(firebaseUser.uid))
              ) {
                val synced = fetched.copy(profileCompleted = true)
                userRepository.updateUserProfile(synced)
                synced
              } else {
                fetched
              }
            }
            !fetched.profileCompleted && (fetched.userRole == UserRole.PASTOR || fetched.userRole == UserRole.SUPER_ADMIN) -> {
              val synced = fetched.copy(profileCompleted = true)
              userRepository.updateUserProfile(synced)
              synced
            }
            else -> fetched
          }
        } else {
          if (isDeletedTombstone && origin == LoginOrigin.SIGN_UP) {
            userRepository.clearDeletedAccountTombstone(firebaseUser.uid)
          }
          val pastorInvite = userRepository.findMatchingPastorInvite(email, phone)
          val adminClaimed = userRepository.isChurchAdminClaimed()
          val isInitialAdmin = isBootstrapOwner || (pastorInvite == null && !adminClaimed)

          val (initialRole, initialStatus, initialCompleted) = when {
            isInitialAdmin -> Triple(UserRole.SUPER_ADMIN, AccountStatus.APPROVED, true)
            pastorInvite != null -> Triple(UserRole.PASTOR, AccountStatus.APPROVED, true)
            else -> Triple(UserRole.BELIEVER, AccountStatus.PENDING, false)
          }

          val resolvedName = when {
            pastorInvite != null -> (pastorInvite["displayName"] as? String)?.ifBlank { displayName } ?: displayName.ifBlank { "Pastor" }
            isInitialAdmin -> displayName.ifBlank { "Church Admin" }
            else -> displayName
          }

          val resolvedMembershipId = when {
            isInitialAdmin -> ChurchIdGenerator.adminId()
            pastorInvite != null -> (pastorInvite["membershipId"] as? String)?.takeIf { it.isNotBlank() }
              ?: userRepository.allocatePastorId("church_main")
            else -> ""
          }

          val newProfile = UserProfile(
            uid = firebaseUser.uid,
            displayName = resolvedName,
            email = email,
            phoneNumber = (pastorInvite?.get("phoneNormalized") as? String)?.ifBlank { phone } ?: phone,
            role = initialRole.name,
            churchId = "church_main",
            accountStatus = initialStatus.name,
            membershipId = resolvedMembershipId,
            photoUrl = firebaseUser.photoUrl?.toString().orEmpty(),
            profileCompleted = initialCompleted
          )
          val createResult = userRepository.createUserProfile(newProfile)
          if (createResult.isSuccess && isInitialAdmin) {
            userRepository.seedDefaultChurchInfo(
              adminUid = firebaseUser.uid,
              adminEmail = email
            )
          }
          if (createResult.isFailure) {
            userRepository.getUserProfile(firebaseUser.uid) ?: newProfile
          } else {
            newProfile
          }
        }

        applyAuthenticatedProfile(resolvedProfile)
      } finally {
        if (inFlightProfileUid == firebaseUser.uid) {
          inFlightProfileUid = null
        }
      }
    }
  }

  fun signInWithEmail(email: String, password: String) {
    val cleanEmail = email.trim()
    if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
      authActionError.value = "Please enter a valid email address."
      return
    }
    if (password.isBlank()) {
      authActionError.value = "Please enter your password."
      return
    }
    clearAuthMessages()
    isEmailLoading.value = true
    pendingLoginOrigin = LoginOrigin.SIGN_IN
    viewModelScope.launch {
      val result = authRepository.signInWithEmail(cleanEmail, password)
      isEmailLoading.value = false
      result.onSuccess { user ->
        loadUserProfile(user, LoginOrigin.SIGN_IN)
      }.onFailure { e ->
        pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
        authActionError.value = e.toFriendlyMessage("Invalid email or password. Please check your credentials.")
      }
    }
  }

  fun signUpWithEmail(email: String, password: String, confirmPassword: String) {
    val cleanEmail = email.trim()
    if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
      authActionError.value = "Please enter a valid email address."
      return
    }
    if (password.length < 6) {
      authActionError.value = "Password must be at least 6 characters."
      return
    }
    if (password != confirmPassword) {
      authActionError.value = "Passwords do not match."
      return
    }
    clearAuthMessages()
    isEmailLoading.value = true
    pendingLoginOrigin = LoginOrigin.SIGN_UP
    viewModelScope.launch {
      val result = authRepository.signUpWithEmail(cleanEmail, password)
      isEmailLoading.value = false
      result.onSuccess { user ->
        loadUserProfile(user, LoginOrigin.SIGN_UP)
      }.onFailure { e ->
        if (e is com.google.firebase.auth.FirebaseAuthUserCollisionException) {
          // If this email belonged to an admin-deleted account whose Auth record wasn't removed yet,
          // let them re-register cleanly after verifying their password and confirming /deletedAccounts/{uid}.
          val signInAttempt = authRepository.signInWithEmail(cleanEmail, password)
          val existingUser = signInAttempt.getOrNull()
          if (existingUser != null) {
            val isDeleted = userRepository.isAccountDeleted(existingUser.uid)
            val existingProfile = userRepository.getUserProfileFromServer(existingUser.uid).profile
            if (isDeleted && existingProfile == null) {
              loadUserProfile(existingUser, LoginOrigin.SIGN_UP)
              return@launch
            }
            authRepository.signOutLocal()
          }
        }
        pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
        authActionError.value = e.toFriendlyMessage("Unable to create account with this email.")
      }
    }
  }

  fun sendPasswordReset(email: String) {
    val cleanEmail = email.trim()
    if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
      authActionError.value = "Enter your email address first to reset your password."
      return
    }
    clearAuthMessages()
    isEmailLoading.value = true
    viewModelScope.launch {
      val result = authRepository.sendPasswordReset(cleanEmail)
      isEmailLoading.value = false
      result.onSuccess {
        authInfoMessage.value = "Password reset link sent to $cleanEmail"
      }.onFailure { e ->
        authActionError.value = e.toFriendlyMessage("Could not send password reset email. Please try again.")
      }
    }
  }

  fun signInWithGoogle(activity: Activity) {
    clearAuthMessages()
    _uiState.value = AuthUiState.Loading
    pendingLoginOrigin = LoginOrigin.GOOGLE_OR_PHONE
    val credentialManager = CredentialManager.create(activity)
    viewModelScope.launch {
      val result = authRepository.signInWithGoogle(activity, credentialManager)
      result.onSuccess { user ->
        loadUserProfile(user, LoginOrigin.GOOGLE_OR_PHONE)
      }.onFailure { e ->
        pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
        val errMsg = e.toFriendlyMessage("Google Sign-In could not be completed. Please try again.")
        authActionError.value = errMsg
        _uiState.value = AuthUiState.Unauthenticated(errMsg)
      }
    }
  }

  fun sendPhoneOtp(
    phone: String,
    activity: Activity,
    countryCode: String = "+91",
    onCodeSent: () -> Unit = {}
  ) {
    val e164Phone = com.example.core.util.PhoneNumberHelper.toE164OrNull(phone, countryCode)
    if (e164Phone == null) {
      phoneError.value = if (countryCode == "+91") {
        "Enter a valid 10-digit mobile number"
      } else {
        "Enter a valid mobile number for $countryCode"
      }
      return
    }

    clearAuthMessages()
    phoneNumber.value = e164Phone
    isPhoneLoading.value = true

    authRepository.sendPhoneVerificationCode(
      phoneNumberE164 = e164Phone,
      activity = activity,
      resendToken = phoneResendToken,
      onVerificationCompleted = { credential ->
        pendingLoginOrigin = LoginOrigin.GOOGLE_OR_PHONE
        viewModelScope.launch {
          val result = authRepository.signInWithPhoneCredential(credential)
          isPhoneLoading.value = false
          result.onSuccess { user ->
            loadUserProfile(user, LoginOrigin.GOOGLE_OR_PHONE)
          }.onFailure { e ->
            pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
            phoneError.value = e.toFriendlyMessage("Phone verification failed. Please try again.")
          }
        }
      },
      onCodeSent = { verificationId, token ->
        phoneVerificationId = verificationId
        phoneResendToken = token
        isPhoneLoading.value = false
        isOtpSent.value = true
        startTimer()
        onCodeSent()
      },
      onVerificationFailed = { err ->
        isPhoneLoading.value = false
        phoneError.value = err
      }
    )
  }

  private fun startTimer() {
    timerJob?.cancel()
    timerSeconds.value = 60
    timerJob = viewModelScope.launch {
      while (timerSeconds.value > 0) {
        delay(1000)
        timerSeconds.value -= 1
      }
    }
  }

  fun verifyPhoneOtp(
    code: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
  ) {
    if (code.length != 6 || !code.all { it.isDigit() }) {
      onError("Please enter the 6-digit SMS verification code")
      return
    }
    val verificationId = phoneVerificationId
    if (verificationId.isNullOrBlank()) {
      onError("Verification session expired. Please request a new OTP.")
      return
    }

    isPhoneLoading.value = true
    pendingLoginOrigin = LoginOrigin.GOOGLE_OR_PHONE
    viewModelScope.launch {
      val result = authRepository.signInWithPhoneOtpCode(verificationId, code)
      isPhoneLoading.value = false
      result.onSuccess { user ->
        loadUserProfile(user, LoginOrigin.GOOGLE_OR_PHONE)
        onSuccess()
      }.onFailure { e ->
        pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
        onError(e.toFriendlyMessage("Invalid verification code. Please check and try again."))
      }
    }
  }

  suspend fun lookupFamilyHeadByIdOrPhone(
    query: String,
    churchId: String = "church_main"
  ): Result<BelieverMember?> {
    return memberRepository.lookupBelieverByIdOrPhone(query, churchId)
  }

  fun registerNewBeliever(
    fullName: String,
    phoneInput: String,
    emailInput: String,
    dateOfBirth: String,
    gender: String,
    address: String,
    baptismStatus: String,
    baptismDate: String = "",
    baptismPlace: String = "",
    baptizedBy: String = "",
    fatherName: String = "",
    motherName: String = "",
    spouseName: String = "",
    familyName: String = "",
    familyMembers: List<com.example.core.model.FamilyMemberEntry> = emptyList(),
    ministryGroup: String = "",
    profilePhotoUrl: String = "",
    familySetupMode: String = "INDIVIDUAL",
    joinTargetFamilyId: String = "",
    joinTargetFamilyName: String = "",
    joinRelationshipRole: String = "Family Member",
    pincode: String = "",
    occupation: String = "",
    maritalStatus: String = "SINGLE",
    weddingAnniversary: String = "",
    childrenCount: Int = 0,
    children: List<com.example.core.model.ChildEntry> = emptyList(),
    parentsPhone: String = "",
    holySpiritBaptized: Boolean = false,
    acceptedChurchDoctrine: Boolean = false,
    acceptedChurchDiscipline: Boolean = false,
    committedToTitheOffering: Boolean = false,
    committedToMonthlyDues: Boolean = false,
    volunteeredGroups: List<String> = emptyList(),
    onComplete: () -> Unit
  ) {
    val firebaseUser = authRepository.currentUser ?: return
    val current = (_uiState.value as? AuthUiState.Authenticated)?.profile
      ?: sessionManager.getSavedProfile()

    val cleanPhone = phoneInput.trim().ifBlank {
      phoneNumber.value.ifBlank { current?.phoneNumber ?: (firebaseUser.phoneNumber ?: "") }
    }
    val cleanEmail = emailInput.trim().ifBlank {
      current?.email?.ifBlank { null } ?: (firebaseUser.email ?: "")
    }
    val churchId = current?.churchId?.ifBlank { null } ?: "church_main"
    val cleanMaritalStatus = maritalStatus.ifBlank { "SINGLE" }
    val cleanSpouse = if (cleanMaritalStatus == "MARRIED") spouseName.trim() else ""
    val cleanAnniversary = if (cleanMaritalStatus == "MARRIED") weddingAnniversary.trim() else ""
    val cleanChildren = if (cleanMaritalStatus == "MARRIED" || cleanMaritalStatus == "WIDOWED") {
      children.filter { it.name.isNotBlank() }.mapIndexed { idx, child ->
        child.copy(
          id = child.id.ifBlank { "child_${idx + 1}" },
          name = child.name.trim(),
          gender = child.gender.trim(),
          dateOfBirth = child.dateOfBirth.trim()
        )
      }
    } else {
      emptyList()
    }
    val effectiveChildrenCount = if (cleanChildren.isNotEmpty()) {
      maxOf(childrenCount, cleanChildren.size)
    } else {
      0
    }
    val cleanGroups = volunteeredGroups.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val resolvedMinistryGroup = ministryGroup.trim().ifBlank { cleanGroups.joinToString(", ") }

    val effectiveMode = when {
      familySetupMode == "JOIN_EXISTING" && joinTargetFamilyId.isNotBlank() -> "JOIN_EXISTING"
      familySetupMode == "CREATE_HEAD" || familyMembers.isNotEmpty() || familyName.isNotBlank() -> "CREATE_HEAD"
      else -> "INDIVIDUAL"
    }

    val resolvedFamilyId = when (effectiveMode) {
      "JOIN_EXISTING" -> joinTargetFamilyId.trim()
      "CREATE_HEAD" -> current?.familyId?.ifBlank { null } ?: "fam_${firebaseUser.uid}"
      else -> ""
    }
    val resolvedFamilyName = when (effectiveMode) {
      "JOIN_EXISTING" -> joinTargetFamilyName.trim().ifBlank { "Church Family" }
      "CREATE_HEAD" -> familyName.trim().ifBlank { "${fullName.trim()} Family" }
      else -> ""
    }
    val resolvedFamilyRole = when (effectiveMode) {
      "JOIN_EXISTING" -> "FAMILY_MEMBER"
      "CREATE_HEAD" -> "FAMILY_HEAD"
      else -> "INDIVIDUAL"
    }

    val effectiveDependents = if (effectiveMode == "CREATE_HEAD") {
      val merged = familyMembers.toMutableList()
      if (cleanSpouse.isNotBlank() && merged.none { it.name.equals(cleanSpouse, ignoreCase = true) }) {
        merged.add(
          com.example.core.model.FamilyMemberEntry(
            id = "spouse_${firebaseUser.uid.take(6)}",
            name = cleanSpouse,
            relationship = "Spouse",
            gender = when (gender.lowercase()) {
              "male" -> "Female"
              "female" -> "Male"
              else -> ""
            }
          )
        )
      }
      cleanChildren.forEachIndexed { idx, child ->
        if (merged.none { it.name.equals(child.name, ignoreCase = true) }) {
          val rel = when (child.gender.lowercase()) {
            "male", "boy" -> "Son"
            "female", "girl" -> "Daughter"
            else -> "Child"
          }
          merged.add(
            com.example.core.model.FamilyMemberEntry(
              id = child.id.ifBlank { "child_${idx + 1}" },
              name = child.name,
              relationship = rel,
              dateOfBirth = child.dateOfBirth,
              gender = child.gender
            )
          )
        }
      }
      merged
    } else {
      emptyList()
    }

    val resolvedPhotoUrl = com.example.core.util.ProfilePhotoHelper.resolvePhotoUrl(
      profilePhotoUrl,
      current?.photoUrl,
      firebaseUser.photoUrl?.toString()
    )

    registrationError.value = null
    isSubmittingRegistration.value = true

    viewModelScope.launch {
      try {
        val membershipId = current?.membershipId?.ifBlank { null }
          ?: memberRepository.allocateMembershipId(churchId)
        val isJoiningExisting = effectiveMode == "JOIN_EXISTING" && resolvedFamilyId.isNotBlank()
        val initialUserFamilyId = if (isJoiningExisting) current?.familyId.orEmpty() else resolvedFamilyId
        val updatedProfile = UserProfile(
          uid = firebaseUser.uid,
          displayName = fullName.trim(),
          phoneNumber = cleanPhone,
          email = cleanEmail,
          churchId = churchId,
          role = current?.role ?: UserRole.BELIEVER.name,
          accountStatus = current?.accountStatus ?: AccountStatus.PENDING.name,
          membershipId = membershipId,
          familyId = initialUserFamilyId,
          photoUrl = resolvedPhotoUrl,
          profileCompleted = true
        )
        userRepository.updateUserProfile(updatedProfile).getOrThrow()

        userRepository.submitMembershipApplication(
          fullName = fullName.trim(),
          phoneNumber = cleanPhone,
          email = cleanEmail,
          address = address.trim(),
          dateOfBirth = dateOfBirth.trim(),
          gender = gender.trim(),
          baptismStatus = baptismStatus.ifBlank { "NOT_BAPTIZED" },
          churchId = churchId,
          familyId = resolvedFamilyId,
          familyName = resolvedFamilyName,
          familyMembers = effectiveDependents,
          profilePhotoUrl = resolvedPhotoUrl,
          pincode = pincode.trim(),
          occupation = occupation.trim(),
          maritalStatus = cleanMaritalStatus,
          weddingAnniversary = cleanAnniversary,
          spouseName = cleanSpouse,
          childrenCount = effectiveChildrenCount,
          children = cleanChildren,
          fatherName = fatherName.trim(),
          motherName = motherName.trim(),
          parentsPhone = parentsPhone.trim(),
          baptismDate = baptismDate.trim(),
          baptismPlace = baptismPlace.trim(),
          baptizedBy = baptizedBy.trim(),
          holySpiritBaptized = holySpiritBaptized,
          acceptedChurchDoctrine = acceptedChurchDoctrine,
          acceptedChurchDiscipline = acceptedChurchDiscipline,
          committedToTitheOffering = committedToTitheOffering,
          committedToMonthlyDues = committedToMonthlyDues,
          volunteeredGroups = cleanGroups,
          ministryGroup = resolvedMinistryGroup
        ).getOrThrow()

        val token = ChurchIdGenerator.verificationTokenFor(membershipId)
        val memberRecord = BelieverMember(
          memberId = "mem_${firebaseUser.uid}",
          uid = firebaseUser.uid,
          churchId = churchId,
          membershipId = membershipId,
          fullName = fullName.trim(),
          profilePhotoUrl = resolvedPhotoUrl,
          phoneNumber = cleanPhone,
          email = cleanEmail,
          dateOfBirth = dateOfBirth.trim(),
          gender = gender.trim(),
          occupation = occupation.trim(),
          address = address.trim(),
          pincode = pincode.trim(),
          maritalStatus = cleanMaritalStatus,
          weddingAnniversary = cleanAnniversary,
          fatherName = fatherName.trim(),
          motherName = motherName.trim(),
          parentsPhone = parentsPhone.trim(),
          spouseName = cleanSpouse,
          childrenCount = effectiveChildrenCount,
          children = cleanChildren,
          familyId = if (isJoiningExisting) "" else resolvedFamilyId,
          familyName = if (isJoiningExisting) "" else resolvedFamilyName,
          familyRole = if (isJoiningExisting) "INDIVIDUAL" else resolvedFamilyRole,
          familyMembers = effectiveDependents,
          churchJoiningDate = "Today",
          membershipStatus = if (updatedProfile.status == AccountStatus.APPROVED) "ACTIVE" else "PENDING",
          baptismStatus = baptismStatus.ifBlank { "NOT_BAPTIZED" },
          baptismDate = baptismDate.trim(),
          baptismPlace = baptismPlace.trim(),
          baptizedBy = baptizedBy.trim(),
          holySpiritBaptized = holySpiritBaptized,
          acceptedChurchDoctrine = acceptedChurchDoctrine,
          acceptedChurchDiscipline = acceptedChurchDiscipline,
          committedToTitheOffering = committedToTitheOffering,
          committedToMonthlyDues = committedToMonthlyDues,
          volunteeredGroups = cleanGroups,
          ministryGroup = resolvedMinistryGroup,
          verificationToken = token
        )
        memberRepository.saveMemberProfile(memberRecord).getOrThrow()

        var finalProfile = updatedProfile
        if (isJoiningExisting) {
          memberRepository.familyRepository.joinExistingFamily(
            targetFamilyId = resolvedFamilyId,
            joiningMember = memberRecord.copy(
              familyId = resolvedFamilyId,
              familyName = resolvedFamilyName,
              familyRole = resolvedFamilyRole
            ),
            relationshipRole = joinRelationshipRole
          ).getOrThrow()
          finalProfile = updatedProfile.copy(familyId = resolvedFamilyId)
        }

        applyAuthenticatedProfile(finalProfile)
        isSubmittingRegistration.value = false
        onComplete()
      } catch (e: Exception) {
        isSubmittingRegistration.value = false
        registrationError.value = e.toFriendlyMessage("Failed to save your details. Please try again.")
      }
    }
  }

  fun refreshProfile(onResult: ((AccountStatus?) -> Unit)? = null) {
    val uid = authRepository.currentUser?.uid
    if (uid != null) {
      viewModelScope.launch {
        val fetched = userRepository.getUserProfile(uid)
        if (fetched != null) {
          applyAuthenticatedProfile(fetched)
          onResult?.invoke(fetched.status)
        } else {
          onResult?.invoke(null)
        }
      }
    } else {
      onResult?.invoke(null)
    }
  }

  fun updateStaffProfile(
    updatedProfile: UserProfile,
    onResult: (Result<UserProfile>) -> Unit
  ) {
    val current = (_uiState.value as? AuthUiState.Authenticated)?.profile
      ?: sessionManager.getSavedProfile()
    val merged = (current ?: updatedProfile).copy(
      displayName = updatedProfile.displayName.trim(),
      phoneNumber = updatedProfile.phoneNumber.trim(),
      email = updatedProfile.email.trim(),
      photoUrl = updatedProfile.photoUrl.ifBlank { current?.photoUrl.orEmpty() },
      designation = updatedProfile.designation.trim(),
      bio = updatedProfile.bio.trim(),
      dateOfBirth = updatedProfile.dateOfBirth.trim(),
      officeHours = updatedProfile.officeHours.trim(),
      address = updatedProfile.address.trim(),
      ministryFocus = updatedProfile.ministryFocus.trim(),
      servingSince = updatedProfile.servingSince.trim(),
      profileCompleted = true
    )
    viewModelScope.launch {
      val result = userRepository.updateStaffProfileDetails(merged)
      if (result.isSuccess) {
        applyAuthenticatedProfile(merged)
        onResult(Result.success(merged))
      } else {
        onResult(Result.failure(result.exceptionOrNull() ?: IllegalStateException("Failed to save profile")))
      }
    }
  }

  fun updateStaffPhoto(
    photoDataUri: String,
    onResult: (Result<String>) -> Unit
  ) {
    val current = (_uiState.value as? AuthUiState.Authenticated)?.profile
      ?: sessionManager.getSavedProfile()
    if (current == null) {
      onResult(Result.failure(IllegalStateException("User session not found")))
      return
    }
    viewModelScope.launch {
      val result = userRepository.updateUserPhoto(current.uid, photoDataUri)
      if (result.isSuccess) {
        applyAuthenticatedProfile(current.copy(photoUrl = photoDataUri))
        onResult(Result.success(photoDataUri))
      } else {
        onResult(Result.failure(result.exceptionOrNull() ?: IllegalStateException("Failed to save photo")))
      }
    }
  }

  fun signOut(context: Context) {
    val credentialManager = CredentialManager.create(context)
    profileWatchJob?.cancel()
    profileWatchJob = null
    inFlightProfileUid = null
    pendingLoginOrigin = LoginOrigin.AUTO_RESTORE
    sessionManager.clearSession()
    phoneNumber.value = ""
    otpCode.value = ""
    isOtpSent.value = false
    clearAuthMessages()
    registrationError.value = null
    phoneVerificationId = null
    phoneResendToken = null
    timerJob?.cancel()
    _uiState.value = AuthUiState.Unauthenticated()

    viewModelScope.launch {
      authRepository.signOut(credentialManager)
    }
  }

  companion object {
    private val OWNER_EMAILS = setOf("samuveldurai6@gmail.com")
  }
}
