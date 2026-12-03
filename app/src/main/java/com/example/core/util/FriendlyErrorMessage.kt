package com.example.core.util

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Converts technical exceptions (Firestore paths, Firebase Auth internals, network stack messages,
 * credential SDK errors) into short, safe, user-friendly messages without revealing internal details.
 */
object FriendlyErrorMessage {

  private val TECHNICAL_MARKERS = listOf(
    "firebase",
    "firestore",
    "googleapis",
    "projects/",
    "databases/",
    "documents/",
    "permission_denied",
    "failed_precondition",
    "unauthenticated",
    "unavailable",
    "deadline_exceeded",
    "com.google",
    "androidx.",
    "java.",
    "kotlin.",
    "exception",
    "stack",
    "http://",
    "https://",
    "sha-1",
    "sha1",
    "recaptcha",
    "app check",
    "api key",
    "quota",
    "index",
    "credential",
    "uid",
    "token",
    "json",
    "nullpointer",
    "grpc",
    "code:"
  )

  fun from(
    error: Throwable?,
    fallback: String = "Something went wrong. Please try again."
  ): String {
    if (error == null) return fallback

    val causes = generateSequence(error) { it.cause }.take(6).toList()

    // 1. Network connectivity errors
    if (causes.any {
        it is FirebaseNetworkException ||
          it is UnknownHostException ||
          it is SocketTimeoutException ||
          it is IOException
      }
    ) {
      return "Unable to connect right now. Please check your internet connection and try again."
    }

    // 2. Firebase Auth errors (never leak account internals or SDK strings)
    val authErr = causes.firstOrNull { it is FirebaseAuthException } as? FirebaseAuthException
    if (authErr != null) {
      return when {
        authErr is FirebaseAuthWeakPasswordException || authErr.errorCode == "ERROR_WEAK_PASSWORD" ->
          "Please choose a stronger password with at least 6 characters."
        authErr is FirebaseAuthUserCollisionException || authErr.errorCode == "ERROR_EMAIL_ALREADY_IN_USE" ->
          "An account with this email already exists. Please sign in instead."
        authErr is FirebaseAuthInvalidCredentialsException ||
          authErr is FirebaseAuthInvalidUserException ||
          authErr.errorCode in setOf(
            "ERROR_INVALID_EMAIL",
            "ERROR_WRONG_PASSWORD",
            "ERROR_USER_NOT_FOUND",
            "ERROR_INVALID_CREDENTIAL"
          ) ->
          "Invalid sign-in details. Please check and try again."
        authErr.errorCode in setOf("ERROR_INVALID_VERIFICATION_CODE", "ERROR_SESSION_EXPIRED") ->
          "The verification code is invalid or expired. Please request a new code."
        authErr.errorCode == "ERROR_TOO_MANY_REQUESTS" ->
          "Too many attempts. Please wait a few minutes and try again."
        authErr.errorCode == "ERROR_USER_DISABLED" ->
          "This account is currently unavailable. Please contact your church office."
        else -> fallback
      }
    }

    // 3. Firestore errors (never leak collection paths, project IDs, or rules info)
    val fsErr = causes.firstOrNull { it is FirebaseFirestoreException } as? FirebaseFirestoreException
    if (fsErr != null) {
      return when (fsErr.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
          "You don't have permission to perform this action."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
          "Your session has expired. Please sign in again."
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
          "Connection timed out. Please check your internet and try again."
        FirebaseFirestoreException.Code.ALREADY_EXISTS ->
          "This record already exists."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
          "The service is busy right now. Please try again in a moment."
        else -> fallback
      }
    }

    // 4. Credential Manager / Sign-In cancellations
    val rawLower = (error.message ?: "").lowercase()
    if (rawLower.contains("cancel") || error.javaClass.simpleName.contains("Cancel", ignoreCase = true)) {
      return "Sign-in was cancelled."
    }

    // 5. Preserve clean, intentional app validation messages (IllegalArgumentException / IllegalStateException)
    // only if they are short and contain zero technical/internal details.
    if (error is IllegalArgumentException || error is IllegalStateException) {
      val cleanMsg = error.message?.trim().orEmpty()
      if (cleanMsg.isNotBlank() && cleanMsg.length <= 160 && !containsTechnicalDetails(cleanMsg)) {
        return cleanMsg
      }
    }

    return fallback
  }

  private fun containsTechnicalDetails(message: String): Boolean {
    val lower = message.lowercase()
    return TECHNICAL_MARKERS.any { lower.contains(it) }
  }
}

fun Throwable?.toFriendlyMessage(
  fallback: String = "Something went wrong. Please try again."
): String = FriendlyErrorMessage.from(this, fallback)
