package com.example.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hybrid attachment helper for Church Announcements & Events:
 * 1) Gallery Upload: compresses flyers/posters cleanly to <= 220 KB Data URI so they sync
 *    instantly via Firestore without Firebase Storage while keeping text crisp.
 * 2) Google Drive / HTTPS Link: validates and converts shared Drive links to direct image URLs
 *    (0 bytes of Firestore storage, full HD).
 */
object AttachmentMediaHelper {

  private const val TAG = "AttachmentMediaHelper"
  const val MAX_POSTER_DIMENSION = 1080
  const val MAX_DATA_URI_CHARS = 220_000
  const val MAX_FIRESTORE_ATTACHMENT_CHARS = 250_000
  const val DEFAULT_CLEANUP_DAYS = 30

  /**
   * Validates either a compressed data:image/... URI or a safe https:// (Google Drive or direct) link.
   * Passing blank returns Result.success("").
   */
  fun normalizeAttachmentImageUrl(rawInput: String): Result<String> {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return Result.success("")

    if (trimmed.startsWith("data:image/", ignoreCase = true)) {
      if (trimmed.length > MAX_FIRESTORE_ATTACHMENT_CHARS) {
        return Result.failure(
          IllegalArgumentException(
            "Image is too large for database storage. Please pick a smaller image or use a Google Drive link."
          )
        )
      }
      if (!trimmed.contains(";base64,", ignoreCase = true)) {
        return Result.failure(IllegalArgumentException("Invalid encoded image format."))
      }
      return Result.success(trimmed)
    }

    return LogoUrlHelper.normalizeLogoUrl(trimmed)
  }

  fun isInlineUploadedImage(imageUrl: String?): Boolean {
    return imageUrl?.trim()?.startsWith("data:image/", ignoreCase = true) == true
  }

  fun isExternalImageLink(imageUrl: String?): Boolean {
    val clean = imageUrl?.trim().orEmpty()
    return clean.startsWith("https://", ignoreCase = true)
  }

  fun hasAttachment(imageUrl: String?): Boolean {
    return isInlineUploadedImage(imageUrl) || isExternalImageLink(imageUrl)
  }

  /**
   * Estimates Firestore storage consumed by an attachment in bytes.
   * Google Drive / HTTPS links use ~0 KB of image storage (only the short URL string).
   */
  fun estimateInlineStorageBytes(imageUrl: String?): Long {
    val clean = imageUrl?.trim().orEmpty()
    if (!isInlineUploadedImage(clean)) return 0L
    return clean.length.toLong()
  }

  fun formatStorageSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    return if (kb < 1024.0) {
      String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    } else {
      String.format(Locale.US, "%.2f MB", kb / 1024.0)
    }
  }

  fun isOlderThanDays(
    createdAtMillis: Long,
    days: Int = DEFAULT_CLEANUP_DAYS,
    nowMillis: Long = System.currentTimeMillis()
  ): Boolean {
    if (createdAtMillis <= 0L) return true
    val cutoff = nowMillis - days.toLong() * 24L * 60L * 60L * 1000L
    return createdAtMillis < cutoff
  }

  /**
   * Decodes and compresses a picked gallery image (via Android Photo Picker) into a crisp
   * poster-grade JPEG Data URI safely under [MAX_DATA_URI_CHARS].
   */
  fun encodePosterUriToDataUri(
    context: Context,
    uri: Uri,
    maxDimension: Int = MAX_POSTER_DIMENSION,
    maxDataUriChars: Int = MAX_DATA_URI_CHARS
  ): String? {
    val decoded = decodeUriBitmapSafely(context, uri, maxDimension) ?: return null
    return try {
      encodePosterBitmapToDataUri(decoded, maxDimension, maxDataUriChars)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to compress poster image for $uri", e)
      null
    }
  }

  fun encodePosterBitmapToDataUri(
    source: Bitmap,
    maxDimension: Int = MAX_POSTER_DIMENSION,
    maxDataUriChars: Int = MAX_DATA_URI_CHARS
  ): String {
    val safeLimit = maxDataUriChars.coerceAtMost(MAX_FIRESTORE_ATTACHMENT_CHARS)
    val dimensionSteps = listOf(maxDimension, 900, 720, 560, 420).distinct().filter { it > 0 }
    val qualitySteps = intArrayOf(80, 68, 56, 44, 34)

    var bestBytes = ByteArray(0)
    for (dim in dimensionSteps) {
      val scaled = scaleDownIfNeeded(source, dim)
      val opaque = ensureOpaqueSoftwareBitmap(scaled)
      for (q in qualitySteps) {
        val baos = ByteArrayOutputStream()
        opaque.compress(Bitmap.CompressFormat.JPEG, q, baos)
        bestBytes = baos.toByteArray()
        val estimatedLen = 23 + ((bestBytes.size + 2) / 3) * 4
        if (estimatedLen <= safeLimit) {
          val base64 = Base64.encodeToString(bestBytes, Base64.NO_WRAP)
          return "data:image/jpeg;base64,$base64"
        }
      }
    }

    val base64 = Base64.encodeToString(bestBytes, Base64.NO_WRAP)
    return "data:image/jpeg;base64,$base64"
  }

  private fun decodeUriBitmapSafely(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
    val resolver = context.contentResolver

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      try {
        val source = ImageDecoder.createSource(resolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          decoder.isMutableRequired = false
          val srcW = info.size.width
          val srcH = info.size.height
          val largest = max(srcW, srcH)
          if (largest > maxDimension && largest > 0) {
            val ratio = maxDimension.toFloat() / largest.toFloat()
            decoder.setTargetSize(
              (srcW * ratio).roundToInt().coerceAtLeast(1),
              (srcH * ratio).roundToInt().coerceAtLeast(1)
            )
          }
        }
        if (bitmap.width > 0 && bitmap.height > 0) return bitmap
      } catch (e: Exception) {
        Log.w(TAG, "ImageDecoder failed for poster $uri, falling back to BitmapFactory", e)
      }
    }

    val rawBytes = try {
      resolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (e: Exception) {
      Log.e(TAG, "Unable to read poster stream for $uri", e)
      null
    } ?: return null

    if (rawBytes.isEmpty()) return null

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimension * 2 ||
      bounds.outHeight / sampleSize > maxDimension * 2
    ) {
      sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply {
      inSampleSize = sampleSize
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
    return applyExifRotationFromBytes(rawBytes, decoded)
  }

  private fun ensureOpaqueSoftwareBitmap(source: Bitmap): Bitmap {
    val w = source.width.coerceAtLeast(1)
    val h = source.height.coerceAtLeast(1)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    val safeSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
      source.copy(Bitmap.Config.ARGB_8888, false)
    } else {
      source
    }
    canvas.drawBitmap(safeSource, 0f, 0f, null)
    return out
  }

  private fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
    val largest = max(source.width, source.height)
    if (largest <= maxDimension || largest <= 0) return source
    val ratio = maxDimension.toFloat() / largest.toFloat()
    val targetW = (source.width * ratio).roundToInt().coerceAtLeast(1)
    val targetH = (source.height * ratio).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, targetW, targetH, true)
  }

  private fun applyExifRotationFromBytes(rawBytes: ByteArray, bitmap: Bitmap): Bitmap {
    return try {
      val orientation = ByteArrayInputStream(rawBytes).use { stream ->
        ExifInterface(stream).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL
        )
      }
      val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
      }
      if (degrees == 0f) {
        bitmap
      } else {
        val matrix = Matrix().apply { postRotate(degrees) }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
      }
    } catch (_: Exception) {
      bitmap
    }
  }
}
