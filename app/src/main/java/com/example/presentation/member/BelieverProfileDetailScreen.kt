package com.example.presentation.member

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.WaterDrop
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BelieverMember
import com.example.core.model.FamilyMemberEntry
import com.example.core.util.ProfilePhotoHelper
import com.example.data.member.MemberRepository
import com.example.presentation.common.MemberAvatar
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.CleanBackground
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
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
  var isEncodingPhoto by remember { mutableStateOf(false) }
  var photoStatusMessage by remember { mutableStateOf<String?>(null) }
  var showConnectDialog by remember { mutableStateOf(false) }
  var showJoinFamilyDialog by remember { mutableStateOf(false) }
  var showLeaveFamilyConfirm by remember { mutableStateOf(false) }
  var editingLinkedRoleEntry by remember { mutableStateOf<FamilyMemberEntry?>(null) }

  // Form Fields
  var fullName by remember(member.uid) { mutableStateOf(member.fullName) }
  var phoneNumber by remember(member.uid) { mutableStateOf(member.phoneNumber) }
  var email by remember(member.uid) { mutableStateOf(member.email) }
  var dateOfBirth by remember(member.uid) { mutableStateOf(member.dateOfBirth) }
  var gender by remember(member.uid) { mutableStateOf(member.gender) }
  var address by remember(member.uid) { mutableStateOf(member.address) }
  var selectedPhotoUri by remember(member.uid) { mutableStateOf(member.profilePhotoUrl) }

  LaunchedEffect(member.uid, member.profilePhotoUrl) {
    if (selectedPhotoUri.isBlank() && member.profilePhotoUrl.isNotBlank()) {
      selectedPhotoUri = member.profilePhotoUrl
    }
  }

  // Family Fields
  val observedFamily by memberRepository.familyRepository
    .observeFamilyForMember(member.uid, member.familyId)
    .collectAsState(initial = null)
  var fatherName by remember(member.uid) { mutableStateOf(member.fatherName) }
  var motherName by remember(member.uid) { mutableStateOf(member.motherName) }
  var spouseName by remember(member.uid) { mutableStateOf(member.spouseName) }
  var familyName by remember(member.uid) { mutableStateOf(member.familyName) }
  var familyMembers by remember(member.uid) { mutableStateOf(member.familyMembers) }

  LaunchedEffect(observedFamily) {
    val fam = observedFamily ?: return@LaunchedEffect
    if (fam.familyName.isNotBlank()) familyName = fam.familyName
    familyMembers = fam.dependentMembers
  }

  // Baptism & Spiritual Fields
  var baptismStatus by remember(member.uid) { mutableStateOf(member.baptismStatus) }
  var baptismDate by remember(member.uid) { mutableStateOf(member.baptismDate) }
  var baptismPlace by remember(member.uid) { mutableStateOf(member.baptismPlace) }
  var baptizedBy by remember(member.uid) { mutableStateOf(member.baptizedBy) }
  var ministryGroup by remember(member.uid) { mutableStateOf(member.ministryGroup) }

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
            text = "Member Profile & ID",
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
            shape = RoundedCornerShape(10.dp)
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

      // 1. Personal Details Section
      SectionCard(title = "Personal Information", icon = Icons.Default.Person) {
        OutlinedTextField(
          value = fullName,
          onValueChange = { fullName = it },
          label = { Text("Full Name", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          colors = defaultFieldColors()
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          OutlinedTextField(
            value = phoneNumber,
            onValueChange = { phoneNumber = it },
            label = { Text("Phone", color = TextSlate) },
            modifier = Modifier.weight(1f),
            singleLine = true,
            colors = defaultFieldColors()
          )
          OutlinedTextField(
            value = dateOfBirth,
            onValueChange = { dateOfBirth = it },
            label = { Text("DOB (DD/MM/YYYY)", color = TextSlate) },
            modifier = Modifier.weight(1f),
            singleLine = true,
            colors = defaultFieldColors()
          )
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = email,
          onValueChange = { email = it },
          label = { Text("Email Address", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          colors = defaultFieldColors()
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = address,
          onValueChange = { address = it },
          label = { Text("Residential Address", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          maxLines = 3,
          colors = defaultFieldColors()
        )
      }

      // 2. Family Details Section
      SectionCard(title = "Family & Household", icon = Icons.Default.FamilyRestroom) {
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
              onFamilyNameChange = { familyName = it },
              familyMembers = familyMembers,
              onAddMember = { entry -> familyMembers = familyMembers + entry },
              onUpdateMember = { entry ->
                familyMembers = familyMembers.map { if (it.id == entry.id) entry else it }
              },
              onRemoveMember = { id ->
                val target = familyMembers.firstOrNull { it.id == id }
                familyMembers = familyMembers.filterNot { it.id == id }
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
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedTextField(
          value = fatherName,
          onValueChange = { fatherName = it },
          label = { Text("Father's Name", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          colors = defaultFieldColors()
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = motherName,
          onValueChange = { motherName = it },
          label = { Text("Mother's Name", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          colors = defaultFieldColors()
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = spouseName,
          onValueChange = { spouseName = it },
          label = { Text("Spouse Name (if married)", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          colors = defaultFieldColors()
        )
      }

      // 3. Spiritual & Baptism Section
      SectionCard(title = "Spiritual & Baptism Record", icon = Icons.Default.WaterDrop) {
        Text(
          text = "Baptism Status",
          style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.SemiBold,
            color = TextDeepNavy
          )
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf("BAPTIZED", "NOT_BAPTIZED", "PENDING").forEach { status ->
            val selected = baptismStatus == status
            FilterChip(
              selected = selected,
              onClick = { baptismStatus = status },
              label = {
                Text(
                  text = status.replace("_", " "),
                  fontSize = 12.sp,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  color = if (selected) ClassicChurchBlue else TextDeepNavy
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                containerColor = SurfaceWhite,
                labelColor = TextDeepNavy,
                selectedContainerColor = SoftBlueContainer,
                selectedLabelColor = ClassicChurchBlue
              ),
              border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = SoftBlueBorder,
                selectedBorderColor = ClassicChurchBlue
              )
            )
          }
        }

        if (baptismStatus == "BAPTIZED") {
          Spacer(modifier = Modifier.height(12.dp))
          OutlinedTextField(
            value = baptismDate,
            onValueChange = { baptismDate = it },
            label = { Text("Baptism Date (DD/MM/YYYY)", color = TextSlate) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            colors = defaultFieldColors()
          )
          Spacer(modifier = Modifier.height(12.dp))
          OutlinedTextField(
            value = baptismPlace,
            onValueChange = { baptismPlace = it },
            label = { Text("Baptism Location / Church", color = TextSlate) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            colors = defaultFieldColors()
          )
          Spacer(modifier = Modifier.height(12.dp))
          OutlinedTextField(
            value = baptizedBy,
            onValueChange = { baptizedBy = it },
            label = { Text("Baptized By (Pastor)", color = TextSlate) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            colors = defaultFieldColors()
          )
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = ministryGroup,
          onValueChange = { ministryGroup = it },
          label = { Text("Ministry / Fellowship Group", color = TextSlate) },
          modifier = Modifier.fillMaxWidth(),
          placeholder = { Text("Enter ministry or fellowship group", color = com.example.ui.theme.TextMuted) },
          singleLine = true,
          colors = defaultFieldColors()
        )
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
              fullName = fullName,
              phoneNumber = phoneNumber,
              email = email,
              dateOfBirth = dateOfBirth,
              gender = gender,
              address = address,
              profilePhotoUrl = selectedPhotoUri,
              fatherName = fatherName,
              motherName = motherName,
              spouseName = spouseName,
              familyId = savedFamilyId,
              familyName = savedFamilyName,
              familyRole = savedFamilyRole,
              familyMembers = savedMembers,
              baptismStatus = baptismStatus,
              baptismDate = baptismDate,
              baptismPlace = baptismPlace,
              baptizedBy = baptizedBy,
              ministryGroup = ministryGroup
            )
            val result = memberRepository.saveMemberProfile(updated)
            result.fold(
              onSuccess = {
                onPhotoUpdated()
                saveSuccessMessage = "Profile updated successfully!"
              },
              onFailure = { err ->
                saveErrorMessage = com.example.core.util.FriendlyErrorMessage.from(err, "Failed to save profile. Please try again.")
              }
            )
          }
        },
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("save_profile_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = ClassicChurchBlue,
          contentColor = TextWhite
        )
      ) {
        Text(
          text = "Save Profile Changes",
          style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextWhite
          )
        )
      }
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
