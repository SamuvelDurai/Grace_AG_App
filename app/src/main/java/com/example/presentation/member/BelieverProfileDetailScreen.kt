package com.example.presentation.member

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BelieverMember
import com.example.core.model.ChildEntry
import com.example.core.model.FamilyMemberEntry
import com.example.core.model.VOLUNTEER_FELLOWSHIP_GROUPS
import com.example.core.util.ProfilePhotoHelper
import com.example.data.member.MemberRepository
import com.example.presentation.auth.BaptismDetailsSection
import com.example.presentation.auth.CommitmentsChecklistSection
import com.example.presentation.auth.FellowshipVolunteerSection
import com.example.presentation.auth.MaritalAndChildrenSection
import com.example.presentation.auth.ParentsDetailsSection
import com.example.presentation.common.MemberAvatar
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.CleanBackground
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BelieverProfileDetailScreen(
  member: BelieverMember,
  memberRepository: MemberRepository,
  onNavigateBack: () -> Unit,
  onPhotoUpdated: () -> Unit = {},
  churchName: String = "GRACE AG",
  churchLogoUrl: String = "",
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  var showDigitalCard by remember { mutableStateOf(false) }
  var saveSuccessMessage by remember { mutableStateOf<String?>(null) }
  var saveErrorMessage by remember { mutableStateOf<String?>(null) }
  var isSaving by remember { mutableStateOf(false) }
  var isEncodingPhoto by remember { mutableStateOf(false) }
  var photoStatusMessage by remember { mutableStateOf<String?>(null) }
  var showConnectDialog by remember { mutableStateOf(false) }
  var showJoinFamilyDialog by remember { mutableStateOf(false) }
  var showLeaveFamilyConfirm by remember { mutableStateOf(false) }
  var editingLinkedRoleEntry by remember { mutableStateOf<FamilyMemberEntry?>(null) }
  var hasUnsavedEdits by remember(member.uid) { mutableStateOf(false) }

  // 1. Personal & Residential Fields
  var fullName by remember(member.uid) { mutableStateOf(member.fullName) }
  var phoneNumber by remember(member.uid) { mutableStateOf(member.phoneNumber) }
  var email by remember(member.uid) { mutableStateOf(member.email) }
  var dateOfBirth by remember(member.uid) { mutableStateOf(member.dateOfBirth) }
  var gender by remember(member.uid) { mutableStateOf(member.gender) }
  var occupation by remember(member.uid) { mutableStateOf(member.occupation) }
  var address by remember(member.uid) { mutableStateOf(member.address) }
  var pincode by remember(member.uid) { mutableStateOf(member.pincode) }
  var selectedPhotoUri by remember(member.uid) { mutableStateOf(member.profilePhotoUrl) }

  // 2. Marital Status & Children Fields
  var maritalStatus by remember(member.uid) { mutableStateOf(member.maritalStatus.ifBlank { "SINGLE" }) }
  var spouseName by remember(member.uid) { mutableStateOf(member.spouseName) }
  var weddingAnniversary by remember(member.uid) { mutableStateOf(member.weddingAnniversary) }
  var childrenCount by remember(member.uid) {
    mutableIntStateOf(maxOf(member.childrenCount, member.children.size).coerceIn(0, 10))
  }
  var children by remember(member.uid) {
    val count = maxOf(member.childrenCount, member.children.size).coerceIn(0, 10)
    mutableStateOf(
      List(count) { idx ->
        member.children.getOrNull(idx) ?: ChildEntry(id = "child_${idx + 1}")
      }
    )
  }

  // 3. Parents' Fields
  var fatherName by remember(member.uid) { mutableStateOf(member.fatherName) }
  var motherName by remember(member.uid) { mutableStateOf(member.motherName) }
  var parentsPhone by remember(member.uid) { mutableStateOf(member.parentsPhone) }

  // 4. Baptism & Spiritual Fields
  var baptismStatus by remember(member.uid) { mutableStateOf(member.baptismStatus.ifBlank { "NOT_BAPTIZED" }) }
  var baptismDate by remember(member.uid) { mutableStateOf(member.baptismDate) }
  var baptismPlace by remember(member.uid) { mutableStateOf(member.baptismPlace) }
  var baptizedBy by remember(member.uid) { mutableStateOf(member.baptizedBy) }
  var holySpiritBaptized by remember(member.uid) { mutableStateOf(member.holySpiritBaptized) }

  // 5. Fellowship & Volunteer Groups
  val initialGroups = remember(member.uid, member.volunteeredGroups, member.ministryGroup) {
    if (member.volunteeredGroups.isNotEmpty()) {
      member.volunteeredGroups
    } else {
      VOLUNTEER_FELLOWSHIP_GROUPS.filter { grp ->
        member.ministryGroup.contains(grp, ignoreCase = true)
      }
    }
  }
  var volunteeredGroups by remember(member.uid) { mutableStateOf(initialGroups) }
  var ministryGroup by remember(member.uid) { mutableStateOf(member.ministryGroup) }

  // 6. Church Doctrine & Tithe Commitments
  var acceptedChurchDoctrine by remember(member.uid) { mutableStateOf(member.acceptedChurchDoctrine) }
  var acceptedChurchDiscipline by remember(member.uid) { mutableStateOf(member.acceptedChurchDiscipline) }
  var committedToTitheOffering by remember(member.uid) { mutableStateOf(member.committedToTitheOffering) }
  var committedToMonthlyDues by remember(member.uid) { mutableStateOf(member.committedToMonthlyDues) }

  // 7. Household Family Fields
  val observedFamily by memberRepository.familyRepository
    .observeFamilyForMember(member.uid, member.familyId)
    .collectAsState(initial = null)
  var familyName by remember(member.uid) { mutableStateOf(member.familyName) }
  var familyMembers by remember(member.uid) { mutableStateOf(member.familyMembers) }

  // Sync loaded Firestore data if member snapshot updates before user starts editing
  LaunchedEffect(member) {
    if (selectedPhotoUri.isBlank() && member.profilePhotoUrl.isNotBlank()) {
      selectedPhotoUri = member.profilePhotoUrl
    }
    if (!hasUnsavedEdits) {
      fullName = member.fullName
      phoneNumber = member.phoneNumber
      email = member.email
      dateOfBirth = member.dateOfBirth
      gender = member.gender
      occupation = member.occupation
      address = member.address
      pincode = member.pincode
      maritalStatus = member.maritalStatus.ifBlank { "SINGLE" }
      spouseName = member.spouseName
      weddingAnniversary = member.weddingAnniversary
      val syncedChildCount = maxOf(member.childrenCount, member.children.size).coerceIn(0, 10)
      childrenCount = syncedChildCount
      children = List(syncedChildCount) { idx ->
        member.children.getOrNull(idx) ?: ChildEntry(id = "child_${idx + 1}")
      }
      fatherName = member.fatherName
      motherName = member.motherName
      parentsPhone = member.parentsPhone
      baptismStatus = member.baptismStatus.ifBlank { "NOT_BAPTIZED" }
      baptismDate = member.baptismDate
      baptismPlace = member.baptismPlace
      baptizedBy = member.baptizedBy
      holySpiritBaptized = member.holySpiritBaptized
      volunteeredGroups = if (member.volunteeredGroups.isNotEmpty()) {
        member.volunteeredGroups
      } else {
        VOLUNTEER_FELLOWSHIP_GROUPS.filter { grp ->
          member.ministryGroup.contains(grp, ignoreCase = true)
        }
      }
      ministryGroup = member.ministryGroup
      acceptedChurchDoctrine = member.acceptedChurchDoctrine
      acceptedChurchDiscipline = member.acceptedChurchDiscipline
      committedToTitheOffering = member.committedToTitheOffering
      committedToMonthlyDues = member.committedToMonthlyDues
    }
  }

  LaunchedEffect(observedFamily) {
    val fam = observedFamily ?: return@LaunchedEffect
    if (fam.familyName.isNotBlank()) familyName = fam.familyName
    familyMembers = fam.dependentMembers
  }

  fun resizeChildrenList(targetCount: Int) {
    hasUnsavedEdits = true
    val safeCount = targetCount.coerceIn(0, 10)
    childrenCount = safeCount
    children = List(safeCount) { idx ->
      children.getOrNull(idx) ?: ChildEntry(id = "child_${idx + 1}")
    }
  }

  // Android Photo Picker Launcher (Zero permissions required, 100% Play Policy compliant)
  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri: Uri? ->
    uri?.let { pickedUri ->
      isEncodingPhoto = true
      photoStatusMessage = "Uploading photo..."
      saveErrorMessage = null
      coroutineScope.launch {
        val compressed = withContext(Dispatchers.IO) {
          ProfilePhotoHelper.encodeUriToCompressedDataUri(context, pickedUri)
        }
        if (compressed != null) {
          selectedPhotoUri = compressed
          val saveResult = memberRepository.updateMemberPhoto(
            member = member.copy(
              fullName = fullName.ifBlank { member.fullName },
              phoneNumber = phoneNumber.ifBlank { member.phoneNumber },
              email = email.ifBlank { member.email },
              dateOfBirth = dateOfBirth.ifBlank { member.dateOfBirth }
            ),
            photoDataUri = compressed
          )
          isEncodingPhoto = false
          saveResult.fold(
            onSuccess = {
              photoStatusMessage = "Profile photo saved!"
              saveSuccessMessage = "Profile photo saved and synced!"
              onPhotoUpdated()
              Toast.makeText(context, "Profile photo saved!", Toast.LENGTH_SHORT).show()
            },
            onFailure = { err ->
              photoStatusMessage = null
              saveErrorMessage = com.example.core.util.FriendlyErrorMessage.from(err, "Failed to save profile photo. Please try again.")
              Toast.makeText(context, saveErrorMessage, Toast.LENGTH_LONG).show()
            }
          )
        } else {
          isEncodingPhoto = false
          photoStatusMessage = null
          saveErrorMessage = "Unable to read selected image. Please choose a JPG or PNG photo."
          Toast.makeText(context, "Unable to read selected image.", Toast.LENGTH_SHORT).show()
        }
      }
    }
  }

  val scrollState = rememberScrollState()
  val fieldColors = defaultFieldColors()
  val hasFamily = observedFamily != null
  val activeFamilyId = observedFamily?.familyId?.ifBlank { member.familyId } ?: member.familyId
  val startHouseholdFamilyId = activeFamilyId.ifBlank { "fam_${member.uid}" }
  val isHead = observedFamily != null && (observedFamily?.headUid.isNullOrBlank() || observedFamily?.headUid == member.uid)
  val isJoinedMember = observedFamily != null && !observedFamily?.headUid.isNullOrBlank() && observedFamily?.headUid != member.uid
  val isSoloHead = isHead && (observedFamily?.totalHouseholdCount() ?: 1) <= 1

  if (showJoinFamilyDialog) {
    JoinExistingFamilyDialog(
      currentUid = member.uid,
      churchId = member.churchId.ifBlank { "church_main" },
      memberRepository = memberRepository,
      onDismiss = { showJoinFamilyDialog = false },
      onJoinFamily = { targetFamId, targetFamName, role ->
        coroutineScope.launch {
          val res = memberRepository.familyRepository.joinExistingFamily(
            targetFamilyId = targetFamId,
            joiningMember = member.copy(fullName = fullName, profilePhotoUrl = selectedPhotoUri),
            relationshipRole = role
          )
          showJoinFamilyDialog = false
          res.onSuccess {
            onPhotoUpdated()
            Toast.makeText(context, "Joined $targetFamName as $role!", Toast.LENGTH_SHORT).show()
          }.onFailure { err ->
            Toast.makeText(
              context,
              com.example.core.util.FriendlyErrorMessage.from(err, "Unable to join family. Please try again."),
              Toast.LENGTH_LONG
            ).show()
          }
        }
      }
    )
  }

  if (showLeaveFamilyConfirm && hasFamily) {
    AlertDialog(
      onDismissRequest = { showLeaveFamilyConfirm = false },
      containerColor = SurfaceWhite,
      title = {
        Text(
          text = "Leave ${observedFamily?.resolvedFamilyName() ?: "Family"}?",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
        )
      },
      text = {
        Text(
          text = "You will be disconnected from this household and switched to Individual status.",
          style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
        )
      },
      confirmButton = {
        Button(
          onClick = {
            coroutineScope.launch {
              val res = memberRepository.familyRepository.leaveFamily(activeFamilyId, member)
              showLeaveFamilyConfirm = false
              res.onSuccess {
                familyName = ""
                familyMembers = emptyList()
                onPhotoUpdated()
                Toast.makeText(context, "Left family household.", Toast.LENGTH_SHORT).show()
              }.onFailure { err ->
                Toast.makeText(
                  context,
                  com.example.core.util.FriendlyErrorMessage.from(err, "Unable to leave family. Please try again."),
                  Toast.LENGTH_LONG
                ).show()
              }
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.ErrorRed, contentColor = TextWhite),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("Leave Family", color = TextWhite, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = { showLeaveFamilyConfirm = false },
          border = BorderStroke(1.dp, SoftBlueBorder),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextDeepNavy),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("Cancel", color = TextDeepNavy, fontWeight = FontWeight.SemiBold)
        }
      }
    )
  }

  if (showConnectDialog) {
    ConnectFamilyMemberDialog(
      churchId = member.churchId.ifBlank { "church_main" },
      memberRepository = memberRepository,
      existingLinkedUids = ((observedFamily?.linkedMemberUids ?: emptyList()) + member.uid).distinct(),
      allowHeadAssignment = !isJoinedMember,
      onDismiss = { showConnectDialog = false },
      onConnectBeliever = { target, role, makeHead ->
        coroutineScope.launch {
          val res = memberRepository.familyRepository.connectBelieverToFamily(
            familyId = startHouseholdFamilyId,
            targetMember = target,
            relationshipRole = role,
            makeHead = makeHead,
            defaultHeadMember = member.copy(
              fullName = fullName,
              profilePhotoUrl = selectedPhotoUri,
              familyId = startHouseholdFamilyId,
              familyName = familyName.ifBlank { "${fullName.ifBlank { "Member" }} Family" },
              familyRole = "FAMILY_HEAD"
            )
          )
          showConnectDialog = false
          res.onSuccess { updatedFam ->
            familyMembers = updatedFam.dependentMembers
            onPhotoUpdated()
            Toast.makeText(context, "${target.fullName} connected as $role", Toast.LENGTH_SHORT).show()
          }.onFailure { err ->
            Toast.makeText(
              context,
              com.example.core.util.FriendlyErrorMessage.from(err, "Unable to connect member. Please try again."),
              Toast.LENGTH_LONG
            ).show()
          }
        }
      },
      onAddManualDependent = { entry ->
        val updatedMembers = familyMembers + entry
        familyMembers = updatedMembers
        showConnectDialog = false
        coroutineScope.launch {
          val saveRes = memberRepository.saveMemberProfile(
            member.copy(
              fullName = fullName,
              profilePhotoUrl = selectedPhotoUri,
              familyId = startHouseholdFamilyId,
              familyName = familyName.trim().ifBlank { "${fullName.trim().ifBlank { "Member" }} Family" },
              familyRole = "FAMILY_HEAD",
              familyMembers = updatedMembers
            )
          )
          saveRes.onSuccess {
            onPhotoUpdated()
            Toast.makeText(context, "${entry.name} added to household", Toast.LENGTH_SHORT).show()
          }
        }
      }
    )
  }

  if (editingLinkedRoleEntry != null) {
    EditFamilyMemberRoleDialog(
      entry = editingLinkedRoleEntry!!,
      allowPromoteToHead = isHead,
      onDismiss = { editingLinkedRoleEntry = null },
      onSaveRole = { newRole, promote ->
        val entry = editingLinkedRoleEntry!!
        coroutineScope.launch {
          val res = memberRepository.familyRepository.updateMemberRoleInFamily(
            familyId = startHouseholdFamilyId,
            entryIdOrUid = entry.id,
            newRole = newRole,
            promoteToHead = promote
          )
          editingLinkedRoleEntry = null
          res.onSuccess { updatedFam ->
            familyMembers = updatedFam.dependentMembers
            Toast.makeText(context, "Updated ${entry.name}'s role to $newRole", Toast.LENGTH_SHORT).show()
          }.onFailure { err ->
            Toast.makeText(
              context,
              com.example.core.util.FriendlyErrorMessage.from(err, "Failed to update role. Please try again."),
              Toast.LENGTH_LONG
            ).show()
          }
        }
      }
    )
  }

  if (showDigitalCard) {
    DigitalMembershipCardDialog(
      member = member.copy(
        fullName = fullName,
        profilePhotoUrl = selectedPhotoUri,
        baptismStatus = baptismStatus
      ),
      onDismiss = { showDigitalCard = false },
      churchName = churchName,
      churchLogoUrl = churchLogoUrl
    )
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "Edit Full Member Profile",
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
        },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = ClassicChurchBlue
            )
          }
        },
        actions = {
          IconButton(
            onClick = { showDigitalCard = true },
            modifier = Modifier.testTag("open_digital_card_button")
          ) {
            Icon(
              imageVector = Icons.Default.QrCode2,
              contentDescription = "Digital ID Card",
              tint = ClassicChurchBlue
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
      )
    },
    containerColor = CleanBackground,
    modifier = modifier.testTag("believer_profile_detail_screen")
  ) { paddingValues ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(paddingValues)
        .verticalScroll(scrollState)
        .padding(16.dp)
        .imePadding(),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // Photo and Membership ID Header Card
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, SoftBlueBorder)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Box(
            contentAlignment = Alignment.BottomEnd,
            modifier = Modifier
              .clickable(enabled = !isEncodingPhoto) {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              }
              .testTag("profile_photo_picker")
          ) {
            MemberAvatar(
              photoUrl = selectedPhotoUri,
              displayName = fullName,
              size = 90.dp
            )
            if (isEncodingPhoto) {
              CircularProgressIndicator(
                color = ClassicChurchBlue,
                strokeWidth = 3.dp,
                modifier = Modifier.size(90.dp)
              )
            }

            Box(
              modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(ClassicChurchBlue),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = "Upload Photo",
                tint = TextWhite,
                modifier = Modifier.size(16.dp)
              )
            }
          }

          Spacer(modifier = Modifier.height(8.dp))

          Text(
            text = photoStatusMessage ?: "Tap photo to upload • Saves automatically",
            style = MaterialTheme.typography.labelSmall.copy(
              color = if (photoStatusMessage == "Profile photo saved!") SuccessGreen else TextSlate,
              fontWeight = if (photoStatusMessage != null) FontWeight.Bold else FontWeight.Medium
            )
          )

          Spacer(modifier = Modifier.height(6.dp))

          Text(
            text = fullName.ifBlank { "Church Member" },
            style = MaterialTheme.typography.titleLarge.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )

          Spacer(modifier = Modifier.height(4.dp))

          Surface(
            shape = RoundedCornerShape(8.dp),
            color = SoftBlueContainer
          ) {
            Text(
              text = member.membershipId.ifBlank { "Pending ID" },
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = ClassicChurchBlue
              ),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
          }

          Spacer(modifier = Modifier.height(14.dp))

          Button(
            onClick = { showDigitalCard = true },
            colors = ButtonDefaults.buttonColors(containerColor = SoftBlueContainer),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.heightIn(min = 48.dp)
          ) {
            Icon(
              imageVector = Icons.Default.QrCode2,
              contentDescription = null,
              tint = ClassicChurchBlue,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "View Digital Membership Card",
              color = ClassicChurchBlue,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }

      // 1. Personal & Residential Information
      SectionCard(title = "1. Personal & Residential Information", icon = Icons.Default.Person) {
        OutlinedTextField(
          value = fullName,
          onValueChange = { fullName = it; hasUnsavedEdits = true },
          label = { Text("Full Name *", color = TextSlate) },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_full_name_input"),
          singleLine = true,
          colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          OutlinedTextField(
            value = phoneNumber,
            onValueChange = { phoneNumber = it; hasUnsavedEdits = true },
            label = { Text("Mobile Number *", color = TextSlate) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier
              .weight(1f)
              .testTag("edit_phone_input"),
            singleLine = true,
            colors = fieldColors
          )
          OutlinedTextField(
            value = dateOfBirth,
            onValueChange = { dateOfBirth = it; hasUnsavedEdits = true },
            label = { Text("DOB (DD/MM/YYYY)", color = TextSlate) },
            placeholder = { Text("DD/MM/YYYY", color = TextMuted) },
            modifier = Modifier
              .weight(1f)
              .testTag("edit_dob_input"),
            singleLine = true,
            colors = fieldColors
          )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "Gender",
          style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          listOf("Male", "Female").forEach { option ->
            val selected = gender.equals(option, ignoreCase = true)
            FilterChip(
              selected = selected,
              onClick = { gender = option; hasUnsavedEdits = true },
              label = {
                Text(
                  text = option,
                  color = if (selected) TextWhite else TextDeepNavy,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = ClassicChurchBlue,
                selectedLabelColor = TextWhite,
                containerColor = SurfaceWhite,
                labelColor = TextDeepNavy
              ),
              border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = SoftBlueBorder,
                selectedBorderColor = ClassicChurchBlue
              ),
              modifier = Modifier.testTag("edit_gender_${option.lowercase()}")
            )
          }
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = occupation,
          onValueChange = { occupation = it; hasUnsavedEdits = true },
          label = { Text("Occupation / Profession", color = TextSlate) },
          placeholder = { Text("Enter your occupation or field of work", color = TextMuted) },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_occupation_input"),
          singleLine = true,
          colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = email,
          onValueChange = { email = it; hasUnsavedEdits = true },
          label = { Text("Email Address", color = TextSlate) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_email_input"),
          singleLine = true,
          colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = address,
          onValueChange = { address = it; hasUnsavedEdits = true },
          label = { Text("Full Residential Address", color = TextSlate) },
          placeholder = { Text("Door no., street, locality, city, state", color = TextMuted) },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_address_input"),
          maxLines = 3,
          colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = pincode,
          onValueChange = { input ->
            pincode = input.filter { it.isDigit() }.take(6)
            hasUnsavedEdits = true
          },
          label = { Text("Pincode (6 Digits)", color = TextSlate) },
          placeholder = { Text("6-digit postal pincode", color = TextMuted) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_pincode_input"),
          singleLine = true,
          colors = fieldColors
        )
      }

      // 2. Marital Status & Children (Reused from Registration)
      MaritalAndChildrenSection(
        maritalStatus = maritalStatus,
        onMaritalStatusChange = { newStatus ->
          maritalStatus = newStatus
          hasUnsavedEdits = true
          if (newStatus == "SINGLE") {
            spouseName = ""
            weddingAnniversary = ""
            resizeChildrenList(0)
          }
        },
        spouseName = spouseName,
        onSpouseNameChange = { spouseName = it; hasUnsavedEdits = true },
        weddingAnniversary = weddingAnniversary,
        onWeddingAnniversaryChange = { weddingAnniversary = it; hasUnsavedEdits = true },
        childrenCount = childrenCount,
        onChildrenCountChange = { resizeChildrenList(it) },
        children = children,
        onUpdateChild = { index, updatedChild ->
          hasUnsavedEdits = true
          children = children.toMutableList().also { list ->
            if (index in list.indices) list[index] = updatedChild
          }
        },
        fieldColors = fieldColors
      )

      // 3. Parents' Details (Reused from Registration)
      ParentsDetailsSection(
        fatherName = fatherName,
        onFatherNameChange = { fatherName = it; hasUnsavedEdits = true },
        motherName = motherName,
        onMotherNameChange = { motherName = it; hasUnsavedEdits = true },
        parentsPhone = parentsPhone,
        onParentsPhoneChange = { parentsPhone = it; hasUnsavedEdits = true },
        fieldColors = fieldColors
      )

      // 4. Baptism Details (Reused from Registration)
      BaptismDetailsSection(
        baptismStatus = baptismStatus,
        onBaptismStatusChange = { baptismStatus = it; hasUnsavedEdits = true },
        baptismDate = baptismDate,
        onBaptismDateChange = { baptismDate = it; hasUnsavedEdits = true },
        baptismPlace = baptismPlace,
        onBaptismPlaceChange = { baptismPlace = it; hasUnsavedEdits = true },
        baptizedBy = baptizedBy,
        onBaptizedByChange = { baptizedBy = it; hasUnsavedEdits = true },
        holySpiritBaptized = holySpiritBaptized,
        onHolySpiritBaptizedChange = { holySpiritBaptized = it; hasUnsavedEdits = true },
        fieldColors = fieldColors
      )

      // 5. Fellowship & Volunteer Groups (Reused from Registration)
      FellowshipVolunteerSection(
        selectedGroups = volunteeredGroups,
        onToggleGroup = { groupName ->
          hasUnsavedEdits = true
          volunteeredGroups = if (groupName in volunteeredGroups) {
            volunteeredGroups - groupName
          } else {
            volunteeredGroups + groupName
          }
        },
        customMinistryNote = ministryGroup,
        onCustomMinistryNoteChange = { ministryGroup = it; hasUnsavedEdits = true },
        fieldColors = fieldColors
      )

      // 6. Church Doctrine & Stewardship Commitments (Reused from Registration)
      CommitmentsChecklistSection(
        acceptedChurchDoctrine = acceptedChurchDoctrine,
        onAcceptedChurchDoctrineChange = { acceptedChurchDoctrine = it; hasUnsavedEdits = true },
        acceptedChurchDiscipline = acceptedChurchDiscipline,
        onAcceptedChurchDisciplineChange = { acceptedChurchDiscipline = it; hasUnsavedEdits = true },
        committedToTitheOffering = committedToTitheOffering,
        onCommittedToTitheOfferingChange = { committedToTitheOffering = it; hasUnsavedEdits = true },
        committedToMonthlyDues = committedToMonthlyDues,
        onCommittedToMonthlyDuesChange = { committedToMonthlyDues = it; hasUnsavedEdits = true }
      )

      // 7. Church Family & Household Linking
      SectionCard(title = "7. Church Family & Household", icon = Icons.Default.FamilyRestroom) {
        when {
          isJoinedMember -> {
            val myRoleLabel = observedFamily?.dependentMembers
              ?.firstOrNull { it.linkedUid == member.uid }
              ?.relationship
              ?.ifBlank { "Family Member" }
              ?: "Family Member"
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = SoftBlueContainer,
              border = BorderStroke(1.dp, SoftBlueBorder),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Text(
                  text = observedFamily?.resolvedFamilyName() ?: "Church Family",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
                )
                Text(
                  text = "Household Head: ${observedFamily?.headName?.ifBlank { "Assigned Head" } ?: "Assigned Head"}",
                  style = MaterialTheme.typography.bodySmall.copy(color = ClassicChurchBlue, fontWeight = FontWeight.SemiBold)
                )
                Text(
                  text = "Your Role: $myRoleLabel • Family ID: $activeFamilyId",
                  style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
                )
                Text(
                  text = "Only the Household Head or Pastor can rename this family or modify its members.",
                  style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                  onClick = { showLeaveFamilyConfirm = true },
                  border = BorderStroke(1.dp, com.example.ui.theme.ErrorRed),
                  colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SurfaceWhite,
                    contentColor = com.example.ui.theme.ErrorRed
                  ),
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = null,
                    tint = com.example.ui.theme.ErrorRed,
                    modifier = Modifier.size(16.dp)
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Leave This Family", color = com.example.ui.theme.ErrorRed, fontWeight = FontWeight.Bold)
                }
              }
            }
          }

          !hasFamily -> {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = CleanBackground,
              border = BorderStroke(1.dp, SoftBlueBorder),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Text(
                  text = "Individual Member (No Shared Household)",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
                )
                Text(
                  text = "You are not listed as a Household Head. Join your family using your Family Head's Membership ID or phone, or start a new household.",
                  style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Button(
                    onClick = { showJoinFamilyDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = ClassicChurchBlue, contentColor = TextWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = 48.dp)
                  ) {
                    Icon(imageVector = Icons.Default.GroupAdd, contentDescription = null, tint = TextWhite, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Join Family", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                  OutlinedButton(
                    onClick = { showConnectDialog = true },
                    border = BorderStroke(1.dp, ClassicChurchBlue),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = ClassicChurchBlue),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = 48.dp)
                  ) {
                    Icon(imageVector = Icons.Default.Link, contentDescription = null, tint = ClassicChurchBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Start Household", color = ClassicChurchBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                }
              }
            }
          }

          else -> {
            FamilyMembersSection(
              familyName = familyName,
              onFamilyNameChange = { familyName = it; hasUnsavedEdits = true },
              familyMembers = familyMembers,
              onAddMember = { entry -> familyMembers = familyMembers + entry; hasUnsavedEdits = true },
              onUpdateMember = { entry ->
                familyMembers = familyMembers.map { if (it.id == entry.id) entry else it }
                hasUnsavedEdits = true
              },
              onRemoveMember = { id ->
                val target = familyMembers.firstOrNull { it.id == id }
                familyMembers = familyMembers.filterNot { it.id == id }
                hasUnsavedEdits = true
                if (target != null && target.linkedUid.isNotBlank()) {
                  coroutineScope.launch {
                    memberRepository.familyRepository.removeDependentMember(activeFamilyId, id)
                  }
                }
              },
              onOpenConnectAccount = { showConnectDialog = true },
              onUpdateLinkedRole = { entry -> editingLinkedRoleEntry = entry }
            )
            if (isSoloHead) {
              Spacer(modifier = Modifier.height(10.dp))
              OutlinedButton(
                onClick = { showJoinFamilyDialog = true },
                border = BorderStroke(1.dp, ClassicChurchBlue),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = ClassicChurchBlue),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
              ) {
                Icon(imageVector = Icons.Default.GroupAdd, contentDescription = null, tint = ClassicChurchBlue, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Join Another Existing Family Instead", color = ClassicChurchBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              }
            }
          }
        }
      }

      if (saveErrorMessage != null) {
        Surface(
          color = com.example.ui.theme.ErrorRedContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = saveErrorMessage ?: "",
            color = com.example.ui.theme.ErrorRed,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(14.dp)
          )
        }
      }

      if (saveSuccessMessage != null) {
        Surface(
          color = com.example.ui.theme.SuccessGreenContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = SuccessGreen)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = saveSuccessMessage ?: "",
              color = SuccessGreen,
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            )
          }
        }
      }

      // Save Button
      Button(
        onClick = {
          saveSuccessMessage = null
          saveErrorMessage = null
          if (fullName.trim().isBlank()) {
            saveErrorMessage = "Please enter your full name."
            return@Button
          }
          if (pincode.isNotBlank() && pincode.length != 6) {
            saveErrorMessage = "Please enter a valid 6-digit pincode."
            return@Button
          }
          if (maritalStatus == "MARRIED" && spouseName.trim().isBlank()) {
            saveErrorMessage = "Please enter your spouse's full name."
            return@Button
          }
          val normalizedChildrenCount = if (maritalStatus == "SINGLE") 0 else childrenCount.coerceIn(0, 10)
          val normalizedChildren = if (maritalStatus == "SINGLE") {
            emptyList()
          } else {
            children.take(normalizedChildrenCount)
          }
          if (normalizedChildren.any { it.name.trim().isBlank() }) {
            saveErrorMessage = "Please enter the full name for each child listed."
            return@Button
          }

          isSaving = true
          coroutineScope.launch {
            val savedFamilyId = when {
              isJoinedMember -> observedFamily!!.familyId
              !hasFamily && familyMembers.isEmpty() -> ""
              else -> startHouseholdFamilyId
            }
            val savedFamilyName = when {
              isJoinedMember -> observedFamily!!.resolvedFamilyName()
              !hasFamily && familyMembers.isEmpty() -> ""
              else -> familyName.trim().ifBlank { "${fullName.trim().ifBlank { "Member" }} Family" }
            }
            val savedFamilyRole = when {
              isJoinedMember -> "FAMILY_MEMBER"
              !hasFamily && familyMembers.isEmpty() -> "INDIVIDUAL"
              else -> "FAMILY_HEAD"
            }
            val savedMembers = when {
              isJoinedMember -> member.familyMembers
              !hasFamily && familyMembers.isEmpty() -> emptyList()
              else -> familyMembers
            }
            val updated = member.copy(
              fullName = fullName.trim(),
              phoneNumber = phoneNumber.trim(),
              email = email.trim(),
              dateOfBirth = dateOfBirth.trim(),
              gender = gender.trim(),
              occupation = occupation.trim(),
              address = address.trim(),
              pincode = pincode.trim(),
              profilePhotoUrl = selectedPhotoUri,
              maritalStatus = maritalStatus,
              spouseName = if (maritalStatus == "MARRIED") spouseName.trim() else "",
              weddingAnniversary = if (maritalStatus == "MARRIED") weddingAnniversary.trim() else "",
              childrenCount = normalizedChildrenCount,
              children = normalizedChildren,
              fatherName = fatherName.trim(),
              motherName = motherName.trim(),
              parentsPhone = parentsPhone.trim(),
              familyId = savedFamilyId,
              familyName = savedFamilyName,
              familyRole = savedFamilyRole,
              familyMembers = savedMembers,
              baptismStatus = baptismStatus,
              baptismDate = if (baptismStatus == "BAPTIZED") baptismDate.trim() else "",
              baptismPlace = if (baptismStatus == "BAPTIZED") baptismPlace.trim() else "",
              baptizedBy = if (baptismStatus == "BAPTIZED") baptizedBy.trim() else "",
              holySpiritBaptized = holySpiritBaptized,
              volunteeredGroups = volunteeredGroups,
              ministryGroup = ministryGroup.trim().ifBlank { volunteeredGroups.joinToString(", ") },
              acceptedChurchDoctrine = acceptedChurchDoctrine,
              acceptedChurchDiscipline = acceptedChurchDiscipline,
              committedToTitheOffering = committedToTitheOffering,
              committedToMonthlyDues = committedToMonthlyDues
            )
            val result = memberRepository.saveMemberProfile(updated)
            isSaving = false
            result.fold(
              onSuccess = {
                hasUnsavedEdits = false
                onPhotoUpdated()
                saveSuccessMessage = "Full profile updated successfully!"
                Toast.makeText(context, "Profile updated successfully!", Toast.LENGTH_SHORT).show()
              },
              onFailure = { err ->
                saveErrorMessage = com.example.core.util.FriendlyErrorMessage.from(err, "Failed to save profile. Please try again.")
              }
            )
          }
        },
        enabled = !isSaving && !isEncodingPhoto,
        modifier = Modifier
          .fillMaxWidth()
          .height(54.dp)
          .testTag("save_profile_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = ClassicChurchBlue,
          contentColor = TextWhite
        )
      ) {
        if (isSaving) {
          CircularProgressIndicator(
            color = TextWhite,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(20.dp)
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = "Saving Profile...",
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextWhite
            )
          )
        } else {
          Text(
            text = "Save All Profile Changes",
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextWhite
            )
          )
        }
      }
      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@Composable
private fun SectionCard(
  title: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  content: @Composable () -> Unit
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(modifier = Modifier.padding(20.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(SoftBlueContainer),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier.size(18.dp)
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
      }
      Spacer(modifier = Modifier.height(16.dp))
      content()
    }
  }
}

@Composable
private fun defaultFieldColors() = OutlinedTextFieldDefaults.colors(
  focusedTextColor = TextDeepNavy,
  unfocusedTextColor = TextDeepNavy,
  focusedBorderColor = ClassicChurchBlue,
  unfocusedBorderColor = SoftBlueBorder,
  focusedLabelColor = ClassicChurchBlue,
  unfocusedLabelColor = TextSlate,
  focusedContainerColor = SurfaceWhite,
  unfocusedContainerColor = SurfaceWhite,
  cursorColor = ClassicChurchBlue
)
