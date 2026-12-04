package com.example.core.model

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class SubscriptionStatus {
  PAID,
  PENDING,
  PENDING_VERIFICATION,
  OVERDUE,
  WAIVED
}

enum class OfferingCategory {
  TITHE,
  GENERAL_OFFERING,
  MISSIONARY_SUPPORT,
  BUILDING_FUND,
  CHARITY_WELFARE,
  SPECIAL_THANKSGIVING
}

enum class PaymentMethod {
  UPI_ONLINE,
  CARD_NETBANKING,
  CASH_OFFLINE
}

enum class PaymentTransactionStatus {
  SUCCESS,
  PENDING,
  FAILED
}

@Keep
@IgnoreExtraProperties
data class MonthlySubscription(
  val subscriptionId: String = "",
  val churchId: String = "church_main",
  val uid: String = "",
  val familyId: String = "",
  val familyName: String = "",
  val familyMemberCount: Int = 1,
  val memberName: String = "",
  val membershipId: String = "",
  val monthKey: String = "", // Sortable key, e.g. "2026_12"
  val monthYear: String = "", // Display label, e.g. "December 2026"
  val amountDue: Double = 500.0,
  val amountPaid: Double = 0.0,
  val status: SubscriptionStatus = SubscriptionStatus.PENDING,
  val dueDate: String = "",
  val paidDate: String = "",
  val paidByUid: String = "",
  val paidByName: String = "",
  val paymentMethod: String = "",
  val transactionReference: String = "",
  val receiptNumber: String = "",
  val rejectionReason: String = ""
) {
  fun resolvedMonthKey(): String = FinanceCalendar.resolveMonthKey(
    monthKey = monthKey,
    monthYear = monthYear,
    subscriptionId = subscriptionId
  )

  fun resolvedMonthYear(): String = monthYear.trim().ifBlank {
    FinanceCalendar.monthYearFromKey(resolvedMonthKey())
  }

  fun effectiveStatus(now: Date = Date()): SubscriptionStatus {
    if (status != SubscriptionStatus.PENDING) return status
    val key = resolvedMonthKey()
    val currentKey = FinanceCalendar.currentMonthKey(now)
    return when {
      key.isNotBlank() && key < currentKey -> SubscriptionStatus.OVERDUE
      key == currentKey && FinanceCalendar.dayOfMonth(now) > FinanceCalendar.DUE_DAY_OF_MONTH -> SubscriptionStatus.OVERDUE
      else -> SubscriptionStatus.PENDING
    }
  }

  fun isOutstanding(now: Date = Date()): Boolean {
    val eff = effectiveStatus(now)
    return (eff == SubscriptionStatus.PENDING || eff == SubscriptionStatus.OVERDUE) && amountDue > 0.0
  }
}

@Keep
@IgnoreExtraProperties
data class OfferingTransaction(
  val transactionId: String = "",
  val churchId: String = "church_main",
  val uid: String = "",
  val donorName: String = "",
  val membershipId: String = "",
  val category: OfferingCategory = OfferingCategory.TITHE,
  val amount: Double = 0.0,
  val paymentMethod: PaymentMethod = PaymentMethod.UPI_ONLINE,
  val status: PaymentTransactionStatus = PaymentTransactionStatus.PENDING,
  val transactionDate: String = "",
  val note: String = "",
  val transactionReference: String = "",
  val receiptNumber: String = ""
)

data class HouseholdDuesSummary(
  val householdBills: List<MonthlySubscription>,
  val unpaidBills: List<MonthlySubscription>,
  val overdueBillsCount: Int,
  val currentMonthBilled: Boolean,
  val currentMonthEffectiveStatus: SubscriptionStatus,
  val totalOutstandingAmount: Double,
  val outstandingMonthKeys: List<String>,
  val paidCount: Int,
  val pendingVerificationCount: Int
)

object FinanceCalendar {
  const val DUE_DAY_OF_MONTH = 10
  const val MAX_OFFERING_AMOUNT = 10_000_000.0
  const val MAX_DUES_AMOUNT = 1_000_000.0

  private val monthKeyRegex = Regex("^(\\d{4})_(\\d{2})$")
  private val subIdMonthRegex = Regex("_(\\d{4}_\\d{2})$")

  fun currentMonthKey(date: Date = Date()): String =
    SimpleDateFormat("yyyy_MM", Locale.US).format(date)

  fun currentMonthYearLabel(date: Date = Date()): String =
    SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(date)

  fun monthYmFromKey(monthKey: String): String =
    monthKey.replace("_", "").takeIf { it.length == 6 }
      ?: SimpleDateFormat("yyyyMM", Locale.US).format(Date())

  fun dayOfMonth(date: Date = Date()): Int {
    val cal = Calendar.getInstance().apply { time = date }
    return cal.get(Calendar.DAY_OF_MONTH)
  }

  fun parseMonthKeyToDate(monthKey: String): Date? {
    val match = monthKeyRegex.matchEntire(monthKey.trim()) ?: return null
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    if (month !in 1..12) return null
    return Calendar.getInstance().apply {
      clear()
      set(Calendar.YEAR, year)
      set(Calendar.MONTH, month - 1)
      set(Calendar.DAY_OF_MONTH, 1)
    }.time
  }

  fun monthYearFromKey(monthKey: String): String {
    val date = parseMonthKeyToDate(monthKey) ?: return monthKey
    return SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(date)
  }

  fun shortMonthLabelFromKey(monthKey: String): String {
    val date = parseMonthKeyToDate(monthKey) ?: return monthKey
    return SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(date)
  }

  fun dueDateForMonthKey(monthKey: String): String {
    val date = parseMonthKeyToDate(monthKey) ?: Date()
    return "$DUE_DAY_OF_MONTH ${SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(date)}"
  }

  fun monthKeyFromLabel(monthYear: String): String {
    val clean = monthYear.trim()
    if (clean.isBlank()) return ""
    val patterns = listOf("MMMM yyyy", "MMM yyyy", "yyyy-MM", "yyyy_MM")
    for (pattern in patterns) {
      val parsed = runCatching {
        val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
        sdf.parse(clean)
      }.getOrNull()
      if (parsed != null) {
        return SimpleDateFormat("yyyy_MM", Locale.US).format(parsed)
      }
    }
    return ""
  }

  fun resolveMonthKey(
    monthKey: String = "",
    monthYear: String = "",
    subscriptionId: String = ""
  ): String {
    val trimmedKey = monthKey.trim()
    if (monthKeyRegex.matches(trimmedKey)) return trimmedKey
    val fromLabel = monthKeyFromLabel(monthYear)
    if (fromLabel.isNotBlank()) return fromLabel
    val fromId = subIdMonthRegex.find(subscriptionId.trim())?.groupValues?.getOrNull(1)
    if (!fromId.isNullOrBlank()) return fromId
    return ""
  }

  fun shiftMonthKey(monthKey: String, offsetMonths: Int): String {
    val date = parseMonthKeyToDate(monthKey) ?: Date()
    val cal = Calendar.getInstance().apply {
      time = date
      add(Calendar.MONTH, offsetMonths)
    }
    return SimpleDateFormat("yyyy_MM", Locale.US).format(cal.time)
  }

  fun recentSelectableMonthKeys(
    anchorDate: Date = Date(),
    pastMonths: Int = 11,
    futureMonths: Int = 1
  ): List<String> {
    val curKey = currentMonthKey(anchorDate)
    val result = mutableListOf<String>()
    for (offset in futureMonths downTo -pastMonths) {
      result.add(shiftMonthKey(curKey, offset))
    }
    return result
  }

  private fun statusPriority(status: SubscriptionStatus): Int = when (status) {
    SubscriptionStatus.PAID -> 5
    SubscriptionStatus.WAIVED -> 4
    SubscriptionStatus.PENDING_VERIFICATION -> 3
    SubscriptionStatus.OVERDUE -> 2
    SubscriptionStatus.PENDING -> 1
  }

  fun summarizeHouseholdDues(
    subscriptions: List<MonthlySubscription>,
    familyId: String,
    configuredDuesAmount: Double,
    now: Date = Date()
  ): HouseholdDuesSummary {
    val cleanFam = familyId.trim()
    val filtered = if (cleanFam.isNotBlank()) {
      subscriptions.filter { it.familyId == cleanFam || it.familyId.isBlank() }
    } else {
      subscriptions
    }

    // Keep at most 1 authoritative record per monthKey, preferring settled statuses if duplicates exist
    val deduped = filtered
      .groupBy { it.resolvedMonthKey().ifBlank { it.subscriptionId } }
      .values
      .map { group ->
        group.maxByOrNull { statusPriority(it.effectiveStatus(now)) } ?: group.first()
      }
      .sortedByDescending { it.resolvedMonthKey() }

    val curKey = currentMonthKey(now)
    val currentBill = deduped.firstOrNull { it.resolvedMonthKey() == curKey }
    val unpaidBills = deduped
      .filter { it.isOutstanding(now) }
      .sortedBy { it.resolvedMonthKey() }

    val unbilledCurrentDue = if (currentBill == null && configuredDuesAmount > 0.0) {
      configuredDuesAmount
    } else {
      0.0
    }

    val currentMonthEffectiveStatus = when {
      currentBill != null -> currentBill.effectiveStatus(now)
      configuredDuesAmount <= 0.0 -> SubscriptionStatus.WAIVED
      dayOfMonth(now) > DUE_DAY_OF_MONTH -> SubscriptionStatus.OVERDUE
      else -> SubscriptionStatus.PENDING
    }

    val overdueBillsCount = unpaidBills.count { it.effectiveStatus(now) == SubscriptionStatus.OVERDUE } +
      if (currentBill == null && configuredDuesAmount > 0.0 && dayOfMonth(now) > DUE_DAY_OF_MONTH) 1 else 0

    val outstandingMonths = (unpaidBills.mapNotNull { it.resolvedMonthKey().takeIf(String::isNotBlank) } +
      listOfNotNull(curKey.takeIf { currentBill == null && configuredDuesAmount > 0.0 }))
      .distinct()
      .sorted()

    return HouseholdDuesSummary(
      householdBills = deduped,
      unpaidBills = unpaidBills,
      overdueBillsCount = overdueBillsCount,
      currentMonthBilled = currentBill != null,
      currentMonthEffectiveStatus = currentMonthEffectiveStatus,
      totalOutstandingAmount = unpaidBills.sumOf { it.amountDue } + unbilledCurrentDue,
      outstandingMonthKeys = outstandingMonths,
      paidCount = deduped.count { it.status == SubscriptionStatus.PAID },
      pendingVerificationCount = deduped.count { it.status == SubscriptionStatus.PENDING_VERIFICATION }
    )
  }
}
