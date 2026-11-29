package com.example.core.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class ChurchMessagingService : FirebaseMessagingService() {

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    NotificationHelper.saveFcmToken(applicationContext, token)
  }

  override fun onMessageReceived(message: RemoteMessage) {
    super.onMessageReceived(message)
    val data = message.data
    val type = data["type"].orEmpty().lowercase()

    val isAllowed = when (type) {
      "daily_verse" -> NotificationHelper.isDailyVerseEnabled(applicationContext)
      "pastoral_care" -> NotificationHelper.isPastorCareAlertsEnabled(applicationContext)
      "prayer_request" -> NotificationHelper.isPastorPrayerAlertsEnabled(applicationContext)
      "membership_approval" -> NotificationHelper.isPastorApprovalAlertsEnabled(applicationContext) ||
        NotificationHelper.isAdminApprovalAlertsEnabled(applicationContext)
      "admin_security" -> NotificationHelper.isAdminSecurityAlertsEnabled(applicationContext)
      "admin_approval" -> NotificationHelper.isAdminApprovalAlertsEnabled(applicationContext)
      "admin_update" -> NotificationHelper.isAdminUpdateRemindersEnabled(applicationContext)
      "weekly_birthdays" -> NotificationHelper.isPastorWeeklyBirthdaysEnabled(applicationContext)
      else -> NotificationHelper.isNoticesEnabled(applicationContext)
    }
    if (!isAllowed) {
      return
    }

    val title = message.notification?.title
      ?: data["title"]
      ?: getString(com.example.R.string.app_name)
    val body = message.notification?.body
      ?: data["body"]
      ?: return

    val channelId = when (type) {
      "daily_verse" -> NotificationHelper.CHANNEL_DAILY_VERSE
      "account", "receipt" -> NotificationHelper.CHANNEL_ACCOUNT
      "birthday", "weekly_birthdays" -> NotificationHelper.CHANNEL_BIRTHDAYS
      "pastoral_care", "prayer_request", "membership_approval" -> NotificationHelper.CHANNEL_PASTORAL_CARE
      "admin_security", "admin_approval", "admin_update" -> NotificationHelper.CHANNEL_ADMIN_GOVERNANCE
      else -> NotificationHelper.CHANNEL_NOTICES
    }

    NotificationHelper.showNotification(
      context = applicationContext,
      channelId = channelId,
      notificationId = (message.messageId ?: "${title}_$body").hashCode(),
      title = title,
      body = body
    )
  }
}
