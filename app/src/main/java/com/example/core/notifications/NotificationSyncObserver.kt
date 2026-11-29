package com.example.core.notifications

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.core.localization.LanguageManager
import com.example.core.model.CelebrationType
import com.example.core.model.DailyVerseConfig
import com.example.core.model.PastoralCareStatus
import com.example.core.model.PastoralCareType
import com.example.core.model.PaymentTransactionStatus
import com.example.core.model.SubscriptionStatus
import com.example.core.model.UserProfile
import com.example.core.model.UserRole
import com.example.data.admin.ChurchAdminRepository
import com.example.data.announcement.AnnouncementRepository
import com.example.data.content.BibleContentRepository
import com.example.data.finance.FinanceRepository
import com.example.data.member.MemberRepository
import com.example.data.pastoralcare.CelebrationRepository
import com.example.data.pastoralcare.PastoralCareRepository
import com.example.data.prayer.PrayerRepository

@Composable
fun NotificationSyncObserver(
  userProfile: UserProfile,
  currentLanguage: String,
  announcementRepository: AnnouncementRepository,
  financeRepository: FinanceRepository,
  bibleContentRepository: BibleContentRepository,
  celebrationRepository: CelebrationRepository? = null,
  pastoralCareRepository: PastoralCareRepository? = null,
  prayerRepository: PrayerRepository? = null,
  memberRepository: MemberRepository? = null,
  churchAdminRepository: ChurchAdminRepository? = null
) {
  val context = LocalContext.current
  val churchId = userProfile.churchId.ifBlank { "church_main" }
  val isTamil = currentLanguage == LanguageManager.LANG_TAMIL

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    if (granted) {
      DailyVerseAlarmScheduler.syncSchedule(context)
      NotificationHelper.syncFcmSubscriptions(
        context = context,
        churchId = churchId,
        role = userProfile.userRole
      )
    }
  }

  LaunchedEffect(userProfile.uid, churchId, userProfile.role) {
    NotificationHelper.ensureChannels(context)
    DailyVerseAlarmScheduler.syncSchedule(context)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !NotificationHelper.hasNotificationPermission(context)
    ) {
      val prefs = context.applicationContext.getSharedPreferences(NotificationHelper.PREFS_NAME, Context.MODE_PRIVATE)
      if (!prefs.getBoolean(NotificationHelper.PREF_NOTIF_PROMPTED, false)) {
        prefs.edit().putBoolean(NotificationHelper.PREF_NOTIF_PROMPTED, true).apply()
        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    } else {
      NotificationHelper.syncFcmSubscriptions(
        context = context,
        churchId = churchId,
        role = userProfile.userRole
      )
    }
  }

  // Keep daily verse offline cache fresh for the 6:00 AM AlarmReceiver
  val verses by bibleContentRepository.observeDailyVerses(churchId).collectAsState(initial = emptyList())
  val dailyConfig by bibleContentRepository.observeDailyVerseConfig(churchId)
    .collectAsState(initial = DailyVerseConfig(churchId = churchId))
  LaunchedEffect(verses, dailyConfig) {
    NotificationHelper.cacheDailyVerseSnapshot(context, verses, dailyConfig)
  }

  // Church Family Birthdays (ALL members get today's birthday alerts; Pastors & Super Admins also get 7-day weekly reminders)
  if (celebrationRepository != null) {
    val celebrations by celebrationRepository.observeChurchCelebrations(churchId).collectAsState(initial = emptyList())
    LaunchedEffect(celebrations, userProfile.role, isTamil) {
      if (celebrations.isEmpty()) return@LaunchedEffect
      val todayKey = BibleContentRepository.todayDateKey()

      if (NotificationHelper.isNoticesEnabled(context)) {
        val todayCelebrations = celebrations.filter { it.isToday() }
        todayCelebrations.take(4).forEach { cel ->
          val isAnniv = cel.celebrationType == CelebrationType.WEDDING_ANNIVERSARY
          val title = if (isAnniv) {
            if (isTamil) "💍 திருமண நாள் வாழ்த்துக்கள் ${cel.memberName}!" else "💍 Happy Anniversary ${cel.memberName}!"
          } else {
            if (isTamil) "🎂 பிறந்தநாள் வாழ்த்துக்கள் ${cel.memberName}!" else "🎂 Happy Birthday ${cel.memberName}!"
          }
          val body = if (isAnniv) {
            if (isTamil) {
              "GRACE AG சபைக் குடும்பத்தின் திருமண நாள் வாழ்த்துக்கள் — ${cel.memberName}! வாழ்த்து அனுப்ப தட்டவும்."
            } else {
              "Anniversary wishes from GRACE AG Church Family to ${cel.memberName}! Tap to send your blessing."
            }
          } else {
            if (isTamil) {
              "GRACE AG சபைக் குடும்பத்தின் பிறந்தநாள் வாழ்த்துக்கள் — ${cel.memberName}! வாழ்த்து அனுப்ப தட்டவும்."
            } else {
              "Birthday wishes from GRACE AG Church Family to ${cel.memberName}! Tap to send your blessing."
            }
          }
          NotificationHelper.notifyIfNew(
            context = context,
            dedupeKey = "bday_${todayKey}_${cel.celebrationId}",
            channelId = NotificationHelper.CHANNEL_BIRTHDAYS,
            title = title,
            body = body
          )
        }
      }

      if ((userProfile.userRole == UserRole.PASTOR || userProfile.userRole == UserRole.SUPER_ADMIN) &&
        NotificationHelper.isPastorWeeklyBirthdaysEnabled(context)
      ) {
        val upcomingWeek = celebrations.filter { it.isWithinNextWeek() }
        if (upcomingWeek.isNotEmpty()) {
          val summaryList = upcomingWeek.take(5).joinToString(" • ") { item ->
            val whenText = when (item.daysUntil()) {
              0 -> if (isTamil) "இன்று" else "Today"
              1 -> if (isTamil) "நாளை" else "Tomorrow"
              else -> item.displayDate
            }
            "${item.memberName} ($whenText)"
          }
          NotificationHelper.notifyIfNew(
            context = context,
            dedupeKey = "weekly_bday_${todayKey}_${upcomingWeek.size}",
            channelId = NotificationHelper.CHANNEL_BIRTHDAYS,
            title = if (isTamil) {
              "🗓️ இந்த வார சபை பிறந்தநாள்கள் (${upcomingWeek.size})"
            } else {
              "🗓️ This Week's Church Birthdays (${upcomingWeek.size})"
            },
            body = summaryList
          )
        }
      }
    }
  }

  // EXCLUSIVE PASTOR NOTIFICATIONS: Pastoral Care Visits, Believer Prayer Requests & Pending Member Approvals
  if (userProfile.userRole == UserRole.PASTOR) {
    if (pastoralCareRepository != null) {
      val todayCareAlerts by pastoralCareRepository.observeTodayAlerts(churchId).collectAsState(initial = emptyList())
      LaunchedEffect(todayCareAlerts, isTamil) {
        if (!NotificationHelper.isPastorCareAlertsEnabled(context)) return@LaunchedEffect
        val pendingCare = todayCareAlerts.filter { it.status == PastoralCareStatus.PENDING }
        if (pendingCare.isEmpty()) return@LaunchedEffect
        val todayKey = BibleContentRepository.todayDateKey()

        // Highlight urgent pastoral care visits individually (Hospital, Home Blessing, Bereavement)
        pendingCare.filter {
          it.careType == PastoralCareType.HOSPITAL_VISIT ||
            it.careType == PastoralCareType.HOME_BLESSING ||
            it.careType == PastoralCareType.BEREAVEMENT_CARE
        }.take(3).forEach { alert ->
          val typeLabel = when (alert.careType) {
            PastoralCareType.HOSPITAL_VISIT -> if (isTamil) "மருத்துவமனை சந்திப்பு" else "Hospital Visit"
            PastoralCareType.HOME_BLESSING -> if (isTamil) "இல்ல ஆசீர்வாதம்" else "Home Dedication"
            PastoralCareType.BEREAVEMENT_CARE -> if (isTamil) "துயர ஆறுதல்" else "Bereavement Comfort"
            else -> if (isTamil) "போதகர் பராமரிப்பு" else "Pastoral Care"
          }
          NotificationHelper.notifyIfNew(
            context = context,
            dedupeKey = "pastor_care_${todayKey}_${alert.alertId}",
            channelId = NotificationHelper.CHANNEL_PASTORAL_CARE,
            title = if (isTamil) "🙏 போதகர் பராமரிப்பு: $typeLabel" else "🙏 Pastoral Care Alert: $typeLabel",
            body = "${alert.memberName}${if (alert.locationDetails.isNotBlank()) " • ${alert.locationDetails}" else ""}"
          )
        }

        // Daily summary badge if multiple care items exist today
        val summaryNames = pendingCare.take(3).joinToString(", ") { it.memberName }
        NotificationHelper.notifyIfNew(
          context = context,
          dedupeKey = "pastor_care_summary_${todayKey}_${pendingCare.size}",
          channelId = NotificationHelper.CHANNEL_PASTORAL_CARE,
          title = if (isTamil) {
            "📋 இன்றைய போதகர் பராமரிப்பு (${pendingCare.size})"
          } else {
            "📋 Today's Pastoral Care Alerts (${pendingCare.size})"
          },
          body = summaryNames
        )
      }
    }

    if (prayerRepository != null) {
      val prayers by prayerRepository.observeAllPrayerRequests(churchId).collectAsState(initial = emptyList())
      var seededPrayers by remember(userProfile.uid) { mutableStateOf(false) }
      var knownPrayerIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }
      LaunchedEffect(prayers, isTamil) {
        val currentIds = prayers.map { it.requestId }.filter { it.isNotBlank() }.toSet()
        if (!seededPrayers) {
          knownPrayerIds = currentIds
          seededPrayers = true
        } else {
          val newPrayers = prayers.filter { it.requestId.isNotBlank() && !knownPrayerIds.contains(it.requestId) }
          knownPrayerIds = knownPrayerIds + currentIds
          if (NotificationHelper.isPastorPrayerAlertsEnabled(context)) {
            newPrayers.take(2).forEach { prayer ->
              NotificationHelper.notifyIfNew(
                context = context,
                dedupeKey = "pastor_prayer_${prayer.requestId}",
                channelId = NotificationHelper.CHANNEL_PASTORAL_CARE,
                title = if (isTamil) "🕊️ புதிய ஜெப விண்ணப்பம்: ${prayer.requesterName}" else "🕊️ New Prayer Request: ${prayer.requesterName}",
                body = prayer.title.ifBlank { prayer.description }
              )
            }
          }
        }
      }
    }

    if (memberRepository != null) {
      val pendingApps by memberRepository.observePendingApplications(churchId).collectAsState(initial = emptyList())
      var seededApps by remember(userProfile.uid) { mutableStateOf(false) }
      var knownAppIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }
      LaunchedEffect(pendingApps, isTamil) {
        val currentIds = pendingApps.map { it.applicationId.ifBlank { it.uid } }.filter { it.isNotBlank() }.toSet()
        if (!seededApps) {
          knownAppIds = currentIds
          seededApps = true
        } else {
          val newApps = pendingApps.filter {
            val id = it.applicationId.ifBlank { it.uid }
            id.isNotBlank() && !knownAppIds.contains(id)
          }
          knownAppIds = knownAppIds + currentIds
          if (NotificationHelper.isPastorApprovalAlertsEnabled(context)) {
            newApps.take(2).forEach { app ->
              val id = app.applicationId.ifBlank { app.uid }
              NotificationHelper.notifyIfNew(
                context = context,
                dedupeKey = "pastor_app_$id",
                channelId = NotificationHelper.CHANNEL_PASTORAL_CARE,
                title = if (isTamil) "👤 புதிய உறுப்பினர் விண்ணப்பம்" else "👤 New Member Application",
                body = if (isTamil) "${app.fullName} ஒப்புதலுக்காக காத்திருக்கிறார்" else "${app.fullName} is waiting for pastoral approval"
              )
            }
          }
        }
      }
    }
  }

  // EXCLUSIVE SUPER ADMIN NOTIFICATIONS: Account Approvals & Security Audit Logs
  if (userProfile.userRole == UserRole.SUPER_ADMIN) {
    if (memberRepository != null) {
      val pendingApps by memberRepository.observePendingApplications(churchId).collectAsState(initial = emptyList())
      var seededAdminApps by remember(userProfile.uid) { mutableStateOf(false) }
      var knownAdminAppIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }
      LaunchedEffect(pendingApps, isTamil) {
        val currentIds = pendingApps.map { it.applicationId.ifBlank { it.uid } }.filter { it.isNotBlank() }.toSet()
        if (!seededAdminApps) {
          knownAdminAppIds = currentIds
          seededAdminApps = true
        } else {
          val newApps = pendingApps.filter {
            val id = it.applicationId.ifBlank { it.uid }
            id.isNotBlank() && !knownAdminAppIds.contains(id)
          }
          knownAdminAppIds = knownAdminAppIds + currentIds
          if (NotificationHelper.isAdminApprovalAlertsEnabled(context)) {
            newApps.take(2).forEach { app ->
              val id = app.applicationId.ifBlank { app.uid }
              NotificationHelper.notifyIfNew(
                context = context,
                dedupeKey = "admin_app_$id",
                channelId = NotificationHelper.CHANNEL_ADMIN_GOVERNANCE,
                title = if (isTamil) "🛡️ கணக்கு ஒப்புதல் தேவை" else "🛡️ Account Approval Pending",
                body = if (isTamil) "${app.fullName} உறுப்பினர் விண்ணப்பத்தை சமர்ப்பித்தார்" else "${app.fullName} submitted a membership application"
              )
            }
          }
        }
      }
    }

    if (churchAdminRepository != null) {
      val auditLogs by churchAdminRepository.observeAuditLogs(churchId).collectAsState(initial = emptyList())
      var seededAudit by remember(userProfile.uid) { mutableStateOf(false) }
      var knownAuditIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }
      LaunchedEffect(auditLogs, isTamil) {
        val currentIds = auditLogs.map { it.logId }.filter { it.isNotBlank() }.toSet()
        if (!seededAudit) {
          knownAuditIds = currentIds
          seededAudit = true
        } else {
          val newLogs = auditLogs.filter { it.logId.isNotBlank() && !knownAuditIds.contains(it.logId) }
          knownAuditIds = knownAuditIds + currentIds
          if (NotificationHelper.isAdminSecurityAlertsEnabled(context)) {
            newLogs.take(2).forEach { log ->
              NotificationHelper.notifyIfNew(
                context = context,
                dedupeKey = "admin_audit_${log.logId}",
                channelId = NotificationHelper.CHANNEL_ADMIN_GOVERNANCE,
                title = if (isTamil) "🔐 நிர்வாக பாதுகாப்பு நிகழ்வு" else "🔐 Admin Governance Event",
                body = "${log.actorName}: ${log.action}${if (log.timestampText.isNotBlank()) " (${log.timestampText})" else ""}"
              )
            }
          }
        }
      }
    }
  }

  // Notify on newly added Announcements (suppressing startup historical announcements)
  val announcements by announcementRepository.observeAnnouncements(churchId).collectAsState(initial = emptyList())
  var seededAnn by remember(userProfile.uid) { mutableStateOf(false) }
  var knownAnnIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }

  LaunchedEffect(announcements) {
    val currentIds = announcements.map { it.announcementId }.filter { it.isNotBlank() }.toSet()
    if (!seededAnn) {
      knownAnnIds = currentIds
      seededAnn = true
    } else {
      val newItems = announcements.filter { it.announcementId.isNotBlank() && !knownAnnIds.contains(it.announcementId) }
      knownAnnIds = knownAnnIds + currentIds
      if (NotificationHelper.isNoticesEnabled(context)) {
        newItems.take(2).forEach { ann ->
          val title = if (isTamil) ann.titleTamil.ifBlank { ann.titleEnglish } else ann.titleEnglish
          val body = if (isTamil) ann.bodyTamil.ifBlank { ann.bodyEnglish } else ann.bodyEnglish
          NotificationHelper.notifyIfNew(
            context = context,
            dedupeKey = "ann_${ann.announcementId}",
            channelId = NotificationHelper.CHANNEL_NOTICES,
            title = if (isTamil) "புதிய சபை அறிவிப்பு: $title" else "Church Notice: $title",
            body = body.ifBlank { title }
          )
        }
      }
    }
  }

  // Notify Believers when their offering or monthly subscription receipt is verified
  if (userProfile.userRole == UserRole.BELIEVER) {
    val offerings by financeRepository.observeUserOfferings(userProfile.uid).collectAsState(initial = emptyList())
    var seededOfferings by remember(userProfile.uid) { mutableStateOf(false) }
    var knownSuccessOfferingIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(offerings) {
      val successOfferings = offerings.filter { it.status == PaymentTransactionStatus.SUCCESS }
      val currentIds = successOfferings.map { it.transactionId }.toSet()
      if (!seededOfferings) {
        knownSuccessOfferingIds = currentIds
        seededOfferings = true
      } else {
        val newlyVerified = successOfferings.filter { !knownSuccessOfferingIds.contains(it.transactionId) }
        knownSuccessOfferingIds = knownSuccessOfferingIds + currentIds
        if (NotificationHelper.isNoticesEnabled(context)) {
          newlyVerified.forEach { tx ->
            NotificationHelper.notifyIfNew(
              context = context,
              dedupeKey = "off_${tx.transactionId}_${tx.receiptNumber}",
              channelId = NotificationHelper.CHANNEL_ACCOUNT,
              title = if (isTamil) "காணிக்கை ரசீது உறுதிசெய்யப்பட்டது" else "Offering Receipt Verified",
              body = "₹${tx.amount.toInt()} • ${tx.receiptNumber}"
            )
          }
        }
      }
    }

    val subs by financeRepository.observeUserSubscriptions(userProfile.uid, userProfile.effectiveFamilyId())
      .collectAsState(initial = emptyList())
    var seededSubs by remember(userProfile.uid) { mutableStateOf(false) }
    var knownPaidSubIds by remember(userProfile.uid) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(subs) {
      val paidSubs = subs.filter { it.status == SubscriptionStatus.PAID }
      val currentIds = paidSubs.map { it.subscriptionId }.toSet()
      if (!seededSubs) {
        knownPaidSubIds = currentIds
        seededSubs = true
      } else {
        val newlyPaid = paidSubs.filter { !knownPaidSubIds.contains(it.subscriptionId) }
        knownPaidSubIds = knownPaidSubIds + currentIds
        if (NotificationHelper.isNoticesEnabled(context)) {
          newlyPaid.forEach { sub ->
            NotificationHelper.notifyIfNew(
              context = context,
              dedupeKey = "sub_${sub.subscriptionId}_${sub.receiptNumber}",
              channelId = NotificationHelper.CHANNEL_ACCOUNT,
              title = if (isTamil) "மாதாந்திர சந்தா ரசீது" else "Monthly Subscription Verified",
              body = "${sub.monthYear} • ${sub.receiptNumber}"
            )
          }
        }
      }
    }
  }
}
