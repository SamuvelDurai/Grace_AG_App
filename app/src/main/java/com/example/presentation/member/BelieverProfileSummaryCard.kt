package com.example.presentation.member

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.BelieverMember
import com.example.core.model.UserProfile
import com.example.presentation.common.MemberAvatar
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.CleanBackground
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.SoftAmberContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BelieverProfileSummaryCard(
  userProfile: UserProfile,
  member: BelieverMember,
  onEditProfile: () -> Unit,
  modifier: Modifier = Modifier
) {
  val displayName = member.fullName.ifBlank { userProfile.displayName.ifBlank { "Church Member" } }
  val resolvedPhone = member.phoneNumber.ifBlank { userProfile.phoneNumber }
  val resolvedEmail = member.email.ifBlank { userProfile.email }
  val resolvedPhoto = member.profilePhotoUrl.ifBlank { userProfile.photoUrl }
  val resolvedAddress = member.formattedAddressWithPincode()
  val resolvedMarital = member.maritalStatus.ifBlank { "SINGLE" }
  val maritalLabel = when (resolvedMarital.uppercase()) {
    "MARRIED" -> "Married"
    "WIDOWED" -> "Widowed"
    else -> "Single"
  }
  val resolvedBaptism = member.baptismStatus.ifBlank { "NOT_BAPTIZED" }.replace('_', ' ')
  val hasIncompleteProfile = member.occupation.isBlank() ||
    member.pincode.isBlank() ||
    member.address.isBlank() ||
    member.dateOfBirth.isBlank() ||
    member.gender.isBlank() ||
    !member.acceptedChurchDoctrine ||
    !member.committedToTitheOffering

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("believer_full_profile_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      // Top Identity Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        MemberAvatar(
          photoUrl = resolvedPhoto,
          displayName = displayName,
          size = 64.dp,
          onClick = onEditProfile
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = displayName,
            style = MaterialTheme.typography.titleLarge.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = SoftBlueContainer
          ) {
            Text(
              text = stringResource(id = R.string.membership_id_label, member.membershipId.ifBlank { "Pending ID" }),
              style = MaterialTheme.typography.bodySmall.copy(
                color = ClassicChurchBlue,
                fontWeight = FontWeight.Bold
              ),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
          }
          if (member.occupation.isNotBlank()) {
            Text(
              text = member.occupation,
              style = MaterialTheme.typography.bodySmall.copy(color = TextSlate, fontWeight = FontWeight.Medium)
            )
          }
        }
      }

      // Callout for previous users missing registration fields
      if (hasIncompleteProfile) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = SoftAmberContainer,
          border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Info,
              contentDescription = null,
              tint = AccentAmber,
              modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
            )
            Text(
              text = "Some registration details are not filled in yet. Tap Update Full Profile below to add your photo, address, pincode, family, baptism, ministry & commitment details.",
              style = MaterialTheme.typography.bodySmall.copy(color = TextDeepNavy, lineHeight = 18.sp)
            )
          }
        }
      }

      // Prominent Edit Full Profile Button
      Button(
        onClick = onEditProfile,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = ClassicChurchBlue,
          contentColor = TextWhite
        ),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("profile_update_full_button")
      ) {
        Icon(
          imageVector = Icons.Default.Edit,
          contentDescription = null,
          tint = TextWhite,
          modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = if (hasIncompleteProfile) "Complete / Update Full Profile" else "Edit Full Profile Details",
          color = TextWhite,
          fontWeight = FontWeight.Bold
        )
      }

      HorizontalDivider(color = SoftBlueBorder)

      // 1. Personal & Residential Details
      ProfileSectionHeader(icon = Icons.Default.Person, title = "Personal & Residential Information")
      ProfileDetailGrid {
        ProfileInfoRow("Mobile Number", resolvedPhone)
        ProfileInfoRow("Email Address", resolvedEmail)
        ProfileInfoRow("Date of Birth", member.dateOfBirth)
        ProfileInfoRow("Gender", member.gender)
        ProfileInfoRow("Occupation", member.occupation)
        ProfileInfoRow("Residential Address", resolvedAddress)
        if (member.pincode.isNotBlank()) {
          ProfileInfoRow("Pincode", member.pincode)
        }
      }

      HorizontalDivider(color = SoftBlueBorder)

      // 2. Marital Status & Children
      ProfileSectionHeader(icon = Icons.Default.FamilyRestroom, title = "Marital Status, Children & Parents")
      ProfileDetailGrid {
        ProfileInfoRow("Marital Status", maritalLabel)
        if (resolvedMarital.equals("MARRIED", ignoreCase = true) || member.spouseName.isNotBlank()) {
          ProfileInfoRow("Spouse Name", member.spouseName)
          if (member.weddingAnniversary.isNotBlank()) {
            ProfileInfoRow("Wedding Anniversary", member.weddingAnniversary)
          }
        }
        val effectiveChildrenCount = maxOf(member.childrenCount, member.children.size)
        if (resolvedMarital != "SINGLE" || effectiveChildrenCount > 0) {
          ProfileInfoRow("Children Count", effectiveChildrenCount.toString())
        }
        if (member.children.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
              text = "Children Details",
              style = MaterialTheme.typography.labelMedium.copy(color = TextSlate, fontWeight = FontWeight.SemiBold)
            )
            member.children.forEachIndexed { idx, child ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = CleanBackground,
                border = BorderStroke(1.dp, SoftBlueBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = child.name.ifBlank { "Child ${idx + 1}" },
                      style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = TextDeepNavy
                      )
                    )
                    val meta = listOfNotNull(
                      child.gender.takeIf { it.isNotBlank() },
                      child.dateOfBirth.takeIf { it.isNotBlank() }?.let { "DOB: $it" }
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                      Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
                      )
                    }
                  }
                }
              }
            }
          }
        }
        ProfileInfoRow("Father's Name", member.fatherName)
        ProfileInfoRow("Mother's Name", member.motherName)
        ProfileInfoRow("Parents' Contact", member.parentsPhone)
      }

      HorizontalDivider(color = SoftBlueBorder)

      // 3. Baptism & Spiritual Details
      ProfileSectionHeader(icon = Icons.Default.WaterDrop, title = "Baptism & Spiritual Record")
      ProfileDetailGrid {
        ProfileInfoRow("Water Baptism", resolvedBaptism)
        if (member.baptismDate.isNotBlank()) {
          ProfileInfoRow("Baptism Date", member.baptismDate)
        }
        if (member.baptismPlace.isNotBlank()) {
          ProfileInfoRow("Baptism Place", member.baptismPlace)
        }
        if (member.baptizedBy.isNotBlank()) {
          ProfileInfoRow("Baptized By", member.baptizedBy)
        }
        ProfileInfoRow(
          "Holy Spirit Baptism",
          if (member.holySpiritBaptized) "Yes — Received" else "Not specified"
        )
      }

      HorizontalDivider(color = SoftBlueBorder)

      // 4. Fellowship & Volunteer Groups
      ProfileSectionHeader(icon = Icons.Default.Groups, title = "Fellowship & Volunteer Groups")
      if (member.volunteeredGroups.isNotEmpty()) {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          member.volunteeredGroups.forEach { groupName ->
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = SoftBlueContainer,
              border = BorderStroke(1.dp, SoftBlueBorder)
            ) {
              Text(
                text = groupName,
                style = MaterialTheme.typography.labelMedium.copy(
                  color = ClassicChurchBlue,
                  fontWeight = FontWeight.SemiBold
                ),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
              )
            }
          }
        }
      } else {
        Text(
          text = "No volunteer groups selected yet",
          style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
        )
      }
      if (member.ministryGroup.isNotBlank()) {
        ProfileInfoRow("Care Cell / Ministry Note", member.ministryGroup)
      }

      HorizontalDivider(color = SoftBlueBorder)

      // 5. Church Doctrine & Stewardship Commitments
      ProfileSectionHeader(icon = Icons.Default.VerifiedUser, title = "Church Doctrine & Stewardship Commitments")
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CommitmentBadgeRow("Church Doctrine & Statement of Faith", member.acceptedChurchDoctrine)
        CommitmentBadgeRow("Worship Fellowship & Church Discipline", member.acceptedChurchDiscipline)
        CommitmentBadgeRow("Tithe & Freewill Offering Commitment", member.committedToTitheOffering)
        CommitmentBadgeRow("Monthly Family Subscription Support", member.committedToMonthlyDues)
      }
    }
  }
}

@Composable
private fun ProfileSectionHeader(
  icon: ImageVector,
  title: String
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Box(
      modifier = Modifier
        .size(28.dp)
        .clip(CircleShape)
        .background(SoftBlueContainer),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = ClassicChurchBlue,
        modifier = Modifier.size(16.dp)
      )
    }
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall.copy(
        fontWeight = FontWeight.Bold,
        color = TextDeepNavy
      )
    )
  }
}

@Composable
private fun ProfileDetailGrid(content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    content()
  }
}

@Composable
private fun ProfileInfoRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall.copy(
        color = TextSlate,
        fontWeight = FontWeight.Medium
      ),
      modifier = Modifier.weight(0.44f)
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = value.ifBlank { "Not added yet" },
      style = MaterialTheme.typography.bodySmall.copy(
        color = if (value.isBlank()) TextMuted else TextDeepNavy,
        fontWeight = if (value.isBlank()) FontWeight.Normal else FontWeight.SemiBold
      ),
      modifier = Modifier.weight(0.56f)
    )
  }
}

@Composable
private fun CommitmentBadgeRow(label: String, accepted: Boolean) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = if (accepted) SuccessGreenContainer else CleanBackground,
    border = BorderStroke(1.dp, if (accepted) SuccessGreen.copy(alpha = 0.45f) else SoftBlueBorder),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Icon(
        imageVector = if (accepted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (accepted) SuccessGreen else TextMuted,
        modifier = Modifier.size(18.dp)
      )
      Text(
        text = label,
        style = MaterialTheme.typography.bodySmall.copy(
          color = if (accepted) TextDeepNavy else TextSlate,
          fontWeight = if (accepted) FontWeight.SemiBold else FontWeight.Normal
        ),
        modifier = Modifier.weight(1f)
      )
      Text(
        text = if (accepted) "Accepted" else "Pending",
        style = MaterialTheme.typography.labelSmall.copy(
          color = if (accepted) SuccessGreen else TextMuted,
          fontWeight = FontWeight.Bold
        )
      )
    }
  }
}
