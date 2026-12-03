package com.example.core.util

import java.net.URI

/**
 * Validates and normalizes Church Logo URLs — specifically Google Drive sharing links
 * and direct HTTPS image URLs — while blocking unsafe schemes and private/loopback hosts.
 */
object LogoUrlHelper {

  private const val MAX_URL_LENGTH = 1000
  private val DRIVE_ID_REGEX = Regex("^[A-Za-z0-9_-]{10,120}$")
  private val DRIVE_PATH_ID_REGEX = Regex("/(?:file/d|d|uc)/([A-Za-z0-9_-]{10,120})(?:/|\\?|$)")
  private val QUERY_ID_REGEX = Regex("(?:^|[?&])id=([A-Za-z0-9_-]{10,120})(?:&|$)")

  private val DRIVE_HOSTS = setOf(
    "drive.google.com",
    "docs.google.com",
    "drive.usercontent.google.com",
    "lh3.googleusercontent.com"
  )

  /**
   * Extracts a validated Google Drive file ID if the given URL is a Google Drive / Googleusercontent link.
   */
  fun extractGoogleDriveFileId(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (host !in DRIVE_HOSTS) return null

    val path = uri.rawPath.orEmpty()
    val pathMatch = DRIVE_PATH_ID_REGEX.find(path)?.groupValues?.getOrNull(1)
    if (pathMatch != null && DRIVE_ID_REGEX.matches(pathMatch)) {
      return pathMatch
    }

    val query = uri.rawQuery.orEmpty()
    val queryMatch = QUERY_ID_REGEX.find(query)?.groupValues?.getOrNull(1)
    if (queryMatch != null && DRIVE_ID_REGEX.matches(queryMatch)) {
      return queryMatch
    }

    return null
  }

  /**
   * Validates and converts a raw logo link (Google Drive share link or direct HTTPS image URL)
   * into a canonical, safe HTTPS URL suitable for storage in Firestore and rendering via Coil/Web.
   * Passing blank resets the logo to the built-in default ("").
   */
  fun normalizeLogoUrl(rawInput: String): Result<String> {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) {
      return Result.success("")
    }
    if (trimmed.length > MAX_URL_LENGTH) {
      return Result.failure(IllegalArgumentException("Logo link is too long (max $MAX_URL_LENGTH characters)."))
    }
    if (!trimmed.startsWith("https://", ignoreCase = true)) {
      return Result.failure(
        IllegalArgumentException("Please enter a valid https:// Google Drive or image link.")
      )
    }

    val uri = runCatching { URI(trimmed) }.getOrNull()
      ?: return Result.failure(IllegalArgumentException("Invalid URL format. Please check your Google Drive or image link."))

    val scheme = uri.scheme?.lowercase()
    if (scheme != "https") {
      return Result.failure(IllegalArgumentException("Only secure https:// links are allowed."))
    }

    val host = uri.host?.lowercase()?.trim().orEmpty()
    if (host.isBlank() || isBlockedHost(host)) {
      return Result.failure(IllegalArgumentException("This host is not allowed for church logo images."))
    }

    // Check if it is a Google Drive link
    if (host in DRIVE_HOSTS) {
      val fileId = extractGoogleDriveFileId(trimmed)
        ?: return Result.failure(
          IllegalArgumentException(
            "Could not find a valid Google Drive file ID. Share the image file and copy its link (drive.google.com/file/d/...)."
          )
        )
      return Result.success(primaryDriveImageUrl(fileId))
    }

    return Result.success(trimmed)
  }

  fun primaryDriveImageUrl(fileId: String): String =
    "https://drive.google.com/thumbnail?id=$fileId&sz=w1000"

  fun fallbackDriveImageUrl(fileId: String): String =
    "https://lh3.googleusercontent.com/d/$fileId"

  /**
   * Returns a safe display URL for Coil/UI rendering, or null if blank/invalid.
   */
  fun resolveDisplayUrl(rawUrl: String): String? {
    val normalized = normalizeLogoUrl(rawUrl).getOrNull() ?: return null
    return normalized.takeIf { it.isNotBlank() }
  }

  /**
   * Returns an alternate Google Drive image endpoint if the primary Drive thumbnail URL fails to load.
   */
  fun fallbackDisplayUrl(rawUrl: String): String? {
    val fileId = extractGoogleDriveFileId(rawUrl) ?: return null
    return fallbackDriveImageUrl(fileId)
  }

  fun isGoogleDriveLink(rawUrl: String): Boolean = extractGoogleDriveFileId(rawUrl) != null

  private fun isBlockedHost(host: String): Boolean {
    if (host == "localhost" || host == "::1" || host == "[::1]" || host.endsWith(".local") || host.endsWith(".internal")) {
      return true
    }
    if (host.startsWith("127.") ||
      host.startsWith("10.") ||
      host.startsWith("192.168.") ||
      host.startsWith("169.254.") ||
      host.startsWith("0.")
    ) {
      return true
    }
    // Block 172.16.0.0 - 172.31.255.255 private range
    if (host.startsWith("172.")) {
      val secondOctet = host.split('.').getOrNull(1)?.toIntOrNull()
      if (secondOctet != null && secondOctet in 16..31) return true
    }
    return false
  }
}
