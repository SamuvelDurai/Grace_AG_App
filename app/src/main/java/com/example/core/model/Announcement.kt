package com.example.core.model

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties

enum class AnnouncementCategory {
  SUNDAY_SERVICE,
  FASTING_PRAYER,
  YOUTH_MEETING,
  WOMENS_FELLOWSHIP,
  MENS_FELLOWSHIP,
  CHILDRENS_MINISTRY,
  SPECIAL_EVENT,
  GENERAL_NOTICE,
  EMERGENCY_NOTICE;

  companion object {
    fun fromStringOrDefault(raw: String?): AnnouncementCategory {
      val clean = raw?.trim()?.uppercase().orEmpty()
      if (clean.isEmpty()) return GENERAL_NOTICE
      entries.firstOrNull { it.name == clean }?.let { return it }
      return when (clean) {
        "GENERAL" -> GENERAL_NOTICE
        "EMERGENCY", "URGENT" -> EMERGENCY_NOTICE
        "SPECIAL_MEETING", "SPECIAL" -> SPECIAL_EVENT
        "YOUTH_FELLOWSHIP", "YOUTH" -> YOUTH_MEETING
        else -> GENERAL_NOTICE
      }
    }
  }
}

@Keep
@IgnoreExtraProperties
data class Announcement(
  val announcementId: String = "",
  val churchId: String = "church_main",
  val titleEnglish: String = "",
  val titleTamil: String = "",
  val bodyEnglish: String = "",
  val bodyTamil: String = "",
  val category: AnnouncementCategory = AnnouncementCategory.GENERAL_NOTICE,
  val publishDate: String = "",
  val expiryDate: String = "",
  val isEmergency: Boolean = false,
  val authorName: String = "Pastor Office",
  val targetGroup: String = "ALL", // ALL, YOUTH, WOMEN, MEN
  val imageUrl: String = "",
  val createdAtMillis: Long = 0L
)
