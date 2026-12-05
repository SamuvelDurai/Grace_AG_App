package com.example.core.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FamilyMemberEntry(
  val id: String = "",
  val name: String = "",
  val relationship: String = "", // Head, Spouse, Father, Mother, Son, Daughter, Brother, Sister, Sibling, Other
  val dateOfBirth: String = "",
  val gender: String = "",
  val baptismStatus: String = "NOT_BAPTIZED",
  val phoneNumber: String = "",
  val linkedUid: String = "",
  val membershipId: String = "",
  val profilePhotoUrl: String = ""
)

@Keep
@IgnoreExtraProperties
data class ChildEntry(
  val id: String = "",
  val name: String = "",
  val gender: String = "", // Male, Female
  val dateOfBirth: String = ""
)

val VOLUNTEER_FELLOWSHIP_GROUPS: List<String> = listOf(
  "Worship & Choir",
  "Youth Ministry",
  "Sunday School",
  "Women's Fellowship",
  "Men's Fellowship",
  "Prayer & Intercession",
  "Outreach & Evangelism",
  "Media & Tech",
  "Ushering & Hospitality",
  "Area Care Cell"
)

@Keep
@IgnoreExtraProperties
data class BelieverMember(
  val memberId: String = "",
  val uid: String = "",
  val churchId: String = "church_main",
  val membershipId: String = "",
  val fullName: String = "",
  val profilePhotoUrl: String = "",
  val phoneNumber: String = "",
  val email: String = "",
  val dateOfBirth: String = "",
  val gender: String = "",
  val occupation: String = "",
  val address: String = "",
  val pincode: String = "",
  val maritalStatus: String = "SINGLE", // SINGLE, MARRIED, WIDOWED
  val weddingAnniversary: String = "",
  val fatherName: String = "",
  val motherName: String = "",
  val parentsPhone: String = "",
  val spouseName: String = "",
  val childrenCount: Int = 0,
  val children: List<ChildEntry> = emptyList(),
  val familyId: String = "",
  val familyName: String = "",
  val familyRole: String = "FAMILY_HEAD", // FAMILY_HEAD, FAMILY_MEMBER, INDIVIDUAL
  val familyMembers: List<FamilyMemberEntry> = emptyList(),
  val churchJoiningDate: String = "",
  val membershipStatus: String = "ACTIVE",
  val baptismStatus: String = "BAPTIZED", // BAPTIZED, NOT_BAPTIZED, PENDING
  val baptismDate: String = "",
  val baptismPlace: String = "",
  val baptizedBy: String = "",
  val holySpiritBaptized: Boolean = false,
  val acceptedChurchDoctrine: Boolean = false,
  val acceptedChurchDiscipline: Boolean = false,
  val committedToTitheOffering: Boolean = false,
  val committedToMonthlyDues: Boolean = false,
  val volunteeredGroups: List<String> = emptyList(),
  val ministryGroup: String = "",
  val verificationToken: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
) {
  fun effectiveFamilyId(): String = familyId.ifBlank {
    when {
      uid.isNotBlank() -> "fam_$uid"
      memberId.isNotBlank() -> "fam_$memberId"
      else -> ""
    }
  }

  fun effectiveFamilyName(): String = familyName.ifBlank {
    if (fullName.isNotBlank()) "${fullName.trim()} Family" else "Church Family"
  }

  fun formattedAddressWithPincode(): String = listOf(
    address.trim(),
    pincode.trim().takeIf { it.isNotBlank() }?.let { "PIN: $it" }
  ).filterNotNull().filter { it.isNotBlank() }.joinToString(", ")

  fun totalFamilyMembersCount(): Int = 1 + familyMembers.size
}
