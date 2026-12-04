package com.example.data.announcement

import android.content.Context
import com.example.core.model.Announcement
import com.example.core.model.AnnouncementCategory
import com.example.core.util.AttachmentMediaHelper
import com.example.core.util.FirestoreProvider
import com.example.core.util.OperationType
import com.example.core.util.handleFirestoreError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AnnouncementRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(FirestoreProvider.getInstance(context))

  private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

  private val defaultAnnouncements = mutableListOf(
    Announcement(
      announcementId = "ann_1",
      titleEnglish = "Sunday Morning Worship & Lord's Table",
      titleTamil = "ஞாயிறு காலை ஆராதனை மற்றும் திருவிருந்து",
      bodyEnglish = "Divine service commences at 09:00 AM in the sanctuary. Sunday school begins concurrently.",
      bodyTamil = "காலை 09:00 மணிக்கு பிரதான ஆராதனை மற்றும் திருவிருந்து நடைபெறும். அனைவரும் குடும்பமாய் வாருங்கள்.",
      category = AnnouncementCategory.SUNDAY_SERVICE,
      publishDate = "Today",
      authorName = "Senior Pastor",
      targetGroup = "ALL",
      createdAtMillis = System.currentTimeMillis()
    )
  )

  private val _announcementsFlow = MutableStateFlow<List<Announcement>>(defaultAnnouncements.toList())

  private fun todayLabel(): String =
    SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date())

  private fun DocumentSnapshot.toSafeAnnouncement(): Announcement? {
    val id = getString("announcementId")?.takeIf { it.isNotBlank() } ?: id
    val titleEn = getString("titleEnglish").orEmpty()
    val titleTa = getString("titleTamil").orEmpty()
    if (titleEn.isBlank() && titleTa.isBlank()) return null

    val tsMillis = getLong("createdAtMillis")
      ?: getTimestamp("createdAt")?.toDate()?.time
      ?: 0L

    return Announcement(
      announcementId = id,
      churchId = getString("churchId")?.ifBlank { "church_main" } ?: "church_main",
      titleEnglish = titleEn.ifBlank { titleTa },
      titleTamil = titleTa,
      bodyEnglish = getString("bodyEnglish").orEmpty(),
      bodyTamil = getString("bodyTamil").orEmpty(),
      category = AnnouncementCategory.fromStringOrDefault(getString("category")),
      publishDate = getString("publishDate").orEmpty(),
      expiryDate = getString("expiryDate").orEmpty(),
      isEmergency = getBoolean("isEmergency") ?: false,
      authorName = getString("authorName")?.ifBlank { "Pastor Office" } ?: "Pastor Office",
      targetGroup = getString("targetGroup")?.ifBlank { "ALL" } ?: "ALL",
      imageUrl = getString("imageUrl").orEmpty(),
      createdAtMillis = tsMillis
    )
  }

  fun observeAnnouncements(churchId: String = "church_main"): Flow<List<Announcement>> {
    if (auth.currentUser == null) {
      return _announcementsFlow.asStateFlow()
    }

    return db.collection("announcements")
      .whereEqualTo("churchId", churchId)
      .limit(50)
      .snapshots()
      .map { snapshot ->
        snapshot.documents
          .mapNotNull { doc -> runCatching { doc.toSafeAnnouncement() }.getOrNull() }
          .sortedByDescending { it.createdAtMillis }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        handleFirestoreError(error, OperationType.LIST, "announcements")
        emit(emptyList())
      }
  }

  suspend fun publishAnnouncement(
    titleEn: String,
    titleTa: String,
    bodyEn: String,
    bodyTa: String,
    category: AnnouncementCategory,
    author: String,
    churchId: String = "church_main",
    imageUrl: String = ""
  ): Result<Announcement> = runCatching {
    val cleanTitleEn = titleEn.trim().ifBlank { titleTa.trim() }
    require(cleanTitleEn.isNotBlank()) { "Please enter an announcement title." }
    val normalizedImage = AttachmentMediaHelper.normalizeAttachmentImageUrl(imageUrl).getOrThrow()
    val nowMillis = System.currentTimeMillis()
    val newAnn = Announcement(
      announcementId = "ann_${UUID.randomUUID().toString().take(8)}",
      churchId = churchId,
      titleEnglish = cleanTitleEn,
      titleTamil = titleTa.trim().ifBlank { cleanTitleEn },
      bodyEnglish = bodyEn.trim().ifBlank { bodyTa.trim() },
      bodyTamil = bodyTa.trim().ifBlank { bodyEn.trim() },
      category = category,
      publishDate = todayLabel(),
      isEmergency = category == AnnouncementCategory.EMERGENCY_NOTICE,
      authorName = author.trim().ifBlank { "Pastor Office" },
      imageUrl = normalizedImage,
      createdAtMillis = nowMillis
    )
    defaultAnnouncements.add(0, newAnn)
    _announcementsFlow.value = defaultAnnouncements.toList()

    val currentUser = auth.currentUser
    if (currentUser != null) {
      val docRef = db.collection("announcements").document(newAnn.announcementId)
      val payload = hashMapOf<String, Any?>(
        "announcementId" to newAnn.announcementId,
        "churchId" to churchId,
        "titleEnglish" to newAnn.titleEnglish,
        "titleTamil" to newAnn.titleTamil,
        "bodyEnglish" to newAnn.bodyEnglish,
        "bodyTamil" to newAnn.bodyTamil,
        "category" to category.name,
        "publishDate" to newAnn.publishDate,
        "expiryDate" to newAnn.expiryDate,
        "isEmergency" to newAnn.isEmergency,
        "authorName" to newAnn.authorName,
        "targetGroup" to newAnn.targetGroup,
        "imageUrl" to normalizedImage,
        "createdAtMillis" to nowMillis,
        "createdBy" to currentUser.uid,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
      )
      try {
        docRef.set(payload).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        defaultAnnouncements.removeAll { it.announcementId == newAnn.announcementId }
        _announcementsFlow.value = defaultAnnouncements.toList()
        handleFirestoreError(e, OperationType.CREATE, docRef.path)
        throw e
      }
    }
    newAnn
  }

  /**
   * Removes only the attached image from an announcement to reclaim storage while keeping the text intact.
   */
  suspend fun removeAnnouncementImage(announcementId: String): Result<Unit> = runCatching {
    val idx = defaultAnnouncements.indexOfFirst { it.announcementId == announcementId }
    if (idx >= 0) {
      defaultAnnouncements[idx] = defaultAnnouncements[idx].copy(imageUrl = "")
      _announcementsFlow.value = defaultAnnouncements.toList()
    }

    if (auth.currentUser != null) {
      val docRef = db.collection("announcements").document(announcementId)
      try {
        docRef.update(
          mapOf(
            "imageUrl" to "",
            "updatedAt" to FieldValue.serverTimestamp()
          )
        ).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, docRef.path)
        throw e
      }
    }
  }

  /**
   * Clears image attachments from announcements matching the cleanup criteria.
   * When [olderThanDays] <= 0, clears all matching images; otherwise clears images older than [olderThanDays].
   * When [inlineOnly] is true, only clears uploaded Base64 images (preserving zero-storage Drive links).
   */
  suspend fun cleanupAnnouncementImages(
    announcements: List<Announcement>,
    olderThanDays: Int = AttachmentMediaHelper.DEFAULT_CLEANUP_DAYS,
    inlineOnly: Boolean = true
  ): Result<Int> = runCatching {
    val targets = announcements.filter { ann ->
      val hasImg = AttachmentMediaHelper.hasAttachment(ann.imageUrl)
      val matchesType = if (inlineOnly) AttachmentMediaHelper.isInlineUploadedImage(ann.imageUrl) else hasImg
      val matchesAge = olderThanDays <= 0 || AttachmentMediaHelper.isOlderThanDays(ann.createdAtMillis, olderThanDays)
      hasImg && matchesType && matchesAge
    }
    var cleared = 0
    for (ann in targets) {
      removeAnnouncementImage(ann.announcementId).getOrThrow()
      cleared++
    }
    cleared
  }

  suspend fun deleteAnnouncement(announcementId: String): Result<Unit> = runCatching {
    defaultAnnouncements.removeAll { it.announcementId == announcementId }
    _announcementsFlow.value = defaultAnnouncements.toList()

    if (auth.currentUser != null) {
      val docRef = db.collection("announcements").document(announcementId)
      try {
        docRef.delete().await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, docRef.path)
        throw e
      }
    }
  }
}
