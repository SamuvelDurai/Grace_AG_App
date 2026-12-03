package com.example.presentation.profile

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Church
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkOutline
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.localization.LanguageManager
import com.example.core.model.ChurchConfig
import com.example.core.model.UserProfile
import com.example.core.model.UserRole
import com.example.core.util.ProfilePhotoHelper
import com.example.core.util.toFriendlyMessage
import com.example.presentation.auth.AuthViewModel
import com.example.presentation.common.MemberAvatar
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.CleanBackground
import com.example.ui.theme.DeepRoyalNavy
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorRedContainer
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextIceBlue
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StaffProfileStat(
  val label: String,
  val value: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffProfileScreen(
  userProfile: UserProfile,
  churchConfig: ChurchConfig,
  viewModel: AuthViewModel,
  currentLanguage: String,
  stats: List<StaffProfileStat>,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL
  val isAdmin = userProfile.userRole == UserRole.SUPER_ADMIN

  BackHandler { onNavigateBack() }

  var fullName by remember(userProfile.uid) { mutableStateOf(userProfile.displayName) }
  var designation by remember(userProfile.uid) {
    mutableStateOf(
      userProfile.designation.ifBlank {
        if (isAdmin) "Church Super Administrator" else "Senior Pastor"
      }
    )
  }
  var phoneNumber by remember(userProfile.uid) { mutableStateOf(userProfile.phoneNumber) }
  var email by remember(userProfile.uid) { mutableStateOf(userProfile.email) }
  var dateOfBirth by remember(userProfile.uid) { mutableStateOf(userProfile.dateOfBirth) }
  var address by remember(userProfile.uid) { mutableStateOf(userProfile.address) }
  var ministryFocus by remember(userProfile.uid) {
    mutableStateOf(
      userProfile.ministryFocus.ifBlank {
        if (isAdmin) "Church Governance & Operations" else "Pastoral Care & Preaching"
      }
    )
  }
  var officeHours by remember(userProfile.uid) {
    mutableStateOf(
      userProfile.officeHours.ifBlank { "Tue–Sat • 10:00 AM – 5:00 PM" }
    )
  }
  var servingSince by remember(userProfile.uid) { mutableStateOf(userProfile.servingSince) }
  var bio by remember(userProfile.uid) { mutableStateOf(userProfile.bio) }
  var photoUrl by remember(userProfile.uid, userProfile.photoUrl) { mutableStateOf(userProfile.photoUrl) }

  var isUploadingPhoto by remember { mutableStateOf(false) }
  var isSaving by remember { mutableStateOf(false) }
  var feedbackMessage by remember { mutableStateOf<String?>(null) }
  var isErrorFeedback by remember { mutableStateOf(false) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri: Uri? ->
    if (uri != null) {
      isUploadingPhoto = true
      coroutineScope.launch {
        val encoded = withContext(Dispatchers.IO) {
          ProfilePhotoHelper.encodeUriToCompressedDataUri(context, uri)
        }
        if (encoded != null) {
          photoUrl = encoded
          viewModel.updateStaffPhoto(encoded) { res ->
            isUploadingPhoto = false
            res.onSuccess {
              Toast.makeText(
                context,
                if (isTamil) "சுயவிவரப் படம் சேமிக்கப்பட்டது" else "Profile photo saved",
                Toast.LENGTH_SHORT
              ).show()
            }.onFailure { err ->
              Toast.makeText(
                context,
                err.toFriendlyMessage("Failed to save photo. Please try again."),
                Toast.LENGTH_LONG
              ).show()
            }
          }
        } else {
          isUploadingPhoto = false
          Toast.makeText(context, "Could not process selected photo", Toast.LENGTH_SHORT).show()
        }
      }
    }
  }

  val focusOptions = if (isAdmin) {
    listOf(
      "Church Governance & Operations",
      "Accounts & Financial Oversight",
      "Member & Staff Administration",
      "Digital Ministry & Releases"
    )
  } else {
    listOf(
      "Pastoral Care & Preaching",
      "Counseling & Hospital Visitation",
      "Youth & Worship Ministry",
      "Family & Care Cells"
    )
  }

  val screenTitle = if (isAdmin) {
    stringResource(id = R.string.admin_profile_title)
  } else {
    stringResource(id = R.string.pastor_profile_title)
  }

  Scaffold(
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
              .size(48.dp)
              .testTag("staff_profile_back_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = ClassicChurchBlue
            )
          }
        },
        title = {
          Text(
            text = screenTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
      )
    },
    containerColor = CleanBackground,
    modifier = modifier.testTag("staff_profile_screen")
  ) { paddingValues ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(paddingValues),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // Hero Identity Card with Sanctuary Backdrop & Instant Auto-Save Avatar
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = DeepRoyalNavy),
          elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
          Box(modifier = Modifier.fillMaxWidth()) {
            Image(
              painter = painterResource(
                id = if (isAdmin) R.drawable.img_sanctuary_hero else R.drawable.img_prayer_hands
              ),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .matchParentSize()
                .alpha(0.28f)
            )
            Box(
              modifier = Modifier
                .matchParentSize()
                .background(
                  Brush.verticalGradient(
                    colors = listOf(
                      DeepRoyalNavy.copy(alpha = 0.65f),
                      DeepRoyalNavy.copy(alpha = 0.94f)
                    )
                  )
                )
            )
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Box(
                modifier = Modifier
                  .size(92.dp)
                  .clickable(enabled = !isUploadingPhoto) {
                    photoPickerLauncher.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  }
                  .testTag("staff_profile_avatar_upload"),
                contentAlignment = Alignment.Center
              ) {
                MemberAvatar(
                  photoUrl = photoUrl,
                  displayName = fullName.ifBlank { userProfile.displayName },
                  size = 88.dp
                )
                if (isUploadingPhoto) {
                  Box(
                    modifier = Modifier
                      .size(88.dp)
                      .clip(CircleShape)
                      .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                  ) {
                    CircularProgressIndicator(
                      color = TextWhite,
                      strokeWidth = 2.5.dp,
                      modifier = Modifier.size(28.dp)
                    )
                  }
                }
                Surface(
                  shape = CircleShape,
                  color = ClassicChurchBlue,
                  border = BorderStroke(2.dp, TextWhite),
                  modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(30.dp)
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Default.CameraAlt,
                      contentDescription = "Update Profile Photo",
                      tint = TextWhite,
                      modifier = Modifier.size(16.dp)
                    )
                  }
                }
              }

              Spacer(modifier = Modifier.height(12.dp))
              Text(
                text = fullName.ifBlank { if (isAdmin) "Super Admin" else "Pastor" },
                style = MaterialTheme.typography.headlineSmall.copy(
                  fontWeight = FontWeight.ExtraBold,
                  color = TextWhite
                )
              )
              Text(
                text = designation.ifBlank { if (isAdmin) "Church Super Administrator" else "Senior Pastor" },
                style = MaterialTheme.typography.bodyMedium.copy(
                  color = TextIceBlue,
                  fontWeight = FontWeight.Medium
                )
              )
              Spacer(modifier = Modifier.height(10.dp))
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = Color.White.copy(alpha = 0.18f)
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Icon(
                      imageVector = Icons.Default.VerifiedUser,
                      contentDescription = null,
                      tint = TextWhite,
                      modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      text = if (isAdmin) "SUPER ADMIN" else "APPROVED PASTOR",
                      style = MaterialTheme.typography.labelSmall.copy(
                        color = TextWhite,
                        fontWeight = FontWeight.Bold
                      )
                    )
                  }
                }
                if (userProfile.membershipId.isNotBlank()) {
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.White.copy(alpha = 0.14f)
                  ) {
                    Text(
                      text = userProfile.membershipId,
                      style = MaterialTheme.typography.labelSmall.copy(
                        color = TextIceBlue,
                        fontWeight = FontWeight.SemiBold
                      ),
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                  }
                }
              }

              if (churchConfig.name.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Default.Church,
                    contentDescription = null,
                    tint = TextIceBlue,
                    modifier = Modifier.size(14.dp)
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = churchConfig.name,
                    style = MaterialTheme.typography.labelSmall.copy(color = TextIceBlue)
                  )
                }
              }
            }
          }
        }
      }

      // Live Ministry / Administration Overview Metrics
      if (stats.isNotEmpty()) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            stats.take(3).forEach { stat ->
              Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, SoftBlueBorder)
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp, horizontal = 10.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Text(
                    text = stat.value,
                    style = MaterialTheme.typography.titleLarge.copy(
                      fontWeight = FontWeight.ExtraBold,
                      color = ClassicChurchBlue
                    )
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = stat.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall.copy(
                      color = TextSlate,
                      fontWeight = FontWeight.Medium
                    )
                  )
                }
              }
            }
          }
        }
      }

      // Feedback banner if saved or error
      if (!feedbackMessage.isNullOrBlank()) {
        item {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isErrorFeedback) ErrorRedContainer else SuccessGreenContainer,
            border = BorderStroke(1.dp, if (isErrorFeedback) ErrorRed else SuccessGreen),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (isErrorFeedback) ErrorRed else SuccessGreen,
                modifier = Modifier.size(18.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = feedbackMessage!!,
                style = MaterialTheme.typography.bodySmall.copy(
                  color = if (isErrorFeedback) ErrorRed else SuccessGreen,
                  fontWeight = FontWeight.SemiBold
                )
              )
            }
          }
        }
      }

      // Personal & Contact Details Card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
          border = BorderStroke(1.dp, SoftBlueBorder)
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            StaffSectionTitle(
              icon = Icons.Default.Person,
              title = if (isTamil) "தனிப்பட்ட & தொடர்பு விவரங்கள்" else "Personal & Contact Details"
            )

            StaffProfileField(
              value = fullName,
              onValueChange = { fullName = it },
              label = if (isTamil) "முழுப் பெயர்" else "Full Name",
              icon = Icons.Default.Person,
              testTag = "staff_profile_name_input"
            )

            StaffProfileField(
              value = designation,
              onValueChange = { designation = it },
              label = if (isTamil) "பதவி / ஊழியத் தலைப்பு" else "Title / Designation",
              placeholder = if (isAdmin) "Enter administrative title" else "Enter pastoral title",
              icon = Icons.Default.Badge,
              testTag = "staff_profile_designation_input"
            )

            StaffProfileField(
              value = phoneNumber,
              onValueChange = { phoneNumber = it },
              label = if (isTamil) "தொலைபேசி எண்" else "Mobile / Helpline Number",
              icon = Icons.Default.Phone,
              keyboardType = KeyboardType.Phone,
              testTag = "staff_profile_phone_input"
            )

            StaffProfileField(
              value = email,
              onValueChange = { email = it },
              label = if (isTamil) "மின்னஞ்சல் முகவரி" else "Email Address",
              icon = Icons.Default.Email,
              keyboardType = KeyboardType.Email,
              testTag = "staff_profile_email_input"
            )

            StaffProfileField(
              value = dateOfBirth,
              onValueChange = { dateOfBirth = it },
              label = if (isTamil) "பிறந்த தேதி (DD/MM/YYYY)" else "Date of Birth (DD/MM/YYYY)",
              placeholder = "15/06/1984",
              icon = Icons.Default.Schedule,
              testTag = "staff_profile_dob_input"
            )

            StaffProfileField(
              value = address,
              onValueChange = { address = it },
              label = if (isTamil) "முகவரி / அலுவலக இடம்" else "Address / Parsonage Location",
              icon = Icons.Default.LocationOn,
              singleLine = false,
              maxLines = 3,
              testTag = "staff_profile_address_input"
            )
          }
        }
      }

      // Ministry & Leadership Details Card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
          border = BorderStroke(1.dp, SoftBlueBorder)
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            StaffSectionTitle(
              icon = Icons.Default.WorkOutline,
              title = if (isAdmin) {
                if (isTamil) "நிர்வாகப் பொறுப்பு & விவரங்கள்" else "Administration & Leadership Details"
              } else {
                if (isTamil) "ஊழியப் பொறுப்பு & ஆலோசனை நேரம்" else "Ministry & Pastoral Details"
              }
            )

            Text(
              text = if (isTamil) "முக்கிய பொறுப்புப் பிரிவு" else "Primary Focus Area",
              style = MaterialTheme.typography.labelSmall.copy(
                color = TextSlate,
                fontWeight = FontWeight.SemiBold
              )
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              focusOptions.forEach { option ->
                val selected = ministryFocus.equals(option, ignoreCase = true)
                FilterChip(
                  selected = selected,
                  onClick = { ministryFocus = option },
                  label = {
                    Text(
                      text = option,
                      style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                      )
                    )
                  },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SoftBlueContainer,
                    selectedLabelColor = ClassicChurchBlue,
                    containerColor = SurfaceWhite,
                    labelColor = TextSlate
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

            StaffProfileField(
              value = ministryFocus,
              onValueChange = { ministryFocus = it },
              label = if (isAdmin) {
                if (isTamil) "நிர்வாகப் பொறுப்பு" else "Administrative Responsibility"
              } else {
                if (isTamil) "ஊழியத் துறை" else "Ministry Focus / Wing"
              },
              icon = Icons.Default.Church,
              testTag = "staff_profile_focus_input"
            )

            StaffProfileField(
              value = officeHours,
              onValueChange = { officeHours = it },
              label = if (isAdmin) {
                if (isTamil) "அலுவலக நேரம்" else "Office Availability Hours"
              } else {
                if (isTamil) "போதகர் ஆலோசனை & சந்திப்பு நேரம்" else "Counseling & Office Hours"
              },
              placeholder = "Tue–Sat • 10:00 AM – 5:00 PM",
              icon = Icons.Default.Schedule,
              testTag = "staff_profile_hours_input"
            )

            StaffProfileField(
              value = servingSince,
              onValueChange = { servingSince = it },
              label = if (isTamil) "ஊழியம் தொடங்கிய ஆண்டு" else "Serving Since (Year)",
              placeholder = "YYYY",
              icon = Icons.Default.VerifiedUser,
              keyboardType = KeyboardType.Number,
              testTag = "staff_profile_since_input"
            )

            StaffProfileField(
              value = bio,
              onValueChange = { bio = it },
              label = if (isAdmin) {
                if (isTamil) "நிர்வாகக் குறிப்பு" else "Admin Bio / Role Summary"
              } else {
                if (isTamil) "போதகர் குறிப்பு / தரிசனம்" else "Pastoral Bio / Vision Message"
              },
              placeholder = if (isAdmin) "Overseeing GRACE AG church systems & governance" else "Serving GRACE AG families in prayer, Word, and pastoral care",
              icon = Icons.Default.Badge,
              singleLine = false,
              maxLines = 4,
              testTag = "staff_profile_bio_input"
            )
          }
        }
      }

      // Save Action Button
      item {
        Button(
          onClick = {
            if (fullName.trim().isBlank()) {
              feedbackMessage = if (isTamil) "முழுப் பெயரை உள்ளிடவும்." else "Please enter your full name."
              isErrorFeedback = true
              return@Button
            }
            isSaving = true
            feedbackMessage = null
            val updated = userProfile.copy(
              displayName = fullName.trim(),
              designation = designation.trim(),
              phoneNumber = phoneNumber.trim(),
              email = email.trim(),
              dateOfBirth = dateOfBirth.trim(),
              address = address.trim(),
              ministryFocus = ministryFocus.trim(),
              officeHours = officeHours.trim(),
              servingSince = servingSince.trim(),
              bio = bio.trim(),
              photoUrl = photoUrl
            )
            viewModel.updateStaffProfile(updated) { result ->
              isSaving = false
              result.onSuccess {
                isErrorFeedback = false
                feedbackMessage = if (isTamil) {
                  "சுயவிவர விவரங்கள் வெற்றிகரமாக சேமிக்கப்பட்டன."
                } else {
                  "Profile details saved and synced to cloud."
                }
                Toast.makeText(
                  context,
                  if (isTamil) "சுயவிவரம் புதுப்பிக்கப்பட்டது" else "Profile updated",
                  Toast.LENGTH_SHORT
                ).show()
              }.onFailure { err ->
                isErrorFeedback = true
                feedbackMessage = err.toFriendlyMessage("Failed to save profile details. Please try again.")
              }
            }
          },
          enabled = !isSaving,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("staff_profile_save_button"),
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = ClassicChurchBlue,
            contentColor = TextWhite
          )
        ) {
          if (isSaving) {
            CircularProgressIndicator(
              color = TextWhite,
              strokeWidth = 2.dp,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
          }
          Text(
            text = if (isSaving) {
              if (isTamil) "சேமிக்கிறது..." else "Saving Profile..."
            } else {
              if (isTamil) "சுயவிவர மாற்றங்களைச் சேமிக்கவும்" else "Save Profile Changes"
            },
            color = TextWhite,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
          )
        }
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun StaffSectionTitle(icon: ImageVector, title: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = SoftBlueContainer
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = ClassicChurchBlue,
        modifier = Modifier
          .padding(8.dp)
          .size(18.dp)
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
}

@Composable
private fun StaffProfileField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  icon: ImageVector,
  testTag: String,
  placeholder: String = "",
  keyboardType: KeyboardType = KeyboardType.Text,
  singleLine: Boolean = true,
  maxLines: Int = 1
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    placeholder = if (placeholder.isNotBlank()) {
      { Text(placeholder, color = TextMuted) }
    } else null,
    leadingIcon = {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = ClassicChurchBlue,
        modifier = Modifier.size(20.dp)
      )
    },
    singleLine = singleLine,
    maxLines = maxLines,
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    shape = RoundedCornerShape(12.dp),
    colors = OutlinedTextFieldDefaults.colors(
      focusedBorderColor = ClassicChurchBlue,
      unfocusedBorderColor = SoftBlueBorder,
      focusedTextColor = TextDeepNavy,
      unfocusedTextColor = TextDeepNavy,
      focusedLabelColor = ClassicChurchBlue,
      unfocusedLabelColor = TextSlate
    ),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(testTag)
  )
}
