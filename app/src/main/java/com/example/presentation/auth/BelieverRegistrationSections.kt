package com.example.presentation.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ChildEntry
import com.example.core.model.VOLUNTEER_FELLOWSHIP_GROUPS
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

@Composable
fun RegistrationSectionCard(
  stepNumber: Int,
  title: String,
  subtitle: String? = null,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Box(
          modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(ClassicChurchBlue),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = stepNumber.toString(),
            color = TextWhite,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          if (!subtitle.isNullOrBlank()) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
            )
          }
        }
      }
      content()
    }
  }
}

@Composable
fun MaritalAndChildrenSection(
  maritalStatus: String,
  onMaritalStatusChange: (String) -> Unit,
  spouseName: String,
  onSpouseNameChange: (String) -> Unit,
  weddingAnniversary: String,
  onWeddingAnniversaryChange: (String) -> Unit,
  childrenCount: Int,
  onChildrenCountChange: (Int) -> Unit,
  children: List<ChildEntry>,
  onUpdateChild: (Int, ChildEntry) -> Unit,
  fieldColors: TextFieldColors
) {
  RegistrationSectionCard(
    stepNumber = 2,
    title = "Marital Status & Children",
    subtitle = "Provide spouse and children details if married"
  ) {
    Text(
      text = "Are you married? *",
      style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        color = TextDeepNavy
      )
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(
        "SINGLE" to "Single (No)",
        "MARRIED" to "Married (Yes)",
        "WIDOWED" to "Widowed"
      ).forEach { (statusKey, label) ->
        val selected = maritalStatus == statusKey
        FilterChip(
          selected = selected,
          onClick = { onMaritalStatusChange(statusKey) },
          label = {
            Text(
              text = label,
              color = if (selected) TextWhite else TextDeepNavy,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              fontSize = 12.sp
            )
          },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ClassicChurchBlue,
            selectedLabelColor = TextWhite,
            containerColor = SurfaceWhite,
            labelColor = TextDeepNavy
          ),
          border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = SoftBlueBorder,
            selectedBorderColor = ClassicChurchBlue
          ),
          modifier = Modifier.testTag("reg_marital_${statusKey.lowercase()}")
        )
      }
    }

    AnimatedVisibility(visible = maritalStatus == "MARRIED") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = spouseName,
          onValueChange = onSpouseNameChange,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_spouse_name_input"),
          label = { Text("Spouse Full Name *", color = TextSlate) },
          placeholder = { Text("Enter spouse's full name", color = TextMuted) },
          singleLine = true,
          colors = fieldColors
        )

        OutlinedTextField(
          value = weddingAnniversary,
          onValueChange = onWeddingAnniversaryChange,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_anniversary_input"),
          label = { Text("Wedding Anniversary (Optional)", color = TextSlate) },
          placeholder = { Text("DD/MM/YYYY", color = TextMuted) },
          singleLine = true,
          colors = fieldColors
        )
      }
    }

    AnimatedVisibility(visible = maritalStatus == "MARRIED" || maritalStatus == "WIDOWED") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(color = SoftBlueBorder)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "How many children do you have?",
              style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                color = TextDeepNavy
              )
            )
            Text(
              text = "Select count to enter each child's name, gender & DOB",
              style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Surface(
              shape = CircleShape,
              color = SoftBlueContainer,
              border = BorderStroke(1.dp, SoftBlueBorder)
            ) {
              IconButton(
                onClick = { onChildrenCountChange((childrenCount - 1).coerceAtLeast(0)) },
                enabled = childrenCount > 0,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("reg_children_minus")
              ) {
                Icon(
                  imageVector = Icons.Default.Remove,
                  contentDescription = "Decrease children count",
                  tint = if (childrenCount > 0) ClassicChurchBlue else TextMuted
                )
              }
            }
            Text(
              text = childrenCount.toString(),
              style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = TextDeepNavy
              ),
              modifier = Modifier
                .padding(horizontal = 8.dp)
                .testTag("reg_children_count_label")
            )
            Surface(
              shape = CircleShape,
              color = ClassicChurchBlue
            ) {
              IconButton(
                onClick = { onChildrenCountChange((childrenCount + 1).coerceAtMost(10)) },
                enabled = childrenCount < 10,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("reg_children_plus")
              ) {
                Icon(
                  imageVector = Icons.Default.Add,
                  contentDescription = "Increase children count",
                  tint = TextWhite
                )
              }
            }
          }
        }

        // Quick count chips (0 to 5)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          (0..5).forEach { countOption ->
            val selected = childrenCount == countOption
            FilterChip(
              selected = selected,
              onClick = { onChildrenCountChange(countOption) },
              label = {
                Text(
                  text = countOption.toString(),
                  color = if (selected) TextWhite else TextDeepNavy,
                  fontWeight = FontWeight.Bold
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = ClassicChurchBlue,
                selectedLabelColor = TextWhite,
                containerColor = SurfaceWhite,
                labelColor = TextDeepNavy
              ),
              border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = SoftBlueBorder,
                selectedBorderColor = ClassicChurchBlue
              ),
              modifier = Modifier.testTag("reg_children_quick_$countOption")
            )
          }
        }

        if (childrenCount > 0) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (index in 0 until childrenCount) {
              val child = children.getOrElse(index) { ChildEntry(id = "child_${index + 1}") }
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = CleanBackground,
                border = BorderStroke(1.dp, SoftBlueBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                  Text(
                    text = "Child ${index + 1} Details",
                    style = MaterialTheme.typography.labelLarge.copy(
                      fontWeight = FontWeight.Bold,
                      color = ClassicChurchBlue
                    )
                  )
                  OutlinedTextField(
                    value = child.name,
                    onValueChange = { onUpdateChild(index, child.copy(name = it)) },
                    modifier = Modifier
                      .fillMaxWidth()
                      .testTag("reg_child_${index}_name"),
                    label = { Text("Child ${index + 1} Full Name *", color = TextSlate) },
                    singleLine = true,
                    colors = fieldColors
                  )
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    Text(
                      text = "Gender *:",
                      style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = TextDeepNavy
                      )
                    )
                    listOf("Male", "Female").forEach { gOption ->
                      val isSelected = child.gender == gOption
                      FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateChild(index, child.copy(gender = gOption)) },
                        label = {
                          Text(
                            text = gOption,
                            color = if (isSelected) TextWhite else TextDeepNavy,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                          )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                          selectedContainerColor = ClassicChurchBlue,
                          selectedLabelColor = TextWhite,
                          containerColor = SurfaceWhite,
                          labelColor = TextDeepNavy
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                          enabled = true,
                          selected = isSelected,
                          borderColor = SoftBlueBorder,
                          selectedBorderColor = ClassicChurchBlue
                        ),
                        modifier = Modifier.testTag("reg_child_${index}_gender_${gOption.lowercase()}")
                      )
                    }
                  }
                  OutlinedTextField(
                    value = child.dateOfBirth,
                    onValueChange = { onUpdateChild(index, child.copy(dateOfBirth = it)) },
                    modifier = Modifier
                      .fillMaxWidth()
                      .testTag("reg_child_${index}_dob"),
                    label = { Text("Child ${index + 1} Date of Birth (DD/MM/YYYY) *", color = TextSlate) },
                    placeholder = { Text("DD/MM/YYYY", color = TextMuted) },
                    singleLine = true,
                    colors = fieldColors
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun ParentsDetailsSection(
  fatherName: String,
  onFatherNameChange: (String) -> Unit,
  motherName: String,
  onMotherNameChange: (String) -> Unit,
  parentsPhone: String,
  onParentsPhoneChange: (String) -> Unit,
  fieldColors: TextFieldColors
) {
  RegistrationSectionCard(
    stepNumber = 3,
    title = "Parents' Details",
    subtitle = "Father and mother information for pastoral family records"
  ) {
    OutlinedTextField(
      value = fatherName,
      onValueChange = onFatherNameChange,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("reg_father_name_input"),
      label = { Text("Father's Full Name", color = TextSlate) },
      singleLine = true,
      colors = fieldColors
    )

    OutlinedTextField(
      value = motherName,
      onValueChange = onMotherNameChange,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("reg_mother_name_input"),
      label = { Text("Mother's Full Name", color = TextSlate) },
      singleLine = true,
      colors = fieldColors
    )

    OutlinedTextField(
      value = parentsPhone,
      onValueChange = onParentsPhoneChange,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("reg_parents_phone_input"),
      label = { Text("Parents' Contact Number (Optional)", color = TextSlate) },
      placeholder = { Text("+91 9876543210", color = TextMuted) },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
      singleLine = true,
      colors = fieldColors
    )
  }
}

@Composable
fun BaptismDetailsSection(
  baptismStatus: String,
  onBaptismStatusChange: (String) -> Unit,
  baptismDate: String,
  onBaptismDateChange: (String) -> Unit,
  baptismPlace: String,
  onBaptismPlaceChange: (String) -> Unit,
  baptizedBy: String,
  onBaptizedByChange: (String) -> Unit,
  holySpiritBaptized: Boolean,
  onHolySpiritBaptizedChange: (Boolean) -> Unit,
  fieldColors: TextFieldColors
) {
  RegistrationSectionCard(
    stepNumber = 4,
    title = "Baptism Details",
    subtitle = "Water baptism and Holy Spirit baptism testimony"
  ) {
    Text(
      text = "Water Baptism Status *",
      style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        color = TextDeepNavy
      )
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(
        "BAPTIZED" to "Baptized",
        "NOT_BAPTIZED" to "Not Yet",
        "PENDING" to "Requested"
      ).forEach { (value, label) ->
        val selected = baptismStatus == value
        FilterChip(
          selected = selected,
          onClick = { onBaptismStatusChange(value) },
          label = {
            Text(
              text = label,
              color = if (selected) TextWhite else TextDeepNavy,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
          },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ClassicChurchBlue,
            selectedLabelColor = TextWhite,
            containerColor = SurfaceWhite,
            labelColor = TextDeepNavy
          ),
          border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = SoftBlueBorder,
            selectedBorderColor = ClassicChurchBlue
          ),
          modifier = Modifier.testTag("reg_baptism_${value.lowercase()}")
        )
      }
    }

    AnimatedVisibility(visible = baptismStatus == "BAPTIZED") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = baptismDate,
          onValueChange = onBaptismDateChange,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_baptism_date_input"),
          label = { Text("Water Baptism Date (Optional)", color = TextSlate) },
          placeholder = { Text("DD/MM/YYYY", color = TextMuted) },
          singleLine = true,
          colors = fieldColors
        )
        OutlinedTextField(
          value = baptismPlace,
          onValueChange = onBaptismPlaceChange,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_baptism_place_input"),
          label = { Text("Baptism Church / Place (Optional)", color = TextSlate) },
          singleLine = true,
          colors = fieldColors
        )
        OutlinedTextField(
          value = baptizedBy,
          onValueChange = onBaptizedByChange,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reg_baptized_by_input"),
          label = { Text("Baptized By Pastor (Optional)", color = TextSlate) },
          singleLine = true,
          colors = fieldColors
        )
      }
    }

    CommitmentCheckRow(
      checked = holySpiritBaptized,
      onCheckedChange = onHolySpiritBaptizedChange,
      title = "Baptized in the Holy Spirit",
      description = "Tick if you have received the Baptism in the Holy Spirit",
      testTagName = "reg_holy_spirit_baptism_check"
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FellowshipVolunteerSection(
  selectedGroups: List<String>,
  onToggleGroup: (String) -> Unit,
  customMinistryNote: String,
  onCustomMinistryNoteChange: (String) -> Unit,
  fieldColors: TextFieldColors
) {
  RegistrationSectionCard(
    stepNumber = 5,
    title = "Fellowship & Volunteer Groups",
    subtitle = "Select church ministries or fellowship teams you wish to join"
  ) {
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      VOLUNTEER_FELLOWSHIP_GROUPS.forEach { groupName ->
        val selected = groupName in selectedGroups
        FilterChip(
          selected = selected,
          onClick = { onToggleGroup(groupName) },
          leadingIcon = if (selected) {
            {
              Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = TextWhite,
                modifier = Modifier.size(16.dp)
              )
            }
          } else null,
          label = {
            Text(
              text = groupName,
              color = if (selected) TextWhite else TextDeepNavy,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              fontSize = 12.sp
            )
          },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ClassicChurchBlue,
            selectedLabelColor = TextWhite,
            containerColor = SurfaceWhite,
            labelColor = TextDeepNavy
          ),
          border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = SoftBlueBorder,
            selectedBorderColor = ClassicChurchBlue
          ),
          modifier = Modifier.testTag(
            "reg_group_${groupName.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
          )
        )
      }
    }

    OutlinedTextField(
      value = customMinistryNote,
      onValueChange = onCustomMinistryNoteChange,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("reg_ministry_note_input"),
      label = { Text("Other Fellowship / Care Cell Area (Optional)", color = TextSlate) },
      placeholder = { Text("Enter area care cell or special skill", color = TextMuted) },
      singleLine = true,
      colors = fieldColors
    )
  }
}

@Composable
fun CommitmentsChecklistSection(
  acceptedChurchDoctrine: Boolean,
  onAcceptedChurchDoctrineChange: (Boolean) -> Unit,
  acceptedChurchDiscipline: Boolean,
  onAcceptedChurchDisciplineChange: (Boolean) -> Unit,
  committedToTitheOffering: Boolean,
  onCommittedToTitheOfferingChange: (Boolean) -> Unit,
  committedToMonthlyDues: Boolean,
  onCommittedToMonthlyDuesChange: (Boolean) -> Unit
) {
  RegistrationSectionCard(
    stepNumber = 6,
    title = "Church Doctrine & Stewardship Commitments",
    subtitle = "Please review and tick each membership covenant item"
  ) {
    CommitmentCheckRow(
      checked = acceptedChurchDoctrine,
      onCheckedChange = onAcceptedChurchDoctrineChange,
      title = "Church Doctrine & Statement of Faith *",
      description = "I accept the GRACE AG / Assemblies of God Church Doctrine and Statement of Fundamental Truths.",
      testTagName = "reg_check_doctrine"
    )

    CommitmentCheckRow(
      checked = acceptedChurchDiscipline,
      onCheckedChange = onAcceptedChurchDisciplineChange,
      title = "Worship Fellowship & Church Discipline *",
      description = "I commit to regular Sunday worship, Christian conduct, and spiritual oversight of the pastoral team.",
      testTagName = "reg_check_discipline"
    )

    HorizontalDivider(color = SoftBlueBorder)

    CommitmentCheckRow(
      checked = committedToTitheOffering,
      onCheckedChange = onCommittedToTitheOfferingChange,
      title = "Tithe & Offering Commitment *",
      description = "I commit to faithfully honoring the Lord through regular Tithes (10%) and Freewill Offerings.",
      testTagName = "reg_check_tithe"
    )

    CommitmentCheckRow(
      checked = committedToMonthlyDues,
      onCheckedChange = onCommittedToMonthlyDuesChange,
      title = "Monthly Family Subscription Support",
      description = "I agree to participate in the church's monthly family subscription toward ministry and church care.",
      testTagName = "reg_check_monthly_dues"
    )
  }
}

@Composable
private fun CommitmentCheckRow(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  title: String,
  description: String,
  testTagName: String
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (checked) SuccessGreenContainer else CleanBackground,
    border = BorderStroke(1.dp, if (checked) SuccessGreen else SoftBlueBorder),
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable { onCheckedChange(!checked) }
      .testTag(testTagName)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 10.dp),
      verticalAlignment = Alignment.Top
    ) {
      Checkbox(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = CheckboxDefaults.colors(
          checkedColor = SuccessGreen,
          uncheckedColor = ClassicChurchBlue,
          checkmarkColor = TextWhite
        )
      )
      Spacer(modifier = Modifier.width(6.dp))
      Column(
        modifier = Modifier
          .weight(1f)
          .padding(top = 4.dp)
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = description,
          style = MaterialTheme.typography.bodySmall.copy(
            color = TextSlate,
            lineHeight = 17.sp
          )
        )
      }
    }
  }
}
