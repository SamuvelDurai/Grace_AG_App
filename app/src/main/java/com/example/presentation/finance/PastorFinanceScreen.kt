package com.example.presentation.finance

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ChurchConfig
import com.example.core.model.FinanceCalendar
import com.example.core.model.MonthlySubscription
import com.example.core.model.PaymentTransactionStatus
import com.example.core.model.SubscriptionStatus
import com.example.core.util.CsvExportHelper
import com.example.core.util.FriendlyErrorMessage
import com.example.data.admin.ChurchAdminRepository
import com.example.data.finance.FinanceRepository
import com.example.data.member.MemberRepository
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.CleanBackground
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorRedContainer
import com.example.ui.theme.SoftAmberContainer
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import kotlinx.coroutines.launch

private enum class DuesFilterOption(val label: String) {
  ALL("All"),
  VERIFY("Verify"),
  UNPAID_OVERDUE("Unpaid / Overdue"),
  PAID_WAIVED("Paid / Waived")
}

private enum class OfferingFilterOption(val label: String) {
  ALL("All"),
  PENDING("Pending"),
  VERIFIED("Verified"),
  REJECTED("Rejected")
}

@Composable
fun PastorFinanceScreen(
  financeRepository: FinanceRepository,
  memberRepository: MemberRepository,
  churchAdminRepository: ChurchAdminRepository,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val subscriptions by financeRepository.observeSubscriptions().collectAsState(initial = emptyList())
  val offerings by financeRepository.observeOfferings().collectAsState(initial = emptyList())
  val members by memberRepository.observeAllMembers().collectAsState(initial = emptyList())
  val churchConfig by churchAdminRepository.observeChurchConfig().collectAsState(initial = ChurchConfig())

  var selectedTab by remember { mutableIntStateOf(0) }
  var isGeneratingDues by remember { mutableStateOf(false) }

  val currentMonthKey = remember { FinanceCalendar.currentMonthKey() }
  // Empty string "" means "All Months"; defaults to currentMonthKey for accurate monthly tracking
  var selectedMonthFilter by remember { mutableStateOf(currentMonthKey) }
  var duesStatusFilter by remember { mutableStateOf(DuesFilterOption.ALL) }
  var offeringStatusFilter by remember { mutableStateOf(OfferingFilterOption.ALL) }
  var historyFamilySub by remember { mutableStateOf<MonthlySubscription?>(null) }
  var rejectingSub by remember { mutableStateOf<MonthlySubscription?>(null) }
  var rejectionReasonText by remember { mutableStateOf("Payment reference could not be verified. Please verify UTR and resubmit.") }

  val targetGenerateMonthKey = selectedMonthFilter.ifBlank { currentMonthKey }
  val targetGenerateMonthLabel = FinanceCalendar.monthYearFromKey(targetGenerateMonthKey)

  val selectableMonthKeys = remember(subscriptions, currentMonthKey) {
    (FinanceCalendar.recentSelectableMonthKeys(pastMonths = 11, futureMonths = 1) +
      subscriptions.mapNotNull { it.resolvedMonthKey().takeIf(String::isNotBlank) })
      .distinct()
      .sortedDescending()
  }

  val verifiedOfferings = offerings.filter { it.status == PaymentTransactionStatus.SUCCESS }
  val totalOfferings = verifiedOfferings.sumOf { it.amount }

  val filteredOfferings = remember(offerings, offeringStatusFilter) {
    when (offeringStatusFilter) {
      OfferingFilterOption.ALL -> offerings
      OfferingFilterOption.PENDING -> offerings.filter { it.status == PaymentTransactionStatus.PENDING }
      OfferingFilterOption.VERIFIED -> offerings.filter { it.status == PaymentTransactionStatus.SUCCESS }
      OfferingFilterOption.REJECTED -> offerings.filter { it.status == PaymentTransactionStatus.FAILED }
    }
  }

  val monthScopedSubscriptions = remember(subscriptions, selectedMonthFilter) {
    if (selectedMonthFilter.isBlank()) {
      subscriptions
    } else {
      subscriptions.filter { it.resolvedMonthKey() == selectedMonthFilter }
    }
  }

  val filteredSubscriptions = remember(monthScopedSubscriptions, duesStatusFilter) {
    when (duesStatusFilter) {
      DuesFilterOption.ALL -> monthScopedSubscriptions
      DuesFilterOption.VERIFY -> monthScopedSubscriptions.filter { it.effectiveStatus() == SubscriptionStatus.PENDING_VERIFICATION }
      DuesFilterOption.UNPAID_OVERDUE -> monthScopedSubscriptions.filter {
        val eff = it.effectiveStatus()
        eff == SubscriptionStatus.PENDING || eff == SubscriptionStatus.OVERDUE
      }
      DuesFilterOption.PAID_WAIVED -> monthScopedSubscriptions.filter {
        it.status == SubscriptionStatus.PAID || it.status == SubscriptionStatus.WAIVED
      }
    }
  }

  val totalSubscriptionsAllTime = subscriptions
    .filter { it.status == SubscriptionStatus.PAID }
    .sumOf { it.amountPaid }

  val kpiMonthKey = selectedMonthFilter.ifBlank { currentMonthKey }
  val kpiMonthLabel = FinanceCalendar.shortMonthLabelFromKey(kpiMonthKey)
  val kpiMonthSubs = subscriptions.filter { it.resolvedMonthKey() == kpiMonthKey }
  val kpiMonthCollected = kpiMonthSubs.filter { it.status == SubscriptionStatus.PAID }.sumOf { it.amountPaid }
  val kpiMonthPaidCount = kpiMonthSubs.count { it.status == SubscriptionStatus.PAID }
  val kpiMonthVerifyCount = kpiMonthSubs.count { it.status == SubscriptionStatus.PENDING_VERIFICATION }
  val kpiMonthOverdueCount = kpiMonthSubs.count { it.effectiveStatus() == SubscriptionStatus.OVERDUE }

  if (rejectingSub != null) {
    val sub = rejectingSub!!
    AlertDialog(
      onDismissRequest = { rejectingSub = null },
      containerColor = SurfaceWhite,
      title = {
        Text(
          text = "Reject Payment Proof",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${sub.familyName.ifBlank { sub.memberName }} • ${sub.resolvedMonthYear()}",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, color = TextSlate)
          )
          OutlinedTextField(
            value = rejectionReasonText,
            onValueChange = { rejectionReasonText = it.take(240) },
            label = { Text("Reason shown to member", color = TextSlate) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("reject_reason_input"),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = ClassicChurchBlue,
              unfocusedBorderColor = SoftBlueBorder,
              focusedTextColor = TextDeepNavy,
              unfocusedTextColor = TextDeepNavy,
              focusedContainerColor = SurfaceWhite,
              unfocusedContainerColor = SurfaceWhite
            )
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val targetId = sub.subscriptionId
            val reason = rejectionReasonText
            rejectingSub = null
            coroutineScope.launch {
              financeRepository.rejectSubscriptionPayment(targetId, reason)
                .onSuccess { Toast.makeText(context, "Returned bill to PENDING", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, FriendlyErrorMessage.from(it, "Action could not be completed. Please try again."), Toast.LENGTH_LONG).show() }
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = TextWhite),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Return to Pending", color = TextWhite, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = { rejectingSub = null },
          border = BorderStroke(1.dp, SoftBlueBorder),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Cancel", color = TextDeepNavy)
        }
      }
    )
  }

  if (historyFamilySub != null) {
    val anchor = historyFamilySub!!
    val famKey = anchor.familyId.ifBlank { anchor.uid }
    val familyHistory = remember(subscriptions, famKey, anchor.uid) {
      subscriptions
        .filter {
          (anchor.familyId.isNotBlank() && it.familyId == anchor.familyId) ||
            (anchor.familyId.isBlank() && it.uid == anchor.uid)
        }
        .sortedByDescending { it.resolvedMonthKey() }
    }
    val summary = remember(familyHistory, anchor.familyId, churchConfig.monthlyDuesAmount) {
      FinanceCalendar.summarizeHouseholdDues(
        subscriptions = familyHistory,
        familyId = anchor.familyId,
        configuredDuesAmount = churchConfig.monthlyDuesAmount.coerceAtLeast(0.0)
      )
    }

    AlertDialog(
      onDismissRequest = { historyFamilySub = null },
      containerColor = SurfaceWhite,
      title = {
        Column {
          Text(
            text = "${anchor.familyName.ifBlank { anchor.memberName }} • Due History",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
          )
          Text(
            text = "Paid: ${summary.paidCount} • Unpaid/Overdue: ${summary.unpaidBills.size} (₹${summary.totalOutstandingAmount.toInt()})",
            style = MaterialTheme.typography.labelSmall.copy(
              color = if (summary.overdueBillsCount > 0) ErrorRed else ClassicChurchBlue,
              fontWeight = FontWeight.Bold
            )
          )
        }
      },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (familyHistory.isEmpty()) {
            Text("No monthly bills recorded for this family yet.", color = TextSlate, style = MaterialTheme.typography.bodySmall)
          } else {
            familyHistory.forEach { item ->
              val eff = item.effectiveStatus()
              val (bg, fg, label) = when (eff) {
                SubscriptionStatus.PAID -> Triple(SuccessGreenContainer, SuccessGreen, "PAID")
                SubscriptionStatus.PENDING_VERIFICATION -> Triple(SoftAmberContainer, AccentAmber, "VERIFY")
                SubscriptionStatus.WAIVED -> Triple(SoftBlueContainer, ClassicChurchBlue, "WAIVED")
                SubscriptionStatus.OVERDUE -> Triple(ErrorRedContainer, ErrorRed, "OVERDUE")
                SubscriptionStatus.PENDING -> Triple(SoftAmberContainer, AccentAmber, "PENDING")
              }
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = CleanBackground,
                border = BorderStroke(1.dp, SoftBlueBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = "${item.resolvedMonthYear()} • ₹${item.amountDue.toInt()}",
                      fontWeight = FontWeight.Bold,
                      color = TextDeepNavy,
                      style = MaterialTheme.typography.bodySmall
                    )
                    Surface(shape = RoundedCornerShape(4.dp), color = bg) {
                      Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(color = fg, fontWeight = FontWeight.Bold, fontSize = 10.sp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                      )
                    }
                  }
                  if (eff == SubscriptionStatus.PAID) {
                    Text(
                      text = "Receipt: ${item.receiptNumber} • Paid ${item.paidDate} by ${item.paidByName.ifBlank { item.memberName }}",
                      style = MaterialTheme.typography.labelSmall.copy(color = SuccessGreen)
                    )
                  } else if (eff == SubscriptionStatus.PENDING_VERIFICATION) {
                    Text(
                      text = "Ref: ${item.transactionReference.ifBlank { item.receiptNumber }} (${item.paymentMethod.replace('_', ' ')})",
                      style = MaterialTheme.typography.labelSmall.copy(color = AccentAmber)
                    )
                  } else if (eff == SubscriptionStatus.WAIVED) {
                    Text(
                      text = "${item.paidByName.ifBlank { "Waived" }} (${item.paidDate})",
                      style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue)
                    )
                  } else {
                    Text(
                      text = "Due: ${item.dueDate}",
                      style = MaterialTheme.typography.labelSmall.copy(color = if (eff == SubscriptionStatus.OVERDUE) ErrorRed else TextSlate)
                    )
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { historyFamilySub = null },
          colors = ButtonDefaults.buttonColors(containerColor = ClassicChurchBlue, contentColor = TextWhite),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Close", color = TextWhite, fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Financial Collections & Dues",
          style = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          ),
          modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
          onClick = {
            val csv = CsvExportHelper.buildFinanceCsv(offerings, subscriptions)
            CsvExportHelper.shareCsv(context, "Church Finance Report (CSV)", csv)
          },
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ClassicChurchBlue),
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SurfaceWhite,
            contentColor = ClassicChurchBlue
          ),
          modifier = Modifier
            .height(48.dp)
            .testTag("export_finance_csv_button")
        ) {
          Icon(
            imageVector = Icons.Default.Download,
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Export CSV", color = ClassicChurchBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
      }
    }

    // Metric Summary Cards (Cycle-Accurate)
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Card(
          modifier = Modifier.weight(1f),
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = SoftBlueContainer),
          border = BorderStroke(1.dp, SoftBlueBorder)
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Text("Verified Offerings", style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue, fontWeight = FontWeight.Bold))
            Spacer(modifier = Modifier.height(4.dp))
            Text("₹${totalOfferings.toInt()}", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy))
            val pendingOffersCount = offerings.count { it.status == PaymentTransactionStatus.PENDING }
            Text("${verifiedOfferings.size} verified • $pendingOffersCount pending", style = MaterialTheme.typography.bodySmall.copy(color = TextSlate))
          }
        }

        Card(
          modifier = Modifier.weight(1f),
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
          border = BorderStroke(1.dp, SoftBlueBorder)
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Text("Dues ($kpiMonthLabel)", style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue, fontWeight = FontWeight.Bold))
            Spacer(modifier = Modifier.height(4.dp))
            Text("₹${kpiMonthCollected.toInt()}", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy))
            Text(
              text = "$kpiMonthPaidCount/${kpiMonthSubs.size} paid • $kpiMonthVerifyCount verify • $kpiMonthOverdueCount overdue",
              style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
            )
            if (totalSubscriptionsAllTime > kpiMonthCollected) {
              Text(
                text = "All-time collected: ₹${totalSubscriptionsAllTime.toInt()}",
                style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue, fontWeight = FontWeight.SemiBold)
              )
            }
          }
        }
      }
    }

    item {
      TabRow(
        selectedTabIndex = selectedTab,
        containerColor = SurfaceWhite,
        contentColor = ClassicChurchBlue,
        indicator = { tabPositions ->
          TabRowDefaults.SecondaryIndicator(
            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
            color = ClassicChurchBlue,
            height = 3.dp
          )
        }
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = {
            Text(
              "Voluntary Offerings",
              fontWeight = FontWeight.Bold,
              color = if (selectedTab == 0) ClassicChurchBlue else TextSlate
            )
          }
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = {
            Text(
              "Monthly Dues",
              fontWeight = FontWeight.Bold,
              color = if (selectedTab == 1) ClassicChurchBlue else TextSlate
            )
          }
        )
      }
    }

    if (selectedTab == 0) {
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OfferingFilterOption.values().forEach { opt ->
            val selected = offeringStatusFilter == opt
            Surface(
              shape = RoundedCornerShape(20.dp),
              color = if (selected) ClassicChurchBlue else SurfaceWhite,
              border = BorderStroke(1.dp, if (selected) ClassicChurchBlue else SoftBlueBorder),
              modifier = Modifier.clickable { offeringStatusFilter = opt }
            ) {
              Text(
                text = opt.label,
                style = MaterialTheme.typography.labelMedium.copy(
                  color = if (selected) TextWhite else TextDeepNavy,
                  fontWeight = FontWeight.Bold
                ),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
              )
            }
          }
        }
      }

      if (filteredOfferings.isEmpty()) {
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            border = BorderStroke(1.dp, SoftBlueBorder)
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Text(
                text = if (offerings.isEmpty()) "No voluntary offerings recorded yet" else "No offerings in this filter",
                fontWeight = FontWeight.Bold,
                color = TextDeepNavy
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text("Member tithes and offerings submitted in the app will appear here.", color = TextSlate, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
      items(filteredOfferings, key = { it.transactionId }) { tx ->
        val (badgeBg, badgeFg, badgeLabel) = when (tx.status) {
          PaymentTransactionStatus.SUCCESS -> Triple(SuccessGreenContainer, SuccessGreen, "Verified")
          PaymentTransactionStatus.PENDING -> Triple(SoftAmberContainer, AccentAmber, "Pending Verification")
          PaymentTransactionStatus.FAILED -> Triple(ErrorRedContainer, ErrorRed, "Rejected")
        }
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
          border = BorderStroke(1.dp, if (tx.status == PaymentTransactionStatus.PENDING) AccentAmber else SoftBlueBorder)
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(tx.donorName, fontWeight = FontWeight.Bold, color = TextDeepNavy)
                Text("Category: ${tx.category.name.replace('_', ' ')}", style = MaterialTheme.typography.bodySmall.copy(color = ClassicChurchBlue))
                val refPart = if (tx.transactionReference.isNotBlank()) " • Ref: ${tx.transactionReference}" else ""
                Text("${tx.paymentMethod.name.replace('_', ' ')}$refPart", style = MaterialTheme.typography.labelSmall.copy(color = TextSlate))
                Text("ID: ${tx.receiptNumber} • ${tx.transactionDate}", style = MaterialTheme.typography.labelSmall.copy(color = TextSlate))
                if (tx.note.isNotBlank()) {
                  Text("Note: ${tx.note}", style = MaterialTheme.typography.labelSmall.copy(color = TextDeepNavy))
                }
              }
              Column(horizontalAlignment = Alignment.End) {
                Text("₹${tx.amount.toInt()}", fontWeight = FontWeight.Bold, color = TextDeepNavy, fontSize = 16.sp)
                Surface(
                  shape = RoundedCornerShape(4.dp),
                  color = badgeBg
                ) {
                  Text(badgeLabel, style = MaterialTheme.typography.labelSmall.copy(color = badgeFg, fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
              }
            }
            if (tx.status == PaymentTransactionStatus.PENDING) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    coroutineScope.launch {
                      financeRepository.verifyOfferingTransaction(tx.transactionId, approve = true)
                        .onSuccess { Toast.makeText(context, "Offering verified (${it.receiptNumber})", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, FriendlyErrorMessage.from(it, "Verification failed. Please try again."), Toast.LENGTH_LONG).show() }
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                  Text("Verify Paid", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                  onClick = {
                    coroutineScope.launch {
                      financeRepository.verifyOfferingTransaction(tx.transactionId, approve = false)
                        .onSuccess { Toast.makeText(context, "Offering marked rejected", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, FriendlyErrorMessage.from(it, "Action could not be completed. Please try again."), Toast.LENGTH_LONG).show() }
                    }
                  },
                  border = BorderStroke(1.dp, ErrorRed),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                  Text("Reject", color = ErrorRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
              }
            }
          }
        }
      }
    } else {
      // Month Switcher Bar
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
          border = BorderStroke(1.dp, SoftBlueBorder)
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              IconButton(
                onClick = {
                  val base = selectedMonthFilter.ifBlank { currentMonthKey }
                  selectedMonthFilter = FinanceCalendar.shiftMonthKey(base, -1)
                },
                modifier = Modifier.size(48.dp)
              ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Month", tint = ClassicChurchBlue)
              }
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  text = if (selectedMonthFilter.isBlank()) "All Months" else FinanceCalendar.monthYearFromKey(selectedMonthFilter),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
                )
                Text(
                  text = if (selectedMonthFilter == currentMonthKey) "Current Billing Cycle" else if (selectedMonthFilter.isBlank()) "Showing complete church ledger" else "Selected Month View",
                  style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue)
                )
              }
              IconButton(
                onClick = {
                  val base = selectedMonthFilter.ifBlank { currentMonthKey }
                  selectedMonthFilter = FinanceCalendar.shiftMonthKey(base, 1)
                },
                modifier = Modifier.size(48.dp)
              ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Month", tint = ClassicChurchBlue)
              }
            }

            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selectedMonthFilter.isBlank()) ClassicChurchBlue else CleanBackground,
                border = BorderStroke(1.dp, if (selectedMonthFilter.isBlank()) ClassicChurchBlue else SoftBlueBorder),
                modifier = Modifier.clickable { selectedMonthFilter = "" }
              ) {
                Text(
                  text = "All Months",
                  style = MaterialTheme.typography.labelSmall.copy(
                    color = if (selectedMonthFilter.isBlank()) TextWhite else TextDeepNavy,
                    fontWeight = FontWeight.Bold
                  ),
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
              }
              selectableMonthKeys.forEach { mKey ->
                val isSelected = selectedMonthFilter == mKey
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = if (isSelected) ClassicChurchBlue else CleanBackground,
                  border = BorderStroke(1.dp, if (isSelected) ClassicChurchBlue else SoftBlueBorder),
                  modifier = Modifier.clickable { selectedMonthFilter = mKey }
                ) {
                  Text(
                    text = FinanceCalendar.shortMonthLabelFromKey(mKey),
                    style = MaterialTheme.typography.labelSmall.copy(
                      color = if (isSelected) TextWhite else TextDeepNavy,
                      fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                  )
                }
              }
            }

            HorizontalDivider(color = SoftBlueBorder)

            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              DuesFilterOption.values().forEach { opt ->
                val selected = duesStatusFilter == opt
                Surface(
                  shape = RoundedCornerShape(20.dp),
                  color = if (selected) ClassicChurchBlue else SurfaceWhite,
                  border = BorderStroke(1.dp, if (selected) ClassicChurchBlue else SoftBlueBorder),
                  modifier = Modifier.clickable { duesStatusFilter = opt }
                ) {
                  Text(
                    text = opt.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                      color = if (selected) TextWhite else TextDeepNavy,
                      fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                  )
                }
              }
            }
          }
        }
      }

      item {
        val duesRate = churchConfig.monthlyDuesAmount.coerceAtLeast(0.0)
        Button(
          onClick = {
            isGeneratingDues = true
            coroutineScope.launch {
              val res = financeRepository.generateMonthlyFamilySubscriptions(
                members = members,
                amountDue = duesRate,
                monthKey = targetGenerateMonthKey,
                monthYear = targetGenerateMonthLabel
              )
              isGeneratingDues = false
              res.onSuccess { createdCount ->
                val msg = if (createdCount > 0) {
                  "Generated $createdCount family bill(s) for $targetGenerateMonthLabel"
                } else {
                  "All active families already have a bill for $targetGenerateMonthLabel"
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
              }.onFailure { err ->
                Toast.makeText(context, FriendlyErrorMessage.from(err, "Failed to generate family dues. Please try again."), Toast.LENGTH_LONG).show()
              }
            }
          },
          enabled = !isGeneratingDues && members.isNotEmpty(),
          colors = ButtonDefaults.buttonColors(containerColor = ClassicChurchBlue),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("generate_family_dues_button")
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = null,
            tint = TextWhite,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (isGeneratingDues) {
              "Generating $targetGenerateMonthLabel Bills..."
            } else {
              "Generate $targetGenerateMonthLabel Dues (₹${duesRate.toInt()} / Family)"
            },
            color = TextWhite,
            fontWeight = FontWeight.Bold
          )
        }
      }

      if (filteredSubscriptions.isEmpty()) {
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            border = BorderStroke(1.dp, SoftBlueBorder)
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Text(
                text = if (monthScopedSubscriptions.isEmpty()) {
                  "No family dues for ${if (selectedMonthFilter.isBlank()) "any month" else targetGenerateMonthLabel}"
                } else {
                  "No family bills match this filter"
                },
                fontWeight = FontWeight.Bold,
                color = TextDeepNavy
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = "Tap 'Generate $targetGenerateMonthLabel Dues' above to issue 1 bill per household.",
                color = TextSlate,
                style = MaterialTheme.typography.bodySmall
              )
            }
          }
        }
      }

      items(filteredSubscriptions, key = { it.subscriptionId }) { sub ->
        val effStatus = sub.effectiveStatus()
        val isPaid = effStatus == SubscriptionStatus.PAID
        val isWaived = effStatus == SubscriptionStatus.WAIVED
        val isPendingVerification = effStatus == SubscriptionStatus.PENDING_VERIFICATION
        val isOverdue = effStatus == SubscriptionStatus.OVERDUE
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
          border = BorderStroke(
            1.dp,
            when {
              isPendingVerification -> AccentAmber
              isOverdue -> ErrorRed
              else -> SoftBlueBorder
            }
          )
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = sub.familyName.ifBlank { sub.memberName },
                    fontWeight = FontWeight.Bold,
                    color = TextDeepNavy
                  )
                  Surface(shape = RoundedCornerShape(6.dp), color = SoftBlueContainer) {
                    Text(
                      text = "${sub.familyMemberCount.coerceAtLeast(1)} member(s)",
                      style = MaterialTheme.typography.labelSmall.copy(
                        color = ClassicChurchBlue,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                      ),
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                  }
                }
                Text("Head: ${sub.memberName} (${sub.membershipId}) • ${sub.resolvedMonthYear()}", style = MaterialTheme.typography.bodySmall.copy(color = TextSlate))
                if (sub.familyId.isNotBlank()) {
                  Text("Family ID: ${sub.familyId}", style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue))
                }
                when {
                  isPaid -> {
                    val payerSuffix = if (sub.paidByName.isNotBlank()) " by ${sub.paidByName}" else ""
                    Text("Verified Paid on ${sub.paidDate}$payerSuffix • ${sub.receiptNumber}", style = MaterialTheme.typography.labelSmall.copy(color = SuccessGreen))
                  }
                  isWaived -> {
                    Text("${sub.paidByName.ifBlank { "Waived by church office" }} • ${sub.paidDate}", style = MaterialTheme.typography.labelSmall.copy(color = ClassicChurchBlue))
                  }
                  isPendingVerification -> {
                    val payerLabel = sub.paidByName.ifBlank { sub.memberName }
                    val methodLabel = sub.paymentMethod.ifBlank { "UPI" }.replace('_', ' ')
                    val refLabel = sub.transactionReference.ifBlank { sub.receiptNumber }
                    Text(
                      text = "Submitted by $payerLabel ($methodLabel) • Ref: $refLabel",
                      style = MaterialTheme.typography.labelSmall.copy(color = AccentAmber, fontWeight = FontWeight.SemiBold)
                    )
                  }
                  else -> {
                    Text(
                      text = if (isOverdue) "OVERDUE (Due: ${sub.dueDate})" else "Due: ${sub.dueDate}",
                      style = MaterialTheme.typography.labelSmall.copy(color = ErrorRed, fontWeight = if (isOverdue) FontWeight.Bold else FontWeight.Normal)
                    )
                  }
                }
              }
              Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("₹${sub.amountDue.toInt()}", fontWeight = FontWeight.Bold, color = TextDeepNavy, fontSize = 16.sp)
                val (badgeBg, badgeFg, badgeLabel) = when (effStatus) {
                  SubscriptionStatus.PAID -> Triple(SuccessGreenContainer, SuccessGreen, "PAID")
                  SubscriptionStatus.WAIVED -> Triple(SoftBlueContainer, ClassicChurchBlue, "WAIVED")
                  SubscriptionStatus.PENDING_VERIFICATION -> Triple(SoftAmberContainer, AccentAmber, "VERIFY")
                  SubscriptionStatus.OVERDUE -> Triple(ErrorRedContainer, ErrorRed, "OVERDUE")
                  SubscriptionStatus.PENDING -> Triple(SoftAmberContainer, AccentAmber, "PENDING")
                }
                Surface(shape = RoundedCornerShape(4.dp), color = badgeBg) {
                  Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(color = badgeFg, fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { historyFamilySub = sub },
                border = BorderStroke(1.dp, SoftBlueBorder),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp)
              ) {
                Icon(imageVector = Icons.Default.History, contentDescription = "View Due History", tint = ClassicChurchBlue, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("History", color = ClassicChurchBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              }

              if (isPendingVerification) {
                Button(
                  onClick = {
                    coroutineScope.launch {
                      financeRepository.paySubscription(subscriptionId = sub.subscriptionId)
                        .onSuccess { Toast.makeText(context, "Verified & marked PAID (${it.receiptNumber})", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, FriendlyErrorMessage.from(it, "Verification failed. Please try again."), Toast.LENGTH_LONG).show() }
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                  Text("Verify Paid", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                  onClick = {
                    rejectionReasonText = "Payment reference could not be verified. Please verify UTR and resubmit."
                    rejectingSub = sub
                  },
                  border = BorderStroke(1.dp, ErrorRed),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                  Text("Reject", color = ErrorRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
              } else if (!isPaid && !isWaived) {
                Button(
                  onClick = {
                    coroutineScope.launch {
                      val res = financeRepository.paySubscription(
                        subscriptionId = sub.subscriptionId,
                        paidByName = "Pastor Office Cash Collection",
                        paymentMethod = "CASH_OFFLINE"
                      )
                      res.onSuccess {
                        Toast.makeText(context, "Marked family bill paid (${it.receiptNumber})", Toast.LENGTH_SHORT).show()
                      }.onFailure { err ->
                        Toast.makeText(context, FriendlyErrorMessage.from(err, "Failed to update payment. Please try again."), Toast.LENGTH_LONG).show()
                      }
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = ClassicChurchBlue, contentColor = TextWhite),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                  Text("Mark Paid (Cash)", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                OutlinedButton(
                  onClick = {
                    coroutineScope.launch {
                      financeRepository.waiveSubscription(sub.subscriptionId)
                        .onSuccess { Toast.makeText(context, "Monthly due marked WAIVED", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, FriendlyErrorMessage.from(it, "Unable to waive due right now."), Toast.LENGTH_LONG).show() }
                    }
                  },
                  border = BorderStroke(1.dp, ClassicChurchBlue),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.heightIn(min = 48.dp)
                ) {
                  Text("Waive", color = ClassicChurchBlue, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
              }
            }
          }
        }
      }
    }
  }
}
