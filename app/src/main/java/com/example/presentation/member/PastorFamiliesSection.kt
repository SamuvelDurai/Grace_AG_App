package com.example.presentation.member

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BelieverMember
import com.example.core.model.Family
import com.example.core.model.FamilyMemberEntry
import com.example.core.model.SubscriptionStatus
import com.example.core.util.ProfilePhotoHelper
import com.example.data.family.FamilyRepository
import com.example.data.member.MemberRepository
import com.example.presentation.common.MemberAvatar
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

/**
 * Counts how many family documents are empty or duplicate solo households
 * belonging to believers who are already linked into another shared household.
 */
fun countDuplicateOrEmptyFamilies(allFamilies: List<Family>): Int {
  val uidToFams = mutableMapOf<String, MutableList<Family>>()
  allFamilies.forEach { fam ->
    val uids = (fam.linkedMemberUids + fam.headUid).filter { it.isNotBlank() }.distinct()
    uids.forEach { uid -> uidToFams.getOrPut(uid) { mutableListOf() }.add(fam) }
  }
  val removableIds = mutableSetOf<String>()
  allFamilies.forEach { fam ->
    if (fam.headUid.isBlank() && fam.linkedMemberUids.isEmpty() && fam.dependentMembers.isEmpty()) {
      removableIds.add(fam.familyId)
    }
  }
  uidToFams.forEach { (uid, fams) ->
    if (fams.size < 2) return@forEach
    val best = FamilyRepository.resolveBestFamilyForMember(fams, uid) ?: return@forEach
    fams.filter { it.familyId != best.familyId }.forEach { other ->
      val otherLinked = other.linkedMemberUids.filter { it.isNotBlank() && it != uid }.distinct()
      val otherDeps = other.dependentMembers.filterNot { it.linkedUid == uid }
      if (otherLinked.isEmpty() && otherDeps.isEmpty()) {
        removableIds.add(other.familyId)
      }
    }
  }
  return removableIds.size
}

@Composable
fun PastorFamiliesTabContent(
  allFamilies: List<Family>,
  members: List<BelieverMember>,
  memberPhotoByUid: Map<String, String>,
  searchQuery: String,
  churchId: String,
  memberRepository: MemberRepository,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  var connectingFamily by remember { mutableStateOf<Family?>(null) }
  var editingRoleContext by remember { mutableStateOf<Pair<Family, FamilyMemberEntry>?>(null) }
  var deletingFamily by remember { mutableStateOf<Family?>(null) }
  var isCleaningDuplicates by remember { mutableStateOf(false) }

  val duplicateCount = remember(allFamilies) { countDuplicateOrEmptyFamilies(allFamilies) }

  val filteredFamilies = remember(allFamilies, searchQuery) {
    val q = searchQuery.trim()
    val sorted = allFamilies.sortedByDescending { it.totalHouseholdCount() }
    if (q.isBlank()) {
      sorted
    } else {
      sorted.filter { fam ->
        fam.resolvedFamilyName().contains(q, ignoreCase = true) ||
          fam.familyId.contains(q, ignoreCase = true) ||
          fam.headName.contains(q, ignoreCase = true) ||
          fam.headPhone.contains(q) ||
          fam.dependentMembers.any {
            it.name.contains(q, ignoreCase = true) ||
              it.phoneNumber.contains(q) ||
              it.membershipId.contains(q, ignoreCase = true)
          }
      }
    }
  }

  if (connectingFamily != null) {
    val targetFam = connectingFamily!!
    val headMember = members.firstOrNull { it.uid == targetFam.headUid }
    ConnectFamilyMemberDialog(
      churchId = churchId,
      memberRepository = memberRepository,
      existingLinkedUids = (targetFam.linkedMemberUids + targetFam.headUid).filter { it.isNotBlank() }.distinct(),
      availableMembersForPicker = members,
      allowHeadAssignment = true,
      onDismiss = { connectingFamily = null },
      onConnectBeliever = { targetMember, role, makeHead ->
        coroutineScope.launch {
          val res = memberRepository.familyRepository.connectBelieverToFamily(
            familyId = targetFam.familyId,
            targetMember = targetMember,
            relationshipRole = role,
            makeHead = makeHead,
            defaultHeadMember = headMember
          )
          connectingFamily = null
          res.onSuccess {
            Toast.makeText(context, "${targetMember.fullName} connected to ${targetFam.resolvedFamilyName()} as $role", Toast.LENGTH_SHORT).show()
          }.onFailure { err ->
            Toast.makeText(context, com.example.core.util.FriendlyErrorMessage.from(err, "Failed to connect believer. Please try again."), Toast.LENGTH_LONG).show()
          }
        }
      },
      onAddManualDependent = { entry ->
        coroutineScope.launch {
          val res = memberRepository.familyRepository.addDependentMember(targetFam.familyId, entry)
          connectingFamily = null
          res.onSuccess {
            Toast.makeText(context, "${entry.name} added to ${targetFam.resolvedFamilyName()}", Toast.LENGTH_SHORT).show()
          }.onFailure { err ->
            Toast.makeText(context, com.example.core.util.FriendlyErrorMessage.from(err, "Failed to add family member. Please try again."), Toast.LENGTH_LONG).show()
          }
        }
      }
    )
  }

  if (editingRoleContext != null) {
    val (fam, entry) = editingRoleContext!!
    EditFamilyMemberRoleDialog(
      entry = entry,
      allowPromoteToHead = true,
      onDismiss = { editingRoleContext = null },
      onSaveRole = { newRole, promote ->
        coroutineScope.launch {
          val res = memberRepository.familyRepository.updateMemberRoleInFamily(
            familyId = fam.familyId,
            entryIdOrUid = entry.id,
            newRole = newRole,
            promoteToHead = promote
          )
          editingRoleContext = null
          res.onSuccess {
            Toast.makeText(context, "${entry.name}'s role updated to $newRole", Toast.LENGTH_SHORT).show()
          }.onFailure { err ->
            Toast.makeText(context, com.example.core.util.FriendlyErrorMessage.from(err, "Failed to update role. Please try again."), Toast.LENGTH_LONG).show()
          }
        }
      }
    )
  }

  if (deletingFamily != null) {
    val fam = deletingFamily!!
    AlertDialog(
      onDismissRequest = { deletingFamily = null },
      containerColor = SurfaceWhite,
      title = {
        Text(
          text = "Delete ${fam.resolvedFamilyName()}?",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
        )
      },
      text = {
        Text(
          text = "This removes the household record (${fam.familyId}) from the church directory. Individual believer accounts remain intact and can be linked to another family anytime.",
          style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
        )
      },
      confirmButton = {
        Button(
          onClick = {
            coroutineScope.launch {
              val res = memberRepository.familyRepository.deleteFamily(fam.familyId)
              deletingFamily = null
              res.onSuccess {
                Toast.makeText(context, "Deleted household ${fam.resolvedFamilyName()}", Toast.LENGTH_SHORT).show()
              }.onFailure { err ->
                Toast.makeText(context, com.example.core.util.FriendlyErrorMessage.from(err, "Failed to delete family. Please try again."), Toast.LENGTH_LONG).show()
              }
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = TextWhite),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("Delete Household", color = TextWhite, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = { deletingFamily = null },
          border = BorderStroke(1.dp, SoftBlueBorder),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextDeepNavy),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("Cancel", color = TextDeepNavy, fontWeight = FontWeight.SemiBold)
        }
      }
    )
  }

  LazyColumn(
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = modifier
      .fillMaxSize()
      .testTag("pastor_families_list")
  ) {
    if (duplicateCount > 0) {
      item {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = SoftAmberContainer,
          border = BorderStroke(1.dp, ClassicChurchBlue.copy(alpha = 0.25f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("pastor_duplicate_families_banner")
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text(
              text = "$duplicateCount duplicate solo family record(s) found",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
            )
            Text(
              text = "Some members already belong to a shared household but still have an old empty solo family record. Clean them up in one tap to keep directory counts and monthly dues accurate.",
              style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
            )
            Button(
              onClick = {
                isCleaningDuplicates = true
                coroutineScope.launch {
                  val res = memberRepository.familyRepository.cleanupDuplicateFamilies(churchId)
                  isCleaningDuplicates = false
                  res.onSuccess { count ->
                    Toast.makeText(context, "Cleaned up $count duplicate/empty family record(s)!", Toast.LENGTH_LONG).show()
                  }.onFailure { err ->
                    Toast.makeText(context, com.example.core.util.FriendlyErrorMessage.from(err, "Cleanup failed. Please try again."), Toast.LENGTH_LONG).show()
                  }
                }
              },
              enabled = !isCleaningDuplicates,
              colors = ButtonDefaults.buttonColors(containerColor = ClassicChurchBlue, contentColor = TextWhite),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("pastor_cleanup_duplicates_button")
            ) {
              if (isCleaningDuplicates) {
                CircularProgressIndicator(color = TextWhite, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
              } else {
                Icon(imageVector = Icons.Default.CleaningServices, contentDescription = null, tint = TextWhite, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Clean Duplicate Families ($duplicateCount)", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              }
            }
          }
        }
      }
    }

    if (filteredFamilies.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = if (searchQuery.isBlank()) "No church households created yet." else "No families match '$searchQuery'.",
            color = TextSlate
          )
        }
      }
    }

    items(filteredFamilies, key = { it.familyId }) { fam ->
      val headMember = members.firstOrNull { it.uid == fam.headUid }
      val headPhoto = ProfilePhotoHelper.resolvePhotoUrl(headMember?.profilePhotoUrl, memberPhotoByUid[fam.headUid])
      val rosterEntries = fam.dependentMembers.filterNot {
        it.linkedUid.isNotBlank() && it.linkedUid == fam.headUid
      }
      val totalCount = fam.totalHouseholdCount()
      val isSolo = totalCount <= 1

      Card(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("pastor_family_card_${fam.familyId}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, SoftBlueBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .size(38.dp)
                  .clip(CircleShape)
                  .background(SoftBlueContainer),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.FamilyRestroom,
                  contentDescription = null,
                  tint = ClassicChurchBlue,
                  modifier = Modifier.size(20.dp)
                )
              }
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text(
                  text = fam.resolvedFamilyName(),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = TextDeepNavy)
                )
                Text(
                  text = "${fam.familyId} • $totalCount member(s)",
                  style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
                )
              }
            }
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = if (fam.sharedSubscriptionStatus == SubscriptionStatus.PAID) SuccessGreenContainer else SoftBlueContainer
            ) {
              Text(
                text = if (fam.sharedSubscriptionStatus == SubscriptionStatus.PAID) "PAID" else if (isSolo) "SOLO" else "PENDING",
                color = if (fam.sharedSubscriptionStatus == SubscriptionStatus.PAID) SuccessGreen else ClassicChurchBlue,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
              )
            }
          }

          // Head Row
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = SoftBlueContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, SoftBlueBorder),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              MemberAvatar(
                photoUrl = headPhoto,
                displayName = fam.headName.ifBlank { "Household Head" },
                size = 36.dp
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = fam.headName.ifBlank { "Unassigned Head" },
                  fontWeight = FontWeight.Bold,
                  color = TextDeepNavy,
                  fontSize = 13.sp
                )
                if (fam.headPhone.isNotBlank()) {
                  Text(text = fam.headPhone, color = TextSlate, fontSize = 11.sp)
                }
              }
              Surface(shape = RoundedCornerShape(6.dp), color = ClassicChurchBlue) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                  Icon(imageVector = Icons.Default.Star, contentDescription = null, tint = TextWhite, modifier = Modifier.size(11.dp))
                  Spacer(modifier = Modifier.width(3.dp))
                  Text("HEAD", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                }
              }
            }
          }

          // Connected / Dependent Members
          rosterEntries.forEach { entry ->
            val entryPhoto = ProfilePhotoHelper.resolvePhotoUrl(entry.profilePhotoUrl, memberPhotoByUid[entry.linkedUid])
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = CleanBackground,
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                MemberAvatar(
                  photoUrl = entryPhoto,
                  displayName = entry.name,
                  size = 32.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = entry.name,
                    fontWeight = FontWeight.SemiBold,
                    color = TextDeepNavy,
                    fontSize = 13.sp
                  )
                  val details = listOfNotNull(
                    entry.relationship.takeIf { it.isNotBlank() },
                    entry.membershipId.takeIf { it.isNotBlank() },
                    entry.phoneNumber.takeIf { it.isNotBlank() }
                  ).joinToString(" • ")
                  if (details.isNotBlank()) {
                    Text(details, color = TextSlate, fontSize = 11.sp)
                  }
                }
                IconButton(
                  onClick = { editingRoleContext = fam to entry },
                  modifier = Modifier.size(44.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Change role for ${entry.name}",
                    tint = ClassicChurchBlue,
                    modifier = Modifier.size(17.dp)
                  )
                }
                IconButton(
                  onClick = {
                    coroutineScope.launch {
                      val res = memberRepository.familyRepository.removeDependentMember(fam.familyId, entry.id)
                      res.onSuccess {
                        Toast.makeText(context, "${entry.name} removed from ${fam.resolvedFamilyName()}", Toast.LENGTH_SHORT).show()
                      }.onFailure { err ->
                        Toast.makeText(context, com.example.core.util.FriendlyErrorMessage.from(err, "Failed to remove member. Please try again."), Toast.LENGTH_SHORT).show()
                      }
                    }
                  },
                  modifier = Modifier.size(44.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove ${entry.name}",
                    tint = ErrorRed,
                    modifier = Modifier.size(17.dp)
                  )
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedButton(
              onClick = { connectingFamily = fam },
              border = BorderStroke(1.dp, ClassicChurchBlue),
              colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = ClassicChurchBlue),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
            ) {
              Icon(imageVector = Icons.Default.Link, contentDescription = null, tint = ClassicChurchBlue, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Connect Member", color = ClassicChurchBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(
              onClick = { deletingFamily = fam },
              border = BorderStroke(1.dp, ErrorRed),
              colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = ErrorRed),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.heightIn(min = 48.dp)
            ) {
              Icon(imageVector = Icons.Default.DeleteForever, contentDescription = "Delete family", tint = ErrorRed, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Delete", color = ErrorRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
          }
        }
      }
    }
  }
}
