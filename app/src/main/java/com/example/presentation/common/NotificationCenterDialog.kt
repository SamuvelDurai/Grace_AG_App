package com.example.presentation.common

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.localization.LanguageManager
import com.example.core.model.Announcement
import com.example.core.model.BibleVerse
import com.example.core.model.UserRole
import com.example.core.notifications.DailyVerseAlarmScheduler
import com.example.core.notifications.NotificationHelper
import com.example.data.content.DailyVerseSource
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite

@Composable
fun NotificationCenterDialog(
  churchId: String,
  userRole: UserRole,
  currentLanguage: String,
  todayVerse: BibleVerse,
  todayVerseSource: DailyVerseSource,
  announcements: List<Announcement>,
  highlightNote: String? = null,
  roleAlerts: List<RoleAlertHighlight> = emptyList(),
  onAlertAction: ((String) -> Unit)? = null,
  onDismiss: () -> Unit
) {
  val context = LocalContext.current
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL
  val prefs = remember(context) {
    context.applicationContext.getSharedPreferences(NotificationHelper.PREFS_NAME, Context.MODE_PRIVATE)
  }

  var verseReminderEnabled by remember {
    mutableStateOf(prefs.getBoolean(NotificationHelper.PREF_DAILY_VERSE, true))
  }
  var noticesEnabled by remember {
    mutableStateOf(prefs.getBoolean(NotificationHelper.PREF_NOTICES_ALERTS, true))
  }
  var pastorCareEnabled by remember {
    mutableStateOf(NotificationHelper.isPastorCareAlertsEnabled(context))
  }
  var pastorPrayersEnabled by remember {
    mutableStateOf(NotificationHelper.isPastorPrayerAlertsEnabled(context))
  }
  var pastorApprovalsEnabled by remember {
    mutableStateOf(NotificationHelper.isPastorApprovalAlertsEnabled(context))
  }
  var weeklyBirthdaysEnabled by remember {
    mutableStateOf(NotificationHelper.isPastorWeeklyBirthdaysEnabled(context))
  }
  var adminSecurityEnabled by remember {
    mutableStateOf(NotificationHelper.isAdminSecurityAlertsEnabled(context))
  }
  var adminApprovalsEnabled by remember {
    mutableStateOf(NotificationHelper.isAdminApprovalAlertsEnabled(context))
  }
  var hasPermission by remember {
    mutableStateOf(NotificationHelper.hasNotificationPermission(context))
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasPermission = granted || NotificationHelper.hasNotificationPermission(context)
    if (granted) {
      DailyVerseAlarmScheduler.syncSchedule(context)
      NotificationHelper.syncFcmSubscriptions(
        context = context,
        churchId = churchId,
        role = userRole,
        noticesEnabled = noticesEnabled,
        dailyVerseEnabled = verseReminderEnabled
      )
      Toast.makeText(context, "Notifications enabled", Toast.LENGTH_SHORT).show()
    } else {
      Toast.makeText(context, "Enable notifications in system settings to receive alerts", Toast.LENGTH_LONG).show()
    }
  }

  fun updateExclusivePref(key: String, enabled: Boolean) {
    NotificationHelper.setPreference(context, key, enabled)
    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !NotificationHelper.hasNotificationPermission(context)
    ) {
      notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    NotificationHelper.syncFcmSubscriptions(
      context = context,
      churchId = churchId,
      role = userRole,
      noticesEnabled = noticesEnabled,
      dailyVerseEnabled = verseReminderEnabled
    )
  }

  val sourceBadgeText = when (todayVerseSource) {
    DailyVerseSource.PASTOR_PINNED_TODAY -> stringResource(id = R.string.verse_badge_pinned)
    DailyVerseSource.AUTO_DAILY -> stringResource(id = R.string.verse_badge_auto)
    DailyVerseSource.PASTOR_CUSTOM -> stringResource(id = R.string.verse_badge_pastor)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = SurfaceWhite,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = SoftBlueContainer
        ) {
          Icon(
            imageVector = if (userRole == UserRole.SUPER_ADMIN) {
              Icons.Default.AdminPanelSettings
            } else {
              Icons.Default.NotificationsActive
            },
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier
              .padding(8.dp)
              .size(20.dp)
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = when (userRole) {
              UserRole.PASTOR -> stringResource(id = R.string.pastor_exclusive_alerts_title)
              UserRole.SUPER_ADMIN -> stringResource(id = R.string.admin_exclusive_alerts_title)
              UserRole.BELIEVER -> stringResource(id = R.string.notification_center_title)
            },
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          Text(
            text = when (userRole) {
              UserRole.PASTOR -> stringResource(id = R.string.pastor_exclusive_alerts_subtitle)
              UserRole.SUPER_ADMIN -> stringResource(id = R.string.admin_exclusive_alerts_subtitle)
              UserRole.BELIEVER -> stringResource(id = R.string.notification_center_subtitle)
            },
            style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Exclusive Pastor / Admin Actionable Alerts Feed
        if ((userRole == UserRole.PASTOR || userRole == UserRole.SUPER_ADMIN) && roleAlerts.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = if (userRole == UserRole.PASTOR) {
                if (isTamil) "போதகர் உடனடி எச்சரிக்கைகள்" else "Priority Pastoral Care & Ministry Alerts"
              } else {
                if (isTamil) "நிர்வாக உடனடி எச்சரிக்கைகள்" else "Priority Admin Governance Alerts"
              },
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = ClassicChurchBlue
              )
            )
            roleAlerts.forEach { alert ->
              RoleAlertHighlightItem(
                alert = alert,
                onClick = {
                  onDismiss()
                  onAlertAction?.invoke(alert.actionKey)
                }
              )
            }
          }
          HorizontalDivider(color = SoftBlueBorder)
        }

        // Today's Daily Verse Preview
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = SoftBlueContainer,
          border = BorderStroke(1.dp, SoftBlueBorder),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("notif_center_daily_verse_card")
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.AutoStories,
                  contentDescription = null,
                  tint = ClassicChurchBlue,
                  modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = todayVerse.bookReference,
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = ClassicChurchBlue
                  )
                )
              }
              Surface(shape = RoundedCornerShape(6.dp), color = SurfaceWhite) {
                Text(
                  text = sourceBadgeText,
                  style = MaterialTheme.typography.labelSmall.copy(
                    color = ClassicChurchBlue,
                    fontWeight = FontWeight.Bold
                  ),
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = if (isTamil) todayVerse.textTamil.ifBlank { todayVerse.textEnglish } else todayVerse.textEnglish,
              style = MaterialTheme.typography.bodySmall.copy(
                fontStyle = FontStyle.Italic,
                color = TextDeepNavy,
                lineHeight = 19.sp
              )
            )
          }
        }

        if (!highlightNote.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = SuccessGreenContainer,
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = highlightNote,
              style = MaterialTheme.typography.labelMedium.copy(
                color = SuccessGreen,
                fontWeight = FontWeight.SemiBold
              ),
              modifier = Modifier.padding(10.dp)
            )
          }
        }

        // Recent Church Notices
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Campaign,
              contentDescription = null,
              tint = ClassicChurchBlue,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(id = R.string.announcements_title),
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = TextDeepNavy
              )
            )
          }
          if (announcements.isEmpty()) {
            Text(
              text = "No recent church bulletins yet.",
              style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
            )
          } else {
            announcements.take(3).forEach { ann ->
              val title = if (isTamil && ann.titleTamil.isNotBlank()) ann.titleTamil else ann.titleEnglish
              val body = if (isTamil && ann.bodyTamil.isNotBlank()) ann.bodyTamil else ann.bodyEnglish
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = SurfaceWhite,
                border = BorderStroke(1.dp, SoftBlueBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = title,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = TextDeepNavy
                      ),
                      modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = ann.publishDate,
                      style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
                    )
                  }
                  if (body.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = body,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
                    )
                  }
                }
              }
            }
          }
        }

        HorizontalDivider(color = SoftBlueBorder)

        // Role-Exclusive Notification Controls inside Dialog
        if (userRole == UserRole.PASTOR) {
          Text(
            text = if (isTamil) "போதகர் பிரத்யேக அறிவிப்பு கட்டுப்பாடுகள்" else "Exclusive Pastor Alert Controls",
            style = MaterialTheme.typography.labelMedium.copy(
              fontWeight = FontWeight.Bold,
              color = ClassicChurchBlue
            )
          )
          RoleNotifToggleRow(
            icon = Icons.Default.Favorite,
            title = if (isTamil) "போதகர் பராமரிப்பு எச்சரிக்கைகள்" else "Pastoral Care Alerts",
            subtitle = if (isTamil) "மருத்துவமனை, இல்ல ஆசீர்வாதம் & சந்திப்புகள்" else "Hospital visits, home blessings & care follow-ups",
            checked = pastorCareEnabled,
            testTag = "notif_center_pastor_care_switch",
            onCheckedChange = {
              pastorCareEnabled = it
              updateExclusivePref(NotificationHelper.PREF_PASTOR_CARE_ALERTS, it)
            }
          )
          RoleNotifToggleRow(
            icon = Icons.Default.VolunteerActivism,
            title = if (isTamil) "புதிய ஜெப விண்ணப்பங்கள்" else "New Prayer Requests",
            subtitle = if (isTamil) "விசுவாசிகள் அனுப்பும் உடனடி ஜெபக் கோரிக்கைகள்" else "Instant alert for submitted believer prayers",
            checked = pastorPrayersEnabled,
            testTag = "notif_center_pastor_prayer_switch",
            onCheckedChange = {
              pastorPrayersEnabled = it
              updateExclusivePref(NotificationHelper.PREF_PASTOR_PRAYER_ALERTS, it)
            }
          )
          RoleNotifToggleRow(
            icon = Icons.Default.HowToReg,
            title = if (isTamil) "உறுப்பினர் ஒப்புதல் எச்சரிக்கைகள்" else "Member Approval Alerts",
            subtitle = if (isTamil) "புதிய உறுப்பினர் விண்ணப்பங்கள்" else "New membership applications awaiting review",
            checked = pastorApprovalsEnabled,
            testTag = "notif_center_pastor_approval_switch",
            onCheckedChange = {
              pastorApprovalsEnabled = it
              updateExclusivePref(NotificationHelper.PREF_PASTOR_APPROVAL_ALERTS, it)
            }
          )
          RoleNotifToggleRow(
            icon = Icons.Default.Cake,
            title = if (isTamil) "வாராந்திர பிறந்தநாள் நினைவூட்டல்" else "Weekly 7-Day Birthdays",
            subtitle = if (isTamil) "அடுத்த 7 நாட்கள் சபை பிறந்தநாள்கள்" else "Upcoming 7-day church celebrations",
            checked = weeklyBirthdaysEnabled,
            testTag = "notif_center_pastor_weekly_bday_switch",
            onCheckedChange = {
              weeklyBirthdaysEnabled = it
              updateExclusivePref(NotificationHelper.PREF_PASTOR_WEEKLY_BIRTHDAYS, it)
            }
          )
          HorizontalDivider(color = SoftBlueBorder)
        } else if (userRole == UserRole.SUPER_ADMIN) {
          Text(
            text = if (isTamil) "சூப்பர் அட்மின் பிரத்யேக அறிவிப்புகள்" else "Exclusive Admin Alert Controls",
            style = MaterialTheme.typography.labelMedium.copy(
              fontWeight = FontWeight.Bold,
              color = ClassicChurchBlue
            )
          )
          RoleNotifToggleRow(
            icon = Icons.Default.Security,
            title = if (isTamil) "பாதுகாப்பு & தணிக்கை எச்சரிக்கைகள்" else "Security & Audit Alerts",
            subtitle = if (isTamil) "பங்கு மாற்றங்கள் & போதகர் அழைப்புகள்" else "Role changes, pastor invites & governance logs",
            checked = adminSecurityEnabled,
            testTag = "notif_center_admin_security_switch",
            onCheckedChange = {
              adminSecurityEnabled = it
              updateExclusivePref(NotificationHelper.PREF_ADMIN_SECURITY_ALERTS, it)
            }
          )
          RoleNotifToggleRow(
            icon = Icons.Default.HowToReg,
            title = if (isTamil) "கணக்கு ஒப்புதல் எச்சரிக்கைகள்" else "Account Approval Alerts",
            subtitle = if (isTamil) "புதிய சபை உறுப்பினர் விண்ணப்பங்கள்" else "Pending account & membership applications",
            checked = adminApprovalsEnabled,
            testTag = "notif_center_admin_approval_switch",
            onCheckedChange = {
              adminApprovalsEnabled = it
              updateExclusivePref(NotificationHelper.PREF_ADMIN_APPROVAL_ALERTS, it)
            }
          )
          RoleNotifToggleRow(
            icon = Icons.Default.Cake,
            title = if (isTamil) "வாராந்திர பிறந்தநாள் நினைவூட்டல்" else "Weekly 7-Day Birthdays",
            subtitle = if (isTamil) "அடுத்த 7 நாட்கள் சபை பிறந்தநாள்கள்" else "Upcoming 7-day church celebrations",
            checked = weeklyBirthdaysEnabled,
            testTag = "notif_center_admin_weekly_bday_switch",
            onCheckedChange = {
              weeklyBirthdaysEnabled = it
              updateExclusivePref(NotificationHelper.PREF_PASTOR_WEEKLY_BIRTHDAYS, it)
            }
          )
          HorizontalDivider(color = SoftBlueBorder)
        }

        // Standard Church Preferences
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(id = R.string.daily_bible_verse_setting),
              style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.SemiBold,
                color = TextDeepNavy
              )
            )
            Text(
              text = stringResource(id = R.string.daily_verse_time_hint),
              style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
            )
          }
          Switch(
            checked = verseReminderEnabled,
            onCheckedChange = { enabled ->
              verseReminderEnabled = enabled
              prefs.edit().putBoolean(NotificationHelper.PREF_DAILY_VERSE, enabled).apply()
              if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !NotificationHelper.hasNotificationPermission(context)
              ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              }
              DailyVerseAlarmScheduler.syncSchedule(context)
              NotificationHelper.syncFcmSubscriptions(
                context = context,
                churchId = churchId,
                role = userRole,
                noticesEnabled = noticesEnabled,
                dailyVerseEnabled = enabled
              )
            },
            colors = SwitchDefaults.colors(
              checkedThumbColor = TextWhite,
              checkedTrackColor = ClassicChurchBlue
            ),
            modifier = Modifier.testTag("notif_center_daily_verse_switch")
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(id = R.string.notices_alerts_setting),
              style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.SemiBold,
                color = TextDeepNavy
              )
            )
            Text(
              text = stringResource(id = R.string.notices_alerts_hint),
              style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
            )
          }
          Switch(
            checked = noticesEnabled,
            onCheckedChange = { enabled ->
              noticesEnabled = enabled
              prefs.edit().putBoolean(NotificationHelper.PREF_NOTICES_ALERTS, enabled).apply()
              if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !NotificationHelper.hasNotificationPermission(context)
              ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              }
              NotificationHelper.syncFcmSubscriptions(
                context = context,
                churchId = churchId,
                role = userRole,
                noticesEnabled = enabled,
                dailyVerseEnabled = verseReminderEnabled
              )
            },
            colors = SwitchDefaults.colors(
              checkedThumbColor = TextWhite,
              checkedTrackColor = ClassicChurchBlue
            ),
            modifier = Modifier.testTag("notif_center_notices_switch")
          )
        }

        if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          OutlinedButton(
            onClick = {
              notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, SoftBlueBorder),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("notif_center_permission_button")
          ) {
            Text(
              text = "Allow Notifications",
              color = ClassicChurchBlue,
              fontWeight = FontWeight.Bold,
              style = MaterialTheme.typography.labelMedium
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(
          containerColor = ClassicChurchBlue,
          contentColor = TextWhite
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("notif_center_close_button")
      ) {
        Text("Done", color = TextWhite, fontWeight = FontWeight.Bold)
      }
    }
  )
}
