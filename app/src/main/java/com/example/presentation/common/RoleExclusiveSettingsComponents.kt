package com.example.presentation.common

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Church
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import com.example.R
import com.example.core.localization.LanguageManager
import com.example.core.model.ChurchConfig
import com.example.core.model.UserProfile
import com.example.core.model.UserRole
import com.example.core.notifications.DailyVerseAlarmScheduler
import com.example.core.notifications.NotificationHelper
import com.example.data.admin.ChurchAdminRepository
import com.example.presentation.auth.AuthViewModel
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.SoftAmberContainer
import kotlinx.coroutines.launch

data class RoleAlertHighlight(
  val id: String,
  val title: String,
  val subtitle: String,
  val badge: String,
  val actionKey: String,
  val isUrgent: Boolean = false
)

@Composable
fun StaffProfileSummaryCard(
  userProfile: UserProfile,
  churchConfig: ChurchConfig,
  currentLanguage: String,
  onOpenProfile: () -> Unit,
  modifier: Modifier = Modifier
) {
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL
  val isAdmin = userProfile.userRole == UserRole.SUPER_ADMIN
  val roleTitle = userProfile.designation.ifBlank {
    if (isAdmin) "Church Super Administrator" else "Senior Pastor"
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onOpenProfile)
      .testTag("staff_profile_summary_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    border = BorderStroke(1.dp, SoftBlueBorder),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
  ) {
    Column(modifier = Modifier.padding(18.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        MemberAvatar(
          photoUrl = userProfile.photoUrl,
          displayName = userProfile.displayName.ifBlank { if (isAdmin) "Admin" else "Pastor" },
          size = 58.dp
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = userProfile.displayName.ifBlank { if (isAdmin) "Super Admin" else "Pastor" },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          Text(
            text = roleTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall.copy(
              color = ClassicChurchBlue,
              fontWeight = FontWeight.SemiBold
            )
          )
          val metaParts = listOfNotNull(
            userProfile.membershipId.takeIf { it.isNotBlank() },
            churchConfig.name.takeIf { it.isNotBlank() }
          )
          if (metaParts.isNotEmpty()) {
            Text(
              text = metaParts.joinToString(" • "),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
            )
          }
        }
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = SoftBlueContainer
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.Edit,
              contentDescription = null,
              tint = ClassicChurchBlue,
              modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (isTamil) "திருத்து" else "Edit",
              style = MaterialTheme.typography.labelSmall.copy(
                color = ClassicChurchBlue,
                fontWeight = FontWeight.Bold
              )
            )
          }
        }
      }

      val quickDetails = buildList {
        if (userProfile.ministryFocus.isNotBlank()) add(userProfile.ministryFocus)
        if (userProfile.officeHours.isNotBlank()) add(userProfile.officeHours)
        if (userProfile.phoneNumber.isNotBlank()) add(userProfile.phoneNumber)
      }
      if (quickDetails.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = SoftBlueBorder)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = quickDetails.joinToString("  •  "),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelSmall.copy(color = TextSlate, lineHeight = 16.sp)
        )
      }
    }
  }
}

@Composable
fun PastorExclusiveNotificationsCard(
  churchId: String,
  currentLanguage: String,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL

  var careAlerts by remember { mutableStateOf(NotificationHelper.isPastorCareAlertsEnabled(context)) }
  var prayerAlerts by remember { mutableStateOf(NotificationHelper.isPastorPrayerAlertsEnabled(context)) }
  var approvalAlerts by remember { mutableStateOf(NotificationHelper.isPastorApprovalAlertsEnabled(context)) }
  var weeklyBirthdays by remember { mutableStateOf(NotificationHelper.isPastorWeeklyBirthdaysEnabled(context)) }
  var dailyVerse by remember { mutableStateOf(NotificationHelper.isDailyVerseEnabled(context)) }
  var churchNotices by remember { mutableStateOf(NotificationHelper.isNoticesEnabled(context)) }
  var hasPermission by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasPermission = granted || NotificationHelper.hasNotificationPermission(context)
    if (granted) {
      DailyVerseAlarmScheduler.syncSchedule(context)
      NotificationHelper.syncFcmSubscriptions(context, churchId, UserRole.PASTOR)
      Toast.makeText(context, "Pastor notifications enabled", Toast.LENGTH_SHORT).show()
    }
  }

  fun updateToggle(key: String, enabled: Boolean) {
    NotificationHelper.setPreference(context, key, enabled)
    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
      permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (key == NotificationHelper.PREF_DAILY_VERSE) {
      DailyVerseAlarmScheduler.syncSchedule(context)
    }
    NotificationHelper.syncFcmSubscriptions(
      context = context,
      churchId = churchId,
      role = UserRole.PASTOR
    )
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("pastor_exclusive_notifications_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = SoftBlueContainer) {
          Icon(
            imageVector = Icons.Default.NotificationsActive,
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier.padding(8.dp).size(18.dp)
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(id = R.string.pastor_exclusive_alerts_title),
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          Text(
            text = stringResource(id = R.string.pastor_exclusive_alerts_subtitle),
            style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
          )
        }
      }

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.Favorite,
        title = if (isTamil) "போதகர் பராமரிப்பு எச்சரிக்கைகள்" else "Pastoral Care Alerts",
        subtitle = if (isTamil) "மருத்துவமனை, இல்ல ஆசீர்வாதம், துயர ஆறுதல் & இன்றைய சந்திப்புகள்" else "Hospital visits, home dedications, bereavement & today's follow-ups",
        checked = careAlerts,
        testTag = "pastor_toggle_care_alerts",
        onCheckedChange = {
          careAlerts = it
          updateToggle(NotificationHelper.PREF_PASTOR_CARE_ALERTS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.VolunteerActivism,
        title = if (isTamil) "புதிய ஜெப விண்ணப்ப எச்சரிக்கைகள்" else "Believer Prayer Request Alerts",
        subtitle = if (isTamil) "உறுப்பினர்கள் புதிய ஜெப விண்ணப்பம் அனுப்பும்போது உடனடி அறிவிப்பு" else "Instant alert whenever a member submits a prayer request",
        checked = prayerAlerts,
        testTag = "pastor_toggle_prayer_alerts",
        onCheckedChange = {
          prayerAlerts = it
          updateToggle(NotificationHelper.PREF_PASTOR_PRAYER_ALERTS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.HowToReg,
        title = if (isTamil) "புதிய உறுப்பினர் ஒப்புதல் எச்சரிக்கைகள்" else "Member Approval Alerts",
        subtitle = if (isTamil) "புதிய சபை உறுப்பினர் விண்ணப்பங்கள் வரும்போது அறிவிப்பு" else "Notify when new believers apply for church membership",
        checked = approvalAlerts,
        testTag = "pastor_toggle_approval_alerts",
        onCheckedChange = {
          approvalAlerts = it
          updateToggle(NotificationHelper.PREF_PASTOR_APPROVAL_ALERTS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.Cake,
        title = if (isTamil) "வாராந்திர பிறந்தநாள் சுருக்கம் (7 நாட்கள்)" else "Weekly 7-Day Birthday Digest",
        subtitle = if (isTamil) "வரும் 7 நாட்களுக்கான சபை குடும்ப பிறந்தநாள்கள் & திருமண நாள்கள்" else "7-day ahead list of church birthdays & wedding anniversaries",
        checked = weeklyBirthdays,
        testTag = "pastor_toggle_weekly_birthdays",
        onCheckedChange = {
          weeklyBirthdays = it
          updateToggle(NotificationHelper.PREF_PASTOR_WEEKLY_BIRTHDAYS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.AutoStories,
        title = stringResource(id = R.string.daily_bible_verse_setting),
        subtitle = stringResource(id = R.string.daily_verse_time_hint),
        checked = dailyVerse,
        testTag = "pastor_toggle_daily_verse",
        onCheckedChange = {
          dailyVerse = it
          updateToggle(NotificationHelper.PREF_DAILY_VERSE, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.Campaign,
        title = stringResource(id = R.string.notices_alerts_setting),
        subtitle = stringResource(id = R.string.notices_alerts_hint),
        checked = churchNotices,
        testTag = "pastor_toggle_church_notices",
        onCheckedChange = {
          churchNotices = it
          updateToggle(NotificationHelper.PREF_NOTICES_ALERTS, it)
        }
      )

      if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        OutlinedButton(
          onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ClassicChurchBlue),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("pastor_notif_permission_button")
        ) {
          Text(
            text = if (isTamil) "அறிவிப்புகளுக்கு அனுமதி அளிக்கவும்" else "Allow System Notifications",
            color = ClassicChurchBlue,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }
  }
}

@Composable
fun AdminExclusiveNotificationsCard(
  churchId: String,
  currentLanguage: String,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL

  var securityAlerts by remember { mutableStateOf(NotificationHelper.isAdminSecurityAlertsEnabled(context)) }
  var approvalAlerts by remember { mutableStateOf(NotificationHelper.isAdminApprovalAlertsEnabled(context)) }
  var updateReminders by remember { mutableStateOf(NotificationHelper.isAdminUpdateRemindersEnabled(context)) }
  var weeklyBirthdays by remember { mutableStateOf(NotificationHelper.isPastorWeeklyBirthdaysEnabled(context)) }
  var dailyVerse by remember { mutableStateOf(NotificationHelper.isDailyVerseEnabled(context)) }
  var churchNotices by remember { mutableStateOf(NotificationHelper.isNoticesEnabled(context)) }
  var hasPermission by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasPermission = granted || NotificationHelper.hasNotificationPermission(context)
    if (granted) {
      DailyVerseAlarmScheduler.syncSchedule(context)
      NotificationHelper.syncFcmSubscriptions(context, churchId, UserRole.SUPER_ADMIN)
      Toast.makeText(context, "Admin notifications enabled", Toast.LENGTH_SHORT).show()
    }
  }

  fun updateToggle(key: String, enabled: Boolean) {
    NotificationHelper.setPreference(context, key, enabled)
    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
      permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (key == NotificationHelper.PREF_DAILY_VERSE) {
      DailyVerseAlarmScheduler.syncSchedule(context)
    }
    NotificationHelper.syncFcmSubscriptions(
      context = context,
      churchId = churchId,
      role = UserRole.SUPER_ADMIN
    )
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("admin_exclusive_notifications_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = SoftBlueContainer) {
          Icon(
            imageVector = Icons.Default.AdminPanelSettings,
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier.padding(8.dp).size(18.dp)
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(id = R.string.admin_exclusive_alerts_title),
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          Text(
            text = stringResource(id = R.string.admin_exclusive_alerts_subtitle),
            style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
          )
        }
      }

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.Security,
        title = if (isTamil) "பாதுகாப்பு & தணிக்கை எச்சரிக்கைகள்" else "Security & Governance Audit Alerts",
        subtitle = if (isTamil) "பங்கு மாற்றங்கள், போதகர் அழைப்புகள் & நிர்வாகப் பதிவுகள்" else "Role changes, pastor invites, and administrative audit trail events",
        checked = securityAlerts,
        testTag = "admin_toggle_security_alerts",
        onCheckedChange = {
          securityAlerts = it
          updateToggle(NotificationHelper.PREF_ADMIN_SECURITY_ALERTS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.HowToReg,
        title = if (isTamil) "கணக்கு & உறுப்பினர் ஒப்புதல் எச்சரிக்கைகள்" else "Account & Membership Approval Alerts",
        subtitle = if (isTamil) "ஒப்புதலுக்காகக் காத்திருக்கும் புதிய கணக்குகள்" else "Notify when new member applications require admin review",
        checked = approvalAlerts,
        testTag = "admin_toggle_approval_alerts",
        onCheckedChange = {
          approvalAlerts = it
          updateToggle(NotificationHelper.PREF_ADMIN_APPROVAL_ALERTS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.SystemUpdate,
        title = if (isTamil) "செயலி பதிப்பு & சபை அமைப்பு நினைவூட்டல்" else "App Release & Config Sync Notices",
        subtitle = if (isTamil) "புதிய APK வெளியீடு மற்றும் சபை UPI/அமைப்பு மாற்றங்கள்" else "APK update publishing and church configuration sync status",
        checked = updateReminders,
        testTag = "admin_toggle_update_reminders",
        onCheckedChange = {
          updateReminders = it
          updateToggle(NotificationHelper.PREF_ADMIN_UPDATE_REMINDERS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.Cake,
        title = if (isTamil) "வாராந்திர பிறந்தநாள் சுருக்கம் (7 நாட்கள்)" else "Weekly 7-Day Birthday Digest",
        subtitle = if (isTamil) "சபைக் குடும்ப பிறந்தநாள் வாராந்திர நினைவூட்டல்" else "Upcoming 7-day church family birthday reminder list",
        checked = weeklyBirthdays,
        testTag = "admin_toggle_weekly_birthdays",
        onCheckedChange = {
          weeklyBirthdays = it
          updateToggle(NotificationHelper.PREF_PASTOR_WEEKLY_BIRTHDAYS, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.AutoStories,
        title = stringResource(id = R.string.daily_bible_verse_setting),
        subtitle = stringResource(id = R.string.daily_verse_time_hint),
        checked = dailyVerse,
        testTag = "admin_toggle_daily_verse",
        onCheckedChange = {
          dailyVerse = it
          updateToggle(NotificationHelper.PREF_DAILY_VERSE, it)
        }
      )

      HorizontalDivider(color = SoftBlueBorder)

      RoleNotifToggleRow(
        icon = Icons.Default.Campaign,
        title = stringResource(id = R.string.notices_alerts_setting),
        subtitle = stringResource(id = R.string.notices_alerts_hint),
        checked = churchNotices,
        testTag = "admin_toggle_church_notices",
        onCheckedChange = {
          churchNotices = it
          updateToggle(NotificationHelper.PREF_NOTICES_ALERTS, it)
        }
      )

      if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        OutlinedButton(
          onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ClassicChurchBlue),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("admin_notif_permission_button")
        ) {
          Text(
            text = if (isTamil) "அறிவிப்புகளுக்கு அனுமதி அளிக்கவும்" else "Allow System Notifications",
            color = ClassicChurchBlue,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }
  }
}

@Composable
fun PastorExclusiveSettingsTab(
  userProfile: UserProfile,
  churchConfig: ChurchConfig,
  languageManager: LanguageManager,
  currentLanguage: String,
  viewModel: AuthViewModel,
  onOpenProfile: () -> Unit,
  onOpenCareAlerts: () -> Unit,
  onOpenPrayers: () -> Unit,
  onOpenDailyVerse: () -> Unit,
  onOpenMembers: () -> Unit,
  churchAdminRepository: ChurchAdminRepository? = null,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL
  val churchId = userProfile.churchId.ifBlank { "church_main" }
  var isSavingLogo by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("pastor_exclusive_settings_tab"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    item {
      Text(
        text = stringResource(id = R.string.pastor_exclusive_settings_title),
        style = MaterialTheme.typography.titleLarge.copy(
          fontWeight = FontWeight.Bold,
          color = TextDeepNavy
        )
      )
    }

    // 1. Pastor Profile Card -> Dedicated StaffProfileScreen
    item {
      StaffProfileSummaryCard(
        userProfile = userProfile,
        churchConfig = churchConfig,
        currentLanguage = currentLanguage,
        onOpenProfile = onOpenProfile
      )
    }

    // 1b. Church Logo Branding (Google Drive Link)
    if (churchAdminRepository != null) {
      item {
        ChurchLogoSettingsCard(
          currentLogoUrl = churchConfig.logoUrl,
          isSaving = isSavingLogo,
          onSaveLogoUrl = { normalizedUrl ->
            isSavingLogo = true
            coroutineScope.launch {
              val res = churchAdminRepository.updateChurchLogoUrl(
                rawLogoUrl = normalizedUrl,
                actorName = userProfile.displayName.ifBlank { "Pastor" },
                churchId = churchId
              )
              isSavingLogo = false
              res.onSuccess { saved ->
                Toast.makeText(
                  context,
                  if (saved.isBlank()) "Church logo reset to default." else "Church logo updated across app!",
                  Toast.LENGTH_SHORT
                ).show()
              }.onFailure { err ->
                Toast.makeText(
                  context,
                  com.example.core.util.FriendlyErrorMessage.from(err, "Failed to update church logo. Please try again."),
                  Toast.LENGTH_LONG
                ).show()
              }
            }
          }
        )
      }
    }

    // 2. Exclusive Pastor Notification Controls
    item {
      PastorExclusiveNotificationsCard(
        churchId = churchId,
        currentLanguage = currentLanguage
      )
    }

    // 3. Exclusive Ministry Desk Quick Controls
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, SoftBlueBorder)
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = if (isTamil) "போதகர் ஊழிய கட்டுப்பாடுகள்" else "Pastoral Desk Quick Controls",
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          QuickControlActionRow(
            icon = Icons.Default.Favorite,
            title = if (isTamil) "போதகர் பராமரிப்பு மையம்" else "Pastoral Care Alert Center",
            subtitle = if (isTamil) "மருத்துவமனை, இல்ல சந்திப்பு & பிறந்தநாள்கள்" else "Hospital visits, home blessings & celebrations",
            onClick = onOpenCareAlerts,
            testTag = "pastor_settings_quick_care"
          )
          HorizontalDivider(color = SoftBlueBorder)
          QuickControlActionRow(
            icon = Icons.Default.VolunteerActivism,
            title = if (isTamil) "ஜெப விண்ணப்ப மேலாண்மை" else "Manage Prayer Requests",
            subtitle = if (isTamil) "விசுவாசிகளின் ஜெபக் கோரிக்கைகளுக்கு பதிலளிக்கவும்" else "Respond & pray over church prayer requests",
            onClick = onOpenPrayers,
            testTag = "pastor_settings_quick_prayers"
          )
          HorizontalDivider(color = SoftBlueBorder)
          QuickControlActionRow(
            icon = Icons.Default.AutoStories,
            title = if (isTamil) "தினசரி வேத வசன தானியங்கி அமைப்பு" else "Daily Verse Auto-Rotation",
            subtitle = if (isTamil) "காலை 6:00 வேத வசனம் மற்றும் தனிப்பயன் வசனங்கள்" else "Configure 6:00 AM automatic & pinned verses",
            onClick = onOpenDailyVerse,
            testTag = "pastor_settings_quick_verse"
          )
          HorizontalDivider(color = SoftBlueBorder)
          QuickControlActionRow(
            icon = Icons.Default.Group,
            title = if (isTamil) "உறுப்பினர் பட்டியல் & ஒப்புதல்" else "Member Directory & Approvals",
            subtitle = if (isTamil) "புதிய உறுப்பினர்களை ஒப்புதல் & CSV ஏற்றுமதி" else "Review pending applications & export directory",
            onClick = onOpenMembers,
            testTag = "pastor_settings_quick_members"
          )
        }
      }
    }

    // 4. Theme & Language
    item {
      ThemeModeSelectorCard()
    }

    item {
      InlineLanguagePreferenceCard(
        languageManager = languageManager,
        currentLanguage = currentLanguage
      )
    }

    // 5. Sign Out
    item {
      OutlinedButton(
        onClick = { viewModel.signOut(context) },
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("pastor_settings_sign_out"),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, ErrorRed),
        colors = ButtonDefaults.outlinedButtonColors(
          containerColor = SurfaceWhite,
          contentColor = ErrorRed
        )
      ) {
        Text(
          text = stringResource(id = R.string.sign_out),
          color = ErrorRed,
          fontWeight = FontWeight.Bold
        )
      }
      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@Composable
fun InlineLanguagePreferenceCard(
  languageManager: LanguageManager,
  currentLanguage: String,
  modifier: Modifier = Modifier
) {
  val isEnglish = currentLanguage == LanguageManager.LANG_ENGLISH
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = SoftBlueContainer) {
          Icon(
            imageVector = Icons.Default.Language,
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier.padding(8.dp).size(18.dp)
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(id = R.string.select_language),
          style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (isEnglish) SoftBlueContainer else SurfaceWhite,
          border = BorderStroke(1.5.dp, if (isEnglish) ClassicChurchBlue else SoftBlueBorder),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .clickable { languageManager.setLanguage(LanguageManager.LANG_ENGLISH) }
            .testTag("settings_inline_lang_en")
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
            Text(
              text = "🇬🇧 English",
              fontWeight = if (isEnglish) FontWeight.Bold else FontWeight.Medium,
              color = if (isEnglish) ClassicChurchBlue else TextDeepNavy
            )
          }
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (isTamil) SoftBlueContainer else SurfaceWhite,
          border = BorderStroke(1.5.dp, if (isTamil) ClassicChurchBlue else SoftBlueBorder),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .clickable { languageManager.setLanguage(LanguageManager.LANG_TAMIL) }
            .testTag("settings_inline_lang_ta")
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
            Text(
              text = "🇮🇳 தமிழ்",
              fontWeight = if (isTamil) FontWeight.Bold else FontWeight.Medium,
              color = if (isTamil) ClassicChurchBlue else TextDeepNavy
            )
          }
        }
      }
    }
  }
}

@Composable
fun QuickControlActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  testTag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 6.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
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
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium.copy(
          fontWeight = FontWeight.SemiBold,
          color = TextDeepNavy
        )
      )
      Text(
        text = subtitle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
      )
    }
    Icon(
      imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
      contentDescription = null,
      tint = TextSlate,
      modifier = Modifier.size(20.dp)
    )
  }
}

@Composable
fun RoleNotifToggleRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = ClassicChurchBlue,
      modifier = Modifier.size(18.dp)
    )
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodySmall.copy(
          fontWeight = FontWeight.SemiBold,
          color = TextDeepNavy
        )
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall.copy(
          color = TextSlate,
          lineHeight = 15.sp
        )
      )
    }
    Spacer(modifier = Modifier.width(8.dp))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = TextWhite,
        checkedTrackColor = ClassicChurchBlue
      ),
      modifier = Modifier.testTag(testTag)
    )
  }
}

@Composable
fun RoleAlertHighlightItem(
  alert: RoleAlertHighlight,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val bg = if (alert.isUrgent) SoftAmberContainer else SoftBlueContainer
  val accent = if (alert.isUrgent) AccentAmber else ClassicChurchBlue
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = bg,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("role_alert_item_${alert.id}")
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = alert.title,
          style = MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
        Text(
          text = alert.subtitle,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent
      ) {
        Text(
          text = alert.badge,
          style = MaterialTheme.typography.labelSmall.copy(
            color = TextWhite,
            fontWeight = FontWeight.Bold
          ),
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
      }
    }
  }
}
