package com.example.core.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class MembershipApplication(
  val applicationId: String = "",
  val uid: String = "",
  val churchId: String = "church_main",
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
  val spouseName: String = "",
  val childrenCount: Int = 0,
  val children: List<ChildEntry> = emptyList(),
  val fatherName: String = "",
  val motherName: String = "",
  val parentsPhone: String = "",
  val baptismStatus: String = "NOT_BAPTIZED",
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
  val familyId: String = "",
  val familyName: String = "",
  val familyMembersCount: Int = 1,
  val familyMembers: List<FamilyMemberEntry> = emptyList(),
  val status: String = "PENDING", // PENDING, APPROVED, REJECTED
  val reviewNote: String = "",
  val reviewedBy: String = "",
  @ServerTimestamp val submittedAt: Timestamp? = null,
  @ServerTimestamp val reviewedAt: Timestamp? = null
)
