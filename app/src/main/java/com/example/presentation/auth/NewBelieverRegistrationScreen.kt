package com.example.presentation.auth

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.BelieverMember
import com.example.core.model.ChildEntry
import com.example.core.model.FamilyMemberEntry
import com.example.core.util.ProfilePhotoHelper
import com.example.presentation.common.MemberAvatar
import com.example.presentation.member.HOUSEHOLD_RELATIONSHIP_ROLES
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.CleanBackground
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorRedContainer
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NewBelieverRegistrationScreen(
  viewModel: AuthViewModel,
  onRegistrationSubmitted: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val authState by viewModel.uiState.collectAsState()
  val verifiedPhone by viewModel.phoneNumber.collectAsState()
  val isSubmitting by viewModel.isSubmittingRegistration.collectAsState()
  val submissionError by viewModel.registrationError.collectAsState()

  val currentProfile = (authState as? AuthUiState.Authenticated)?.profile

  // 1. Personal & Residential Info
  var fullName by remember { mutableStateOf(currentProfile?.displayName ?: "") }
  var phoneInput by remember {
    mutableStateOf(
      currentProfile?.phoneNumber?.ifBlank { verifiedPhone } ?: verifiedPhone
    )
  }
  var email by remember { mutableStateOf(currentProfile?.email ?: "") }
  var dateOfBirth by remember { mutableStateOf("") }
  var gender by remember { mutableStateOf("") }
  var occupation by remember { mutableStateOf("") }
  var address by remember { mutableStateOf("") }
  var pincode by remember { mutableStateOf("") }

  // 2. Marital Status & Children
  var maritalStatus by remember { mutableStateOf("SINGLE") } // SINGLE, MARRIED, WIDOWED
  var spouseName by remember { mutableStateOf("") }
  var weddingAnniversary by remember { mutableStateOf("") }
  var childrenCount by remember { mutableIntStateOf(0) }
  var children by remember { mutableStateOf<List<ChildEntry>>(emptyList()) }

  // 3. Parents' Details
  var fatherName by remember { mutableStateOf("") }
  var motherName by remember { mutableStateOf("") }
  var parentsPhone by remember { mutableStateOf("") }

  // 4. Baptism Details
  var baptismStatus by remember { mutableStateOf("NOT_BAPTIZED") }
  var baptismDate by remember { mutableStateOf("") }
  var baptismPlace by remember { mutableStateOf("") }
  var baptizedBy by remember { mutableStateOf("") }
  var holySpiritBaptized by remember { mutableStateOf(false) }

  // 5. Fellowship & Volunteer Groups
  var volunteeredGroups by remember { mutableStateOf<List<String>>(emptyList()) }
  var ministryGroup by remember { mutableStateOf("") }

  // 6. Church Doctrine & Tithe Commitments
  var acceptedChurchDoctrine by remember { mutableStateOf(false) }
  var acceptedChurchDiscipline by remember { mutableStateOf(false) }
  var committedToTitheOffering by remember { mutableStateOf(false) }
  var committedToMonthlyDues by remember { mutableStateOf(true) }

  // 7. Household / Family Setup
  var familyName by remember { mutableStateOf("") }
  var familyMembers by remember { mutableStateOf<List<FamilyMemberEntry>>(emptyList()) }
  var familySetupMode by remember { mutableStateOf("INDIVIDUAL") } // INDIVIDUAL, JOIN_EXISTING, CREATE_HEAD
  var joinHeadSearchQuery by remember { mutableStateOf("") }
  var isSearchingJoinHead by remember { mutableStateOf(false) }
  var joinHeadError by remember { mutableStateOf<String?>(null) }
  var matchedJoinHead by remember { mutableStateOf<BelieverMember?>(null) }
  var joinRelationshipRole by remember { mutableStateOf("Spouse") }

  val coroutineScope = rememberCoroutineScope()
  var selectedPhotoUri by remember { mutableStateOf(currentProfile?.photoUrl.orEmpty()) }
  var isEncodingPhoto by remember { mutableStateOf(false) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri: Uri? ->
    uri?.let { pickedUri ->
      isEncodingPhoto = true
      coroutineScope.launch {
        val compressed = withContext(Dispatchers.IO) {
          ProfilePhotoHelper.encodeUriToCompressedDataUri(context, pickedUri)
        }
        isEncodingPhoto = false
        if (compressed != null) {
          selectedPhotoUri = compressed
        } else {
          Toast.makeText(context, "Unable to read selected image. Please try another photo.", Toast.LENGTH_SHORT).show()
        }
      }
    }
  }

  var validationError by remember { mutableStateOf<String?>(null) }

  fun resizeChildrenList(targetCount: Int) {
    val safeCount = targetCount.coerceIn(0, 10)
    childrenCount = safeCount
    children = List(safeCount) { idx ->
      children.getOrNull(idx) ?: ChildEntry(id = "child_${idx + 1}")
    }
  }

  LaunchedEffect(currentProfile?.uid) {
    if (fullName.isBlank() && !currentProfile?.displayName.isNullOrBlank()) {
      fullName = currentProfile!!.displayName
    }
    if (phoneInput.isBlank()) {
      phoneInput = currentProfile?.phoneNumber?.ifBlank { verifiedPhone } ?: verifiedPhone
    }
    if (email.isBlank() && !currentProfile?.email.isNullOrBlank()) {
      email = currentProfile!!.email
    }
    if (selectedPhotoUri.isBlank() && !currentProfile?.photoUrl.isNullOrBlank()) {
      selectedPhotoUri = currentProfile!!.photoUrl
    }
  }

  val scrollState = rememberScrollState()
  val fieldColors = OutlinedTextFieldDefaults.colors(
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

  Surface(
    modifier = modifier
      .fillMaxSize()
      .testTag("registration_screen"),
    color = CleanBackground
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()
        .verticalScroll(scrollState)
        .padding(20.dp)
        .imePadding(),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = stringResource(id = R.string.registration_title),
          style = MaterialTheme.typography.headlineSmall.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy,
            fontSize = 24.sp
          )
        )
        Text(
          text = stringResource(id = R.string.registration_subtitle),
          style = MaterialTheme.typography.bodyMedium.copy(
            color = TextSlate,
            lineHeight = 20.sp
          )
        )
      }

      val activeError = validationError ?: submissionError
      if (!activeError.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = ErrorRedContainer,
          border = BorderStroke(1.dp, ErrorRed),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = activeError,
            color = ErrorRed,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(12.dp)
          )
        }
      }

      // 1. Personal Information, Profile Pic, Occupation & Full Residential Address with Pincode
      RegistrationSectionCard(
        stepNumber = 1,
        title = "Personal & Residential Information",
        subtitle = "Profile photo, occupation, mobile number & home address"
      ) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = if (selectedPhotoUri.isNotBlank()) SuccessGreenContainer else SoftBlueContainer,
          border = BorderStroke(1.dp, if (selectedPhotoUri.isNotBlank()) SuccessGreen else SoftBlueBorder),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !isEncodingPhoto) {
              photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            }
            .testTag("reg_photo_picker")
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(contentAlignment = Alignment.BottomEnd) {
              MemberAvatar(
                photoUrl = selectedPhotoUri,
                displayName = fullName.ifBlank { "Member" },
                size = 64.dp
              )
              if (isEncodingPhoto) {
                CircularProgressIndicator(
                  color = ClassicChurchBlue,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(64.dp)
                )
              }
              Box(
                modifier = Modifier
                  .size(24.dp)
                  .clip(CircleShape)
                  .background(ClassicChurchBlue),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.CameraAlt,
                  contentDescription = "Upload Profile Photo",
                  tint = TextWhite,
                  modifier = Modifier.size(13.dp)
                )
              }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (selectedPhotoUri.isNotBlank()) "Profile Photo Selected" else "Upload Profile Photo",
                style = MaterialTheme.typography.bodyMedium.copy(
                  fontWeight = FontWeight.Bold,
                  color = TextDeepNavy
                )
              )
              Text(
                text = if (isEncodingPhoto) "Processing photo..." else "Tap to choose your photo for Church Directory & Digital ID",
                style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
              )
            }
          }
        }

        OutlinedTextField(
          value = fullName,
          onValueChange = { fullName = it; validationError = null },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_name_input"),
          label = { Text(stringResource(id = R.string.full_name) + " *", color = TextSlate) },
          singleLine = true,
          colors = fieldColors
        )

        OutlinedTextField(
          value = phoneInput,
          onValueChange = { phoneInput = it; validationError = null },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_phone_input"),
          label = { Text("Mobile Number *", color = TextSlate) },
          placeholder = { Text("+91 9876543210", color = TextMuted) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          singleLine = true,
          colors = fieldColors
        )

        OutlinedTextField(
          value = email,
          onValueChange = { email = it },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_email_input"),
          label = { Text(stringResource(id = R.string.email_optional), color = TextSlate) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          colors = fieldColors
        )

        OutlinedTextField(
          value = dateOfBirth,
          onValueChange = { dateOfBirth = it; validationError = null },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_dob_input"),
          label = { Text("Date of Birth (DD/MM/YYYY) *", color = TextSlate) },
          placeholder = { Text("DD/MM/YYYY", color = TextMuted) },
          singleLine = true,
          colors = fieldColors
        )

        Text(
          text = "Gender *",
          style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          listOf("Male", "Female").forEach { option ->
            val selected = gender == option
            FilterChip(
              selected = selected,
              onClick = {
                gender = option
                validationError = null
              },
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
              modifier = Modifier.testTag("reg_gender_${option.lowercase()}")
            )
          }
        }

        OutlinedTextField(
          value = occupation,
          onValueChange = { occupation = it; validationError = null },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_occupation_input"),
          label = { Text("Occupation / Profession *", color = TextSlate) },
          placeholder = { Text("Enter your occupation or profession", color = TextMuted) },
          singleLine = true,
          colors = fieldColors
        )

        OutlinedTextField(
          value = address,
          onValueChange = { address = it; validationError = null },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_address_input"),
          label = { Text("Full Residential Address *", color = TextSlate) },
          placeholder = { Text("Door no, street, area, city & state", color = TextMuted) },
          maxLines = 3,
          colors = fieldColors
        )

        OutlinedTextField(
          value = pincode,
          onValueChange = { raw ->
            pincode = raw.filter { it.isDigit() }.take(6)
            validationError = null
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_pincode_input"),
          label = { Text("Pincode (6 digits) *", color = TextSlate) },
          placeholder = { Text("600001", color = TextMuted) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          colors = fieldColors
        )
      }

      // 2. Marital Status, Spouse & Dynamic Children List
      MaritalAndChildrenSection(
        maritalStatus = maritalStatus,
        onMaritalStatusChange = { next ->
          maritalStatus = next
          validationError = null
          if (next == "SINGLE") {
            spouseName = ""
            weddingAnniversary = ""
            resizeChildrenList(0)
          }
        },
        spouseName = spouseName,
        onSpouseNameChange = { spouseName = it; validationError = null },
        weddingAnniversary = weddingAnniversary,
        onWeddingAnniversaryChange = { weddingAnniversary = it },
        childrenCount = childrenCount,
        onChildrenCountChange = { nextCount ->
          resizeChildrenList(nextCount)
          validationError = null
        },
        children = children,
        onUpdateChild = { index, updatedChild ->
          children = children.mapIndexed { i, existing ->
            if (i == index) updatedChild else existing
          }
          validationError = null
        },
        fieldColors = fieldColors
      )

      // 3. Parents' Details
      ParentsDetailsSection(
        fatherName = fatherName,
        onFatherNameChange = { fatherName = it },
        motherName = motherName,
        onMotherNameChange = { motherName = it },
        parentsPhone = parentsPhone,
        onParentsPhoneChange = { parentsPhone = it },
        fieldColors = fieldColors
      )

      // 4. Baptism Details
      BaptismDetailsSection(
        baptismStatus = baptismStatus,
        onBaptismStatusChange = { baptismStatus = it },
        baptismDate = baptismDate,
        onBaptismDateChange = { baptismDate = it },
        baptismPlace = baptismPlace,
        onBaptismPlaceChange = { baptismPlace = it },
        baptizedBy = baptizedBy,
        onBaptizedByChange = { baptizedBy = it },
        holySpiritBaptized = holySpiritBaptized,
        onHolySpiritBaptizedChange = { holySpiritBaptized = it },
        fieldColors = fieldColors
      )

      // 5. Fellowship & Volunteer Groups
      FellowshipVolunteerSection(
        selectedGroups = volunteeredGroups,
        onToggleGroup = { groupName ->
          volunteeredGroups = if (groupName in volunteeredGroups) {
            volunteeredGroups - groupName
          } else {
            volunteeredGroups + groupName
          }
        },
        customMinistryNote = ministryGroup,
        onCustomMinistryNoteChange = { ministryGroup = it },
        fieldColors = fieldColors
      )

      // 6. Church Doctrine & Tithe / Offering Commitments
      CommitmentsChecklistSection(
        acceptedChurchDoctrine = acceptedChurchDoctrine,
        onAcceptedChurchDoctrineChange = { acceptedChurchDoctrine = it; validationError = null },
        acceptedChurchDiscipline = acceptedChurchDiscipline,
        onAcceptedChurchDisciplineChange = { acceptedChurchDiscipline = it; validationError = null },
        committedToTitheOffering = committedToTitheOffering,
        onCommittedToTitheOfferingChange = { committedToTitheOffering = it; validationError = null },
        committedToMonthlyDues = committedToMonthlyDues,
        onCommittedToMonthlyDuesChange = { committedToMonthlyDues = it }
      )

      // 7. Household / Family Setup Card (Individual, Join Existing Family, or Start New Household)
      RegistrationSectionCard(
        stepNumber = 7,
        title = "Household & Family Link",
        subtitle = "Only one Family Head is needed per household"
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf(
            "INDIVIDUAL" to "Individual / Later",
            "JOIN_EXISTING" to "Join Existing Family",
            "CREATE_HEAD" to "Start New Family (Head)"
          ).forEach { (modeKey, label) ->
            val selected = familySetupMode == modeKey
            FilterChip(
              selected = selected,
              onClick = {
                familySetupMode = modeKey
                validationError = null
                joinHeadError = null
              },
              label = {
                Text(
                  text = label,
                  color = if (selected) TextWhite else TextDeepNavy,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  fontSize = 12.sp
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
              modifier = Modifier.testTag("reg_family_mode_${modeKey.lowercase()}")
            )
          }
        }

        when (familySetupMode) {
          "INDIVIDUAL" -> {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = SoftBlueContainer,
              border = BorderStroke(1.dp, SoftBlueBorder),
              modifier = Modifier.fillMaxWidth()
            ) {
              Text(
                text = "You will register as an Individual believer (not a duplicate Household Head). You can join a family or start a household anytime from your Profile.",
                style = MaterialTheme.typography.bodySmall.copy(color = TextDeepNavy),
                modifier = Modifier.padding(12.dp)
              )
            }
          }

          "JOIN_EXISTING" -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedTextField(
                value = joinHeadSearchQuery,
                onValueChange = {
                  joinHeadSearchQuery = it
                  joinHeadError = null
                },
                label = { Text("Family Head's Member ID or Phone *", color = TextSlate, fontSize = 12.sp) },
                placeholder = { Text("Enter Membership ID or mobile number", color = TextMuted) },
                singleLine = true,
                modifier = Modifier
                  .weight(1f)
                  .testTag("reg_join_family_search_input"),
                colors = fieldColors
              )
              Button(
                onClick = {
                  joinHeadError = null
                  if (joinHeadSearchQuery.isBlank()) {
                    joinHeadError = "Enter your Family Head's Membership ID or 10-digit phone number."
                    return@Button
                  }
                  isSearchingJoinHead = true
                  coroutineScope.launch {
                    val res = viewModel.lookupFamilyHeadByIdOrPhone(
                      query = joinHeadSearchQuery,
                      churchId = currentProfile?.churchId?.ifBlank { "church_main" } ?: "church_main"
                    )
                    isSearchingJoinHead = false
                    res.onSuccess { found ->
                      when {
                        found == null -> {
                          matchedJoinHead = null
                          joinHeadError = "No registered member found with that Membership ID or Phone."
                        }
                        found.uid == currentProfile?.uid -> {
                          matchedJoinHead = null
                          joinHeadError = "You cannot join your own account. Enter your Family Head's ID or phone."
                        }
                        else -> matchedJoinHead = found
                      }
                    }.onFailure { err ->
                      joinHeadError = com.example.core.util.FriendlyErrorMessage.from(err, "Unable to search right now. Please try again.")
                    }
                  }
                },
                enabled = !isSearchingJoinHead,
                colors = ButtonDefaults.buttonColors(
                  containerColor = ClassicChurchBlue,
                  contentColor = TextWhite
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("reg_join_family_lookup_button")
              ) {
                if (isSearchingJoinHead) {
                  CircularProgressIndicator(
                    color = TextWhite,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                  )
                } else {
                  Icon(
                    imageVector = Icons.Default.PersonSearch,
                    contentDescription = "Search Family Head",
                    tint = TextWhite,
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            }

            if (!joinHeadError.isNullOrBlank()) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = ErrorRedContainer,
                border = BorderStroke(1.dp, ErrorRed),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text(
                  text = joinHeadError!!,
                  color = ErrorRed,
                  style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                  modifier = Modifier.padding(10.dp)
                )
              }
            }

            if (matchedJoinHead != null) {
              val head = matchedJoinHead!!
              val targetFamName = head.familyName.ifBlank { "${head.fullName} Family" }
              val targetFamId = head.familyId.ifBlank { "fam_${head.uid}" }
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = SuccessGreenContainer,
                border = BorderStroke(1.dp, SuccessGreen),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  MemberAvatar(
                    photoUrl = head.profilePhotoUrl,
                    displayName = head.fullName,
                    size = 42.dp
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = targetFamName,
                      fontWeight = FontWeight.Bold,
                      color = TextDeepNavy,
                      fontSize = 14.sp
                    )
                    Text(
                      text = "Head: ${head.fullName} • ${head.membershipId}",
                      color = SuccessGreen,
                      fontWeight = FontWeight.SemiBold,
                      fontSize = 12.sp
                    )
                    Text(
                      text = "Family ID: $targetFamId",
                      color = TextSlate,
                      fontSize = 11.sp
                    )
                  }
                }
              }

              Text(
                text = "Your Role in this Family *",
                style = MaterialTheme.typography.labelMedium.copy(
                  fontWeight = FontWeight.Bold,
                  color = TextDeepNavy
                )
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                HOUSEHOLD_RELATIONSHIP_ROLES.forEach { role ->
                  val selected = joinRelationshipRole == role
                  FilterChip(
                    selected = selected,
                    onClick = { joinRelationshipRole = role },
                    label = {
                      Text(
                        text = role,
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
                    )
                  )
                }
              }
            }
          }

          else -> {
            if (maritalStatus == "MARRIED" && (spouseName.isNotBlank() || childrenCount > 0)) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = SuccessGreenContainer,
                border = BorderStroke(1.dp, SuccessGreen),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text(
                  text = "Your spouse and $childrenCount child(ren) entered above will be automatically added to this household roster. Add any additional relatives below if needed.",
                  style = MaterialTheme.typography.bodySmall.copy(color = TextDeepNavy),
                  modifier = Modifier.padding(10.dp)
                )
              }
            }
            com.example.presentation.member.FamilyMembersSection(
              familyName = familyName,
              onFamilyNameChange = { familyName = it },
              familyMembers = familyMembers,
              onAddMember = { entry -> familyMembers = familyMembers + entry },
              onUpdateMember = { entry ->
                familyMembers = familyMembers.map { if (it.id == entry.id) entry else it }
              },
              onRemoveMember = { id ->
                familyMembers = familyMembers.filterNot { it.id == id }
              }
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      Button(
        onClick = {
          val phoneDigits = phoneInput.filter { it.isDigit() }
          val pincodeDigits = pincode.filter { it.isDigit() }
          val missingChildIndex = if (maritalStatus != "SINGLE" && childrenCount > 0) {
            (0 until childrenCount).firstOrNull { idx ->
              val c = children.getOrNull(idx)
              c == null || c.name.isBlank() || c.gender.isBlank() || c.dateOfBirth.isBlank()
            }
          } else {
            null
          }

          when {
            fullName.isBlank() -> validationError = "Please enter your full name."
            phoneDigits.length < 10 -> validationError = "Please enter a valid 10-digit mobile number."
            dateOfBirth.isBlank() -> validationError = "Please enter your date of birth (DD/MM/YYYY)."
            gender.isBlank() -> validationError = "Please select your gender."
            occupation.isBlank() -> validationError = "Please enter your occupation or profession."
            address.isBlank() -> validationError = "Please enter your full residential address."
            pincodeDigits.length != 6 -> validationError = "Please enter a valid 6-digit pincode."
            maritalStatus == "MARRIED" && spouseName.isBlank() ->
              validationError = "Please enter your spouse's full name."
            missingChildIndex != null ->
              validationError = "Please enter Name, Gender, and Date of Birth for Child ${missingChildIndex + 1}."
            !acceptedChurchDoctrine ->
              validationError = "Please tick the Church Doctrine & Statement of Faith acceptance box."
            !acceptedChurchDiscipline ->
              validationError = "Please tick the Worship Fellowship & Church Discipline commitment box."
            !committedToTitheOffering ->
              validationError = "Please tick the Tithe & Offering commitment box."
            familySetupMode == "JOIN_EXISTING" && matchedJoinHead == null ->
              validationError = "Please search and select your Family Head, or switch to 'Individual / Later'."
            else -> {
              validationError = null
              val targetHead = matchedJoinHead
              val joinFamId = targetHead?.let { it.familyId.ifBlank { "fam_${it.uid}" } }.orEmpty()
              val joinFamName = targetHead?.let { it.familyName.ifBlank { "${it.fullName} Family" } }.orEmpty()
              viewModel.registerNewBeliever(
                fullName = fullName,
                phoneInput = phoneInput,
                emailInput = email,
                dateOfBirth = dateOfBirth,
                gender = gender,
                address = address,
                baptismStatus = baptismStatus,
                baptismDate = baptismDate,
                baptismPlace = baptismPlace,
                baptizedBy = baptizedBy,
                fatherName = fatherName,
                motherName = motherName,
                spouseName = spouseName,
                familyName = if (familySetupMode == "CREATE_HEAD") familyName else "",
                familyMembers = if (familySetupMode == "CREATE_HEAD") familyMembers else emptyList(),
                ministryGroup = ministryGroup,
                profilePhotoUrl = selectedPhotoUri,
                familySetupMode = familySetupMode,
                joinTargetFamilyId = joinFamId,
                joinTargetFamilyName = joinFamName,
                joinRelationshipRole = joinRelationshipRole,
                pincode = pincodeDigits,
                occupation = occupation,
                maritalStatus = maritalStatus,
                weddingAnniversary = weddingAnniversary,
                childrenCount = childrenCount,
                children = children.take(childrenCount),
                parentsPhone = parentsPhone,
                holySpiritBaptized = holySpiritBaptized,
                acceptedChurchDoctrine = acceptedChurchDoctrine,
                acceptedChurchDiscipline = acceptedChurchDiscipline,
                committedToTitheOffering = committedToTitheOffering,
                committedToMonthlyDues = committedToMonthlyDues,
                volunteeredGroups = volunteeredGroups,
                onComplete = onRegistrationSubmitted
              )
            }
          }
        },
        enabled = !isSubmitting,
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("submit_application_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = ClassicChurchBlue,
          contentColor = TextWhite
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
      ) {
        if (isSubmitting) {
          CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            color = TextWhite,
            strokeWidth = 2.dp
          )
        } else {
          Text(
            text = stringResource(id = R.string.submit_application),
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextWhite
            )
          )
        }
      }

      TextButton(
        onClick = { viewModel.signOut(context) },
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("reg_sign_out_button")
      ) {
        Text(
          text = "Use a different account (" + stringResource(id = R.string.sign_out) + ")",
          color = ErrorRed,
          fontWeight = FontWeight.SemiBold
        )
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
