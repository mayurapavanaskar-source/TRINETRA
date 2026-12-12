package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val phoneNumber: String = "",
    val passcodeHash: String = "",
    val speechRate: Double = 1.0,
    val voiceGuidanceEnabled: Boolean = true,
    val autoConfirmSos: Boolean = false,
    val highContrastDark: Boolean = true,
    val onboardingCompleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DriverProfile(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val operatorName: String = "",
    val licenseNumber: String = "",
    val contactPhone: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmergencyContact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val phone: String = "",
    val relationship: String = "Family",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MedicineReminder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val medicineName: String = "",
    val dosageNote: String = "",
    val scheduleTime: String = "08:00",
    val frequency: String = "DAILY",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HealthcareRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recordType: String = "PRESCRIPTION",
    val title: String = "",
    val extractedText: String = "",
    val summary: String = "",
    val uncertainTerms: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SosEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val addressSummary: String = "",
    val status: String = "DISPATCHED",
    val contactsNotifiedCount: Long = 0L,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BusRoute(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val operatorName: String = "",
    val busNumber: String = "",
    val origin: String = "",
    val destination: String = "",
    val departureTime: String = "",
    val fareInr: Long = 0L,
    val seatsAvailable: Long = 30L,
    val demoRoute: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BusBooking(
    @DocumentId val id: String = "",
    val passengerId: String = "",
    val driverId: String = "",
    val routeId: String = "",
    val busNumber: String = "",
    val origin: String = "",
    val destination: String = "",
    val departureTime: String = "",
    val passengerName: String = "",
    val seatCount: Long = 1L,
    val status: String = "CONFIRMED",
    val demoBooking: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
