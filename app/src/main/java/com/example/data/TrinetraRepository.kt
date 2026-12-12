package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TrinetraRepository(private val db: FirebaseFirestore) {

    // CRITICAL: Always initialize with the named firestore_database_id resource
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.handleObserveError(
        uid: String,
        operation: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operation, path)
        }
        throw error
    }

    // --- USER PROFILE ---

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.GET, path)
        )
    }

    suspend fun saveUserProfile(
        fullName: String,
        phoneNumber: String,
        passcodeHash: String,
        speechRate: Double = 1.0,
        voiceGuidanceEnabled: Boolean = true,
        autoConfirmSos: Boolean = false,
        highContrastDark: Boolean = true,
        onboardingCompleted: Boolean = true
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val trimmedName = fullName.trim()
            val trimmedPhone = phoneNumber.trim()
            require(trimmedName.length in 1..100) { "Name must be between 1 and 100 characters." }
            require(trimmedPhone.length in 6..20) { "Phone number must be between 6 and 20 characters." }
            require(passcodeHash.length in 16..128) { "Passcode hash is invalid." }

            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "fullName" to trimmedName,
                        "phoneNumber" to trimmedPhone,
                        "passcodeHash" to passcodeHash,
                        "speechRate" to speechRate.coerceIn(0.5, 2.0),
                        "voiceGuidanceEnabled" to voiceGuidanceEnabled,
                        "autoConfirmSos" to autoConfirmSos,
                        "highContrastDark" to highContrastDark,
                        "onboardingCompleted" to onboardingCompleted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "fullName" to trimmedName,
                        "phoneNumber" to trimmedPhone,
                        "passcodeHash" to passcodeHash,
                        "speechRate" to speechRate.coerceIn(0.5, 2.0),
                        "voiceGuidanceEnabled" to voiceGuidanceEnabled,
                        "autoConfirmSos" to autoConfirmSos,
                        "highContrastDark" to highContrastDark,
                        "onboardingCompleted" to onboardingCompleted,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        speechRate: Double,
        voiceGuidanceEnabled: Boolean,
        autoConfirmSos: Boolean,
        highContrastDark: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "speechRate" to speechRate.coerceIn(0.5, 2.0),
                    "voiceGuidanceEnabled" to voiceGuidanceEnabled,
                    "autoConfirmSos" to autoConfirmSos,
                    "highContrastDark" to highContrastDark,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- EMERGENCY CONTACTS ---

    fun observeEmergencyContacts(): Flow<List<EmergencyContact>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/emergency_contacts"
        emitAll(
            db.collection("users").document(uid).collection("emergency_contacts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        EmergencyContact::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    suspend fun addEmergencyContact(
        name: String,
        phone: String,
        relationship: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/emergency_contacts"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim()
            val cleanPhone = phone.trim()
            val cleanRel = relationship.trim().ifBlank { "Family" }
            require(cleanName.length in 1..80) { "Contact name must be 1 to 80 characters." }
            require(cleanPhone.length in 3..25) { "Contact phone must be 3 to 25 characters." }
            require(cleanRel.length in 1..40) { "Relationship must be 1 to 40 characters." }

            val docRef = db.collection("users").document(uid)
                .collection("emergency_contacts").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "phone" to cleanPhone,
                    "relationship" to cleanRel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEmergencyContact(contactId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/emergency_contacts/$contactId"
        return try {
            val uid = requireUserId()
            require(contactId.isNotBlank()) { "Contact ID required." }
            val docRef = db.collection("users").document(uid)
                .collection("emergency_contacts").document(contactId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- MEDICINE REMINDERS ---

    fun observeMedicineReminders(): Flow<List<MedicineReminder>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/medicine_reminders"
        emitAll(
            db.collection("users").document(uid).collection("medicine_reminders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        MedicineReminder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    suspend fun addMedicineReminder(
        medicineName: String,
        dosageNote: String,
        scheduleTime: String,
        frequency: String = "DAILY"
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medicine_reminders"
        return try {
            val uid = requireUserId()
            val cleanName = medicineName.trim()
            val cleanDosage = dosageNote.trim().take(120)
            val cleanTime = scheduleTime.trim().ifBlank { "08:00" }.take(20)
            val cleanFreq = when (frequency.uppercase()) {
                "DAILY", "TWICE_DAILY", "WEEKLY" -> frequency.uppercase()
                else -> "DAILY"
            }
            require(cleanName.length in 1..100) { "Medicine name must be 1 to 100 characters." }

            val docRef = db.collection("users").document(uid)
                .collection("medicine_reminders").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "medicineName" to cleanName,
                    "dosageNote" to cleanDosage,
                    "scheduleTime" to cleanTime,
                    "frequency" to cleanFreq,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleMedicineReminder(reminderId: String, active: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medicine_reminders/$reminderId"
        return try {
            val uid = requireUserId()
            require(reminderId.isNotBlank()) { "Reminder ID required." }
            val docRef = db.collection("users").document(uid)
                .collection("medicine_reminders").document(reminderId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMedicineReminder(reminderId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/medicine_reminders/$reminderId"
        return try {
            val uid = requireUserId()
            require(reminderId.isNotBlank()) { "Reminder ID required." }
            val docRef = db.collection("users").document(uid)
                .collection("medicine_reminders").document(reminderId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- HEALTHCARE RECORDS ---

    fun observeHealthcareRecords(): Flow<List<HealthcareRecord>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/healthcare_records"
        emitAll(
            db.collection("users").document(uid).collection("healthcare_records")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        HealthcareRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    suspend fun saveHealthcareRecord(
        recordType: String,
        title: String,
        extractedText: String,
        summary: String,
        uncertainTerms: List<String>
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/healthcare_records"
        return try {
            val uid = requireUserId()
            val cleanType = if (recordType == "MEDICINE_LABEL") "MEDICINE_LABEL" else "PRESCRIPTION"
            val cleanTitle = title.trim().ifBlank { "Scanned Document" }.take(120)
            val cleanText = extractedText.trim().take(5000)
            val cleanSummary = summary.trim().take(1500)
            val cleanUncertain = uncertainTerms.map { it.trim().take(80) }.filter { it.isNotBlank() }.take(20)

            val docRef = db.collection("users").document(uid)
                .collection("healthcare_records").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "recordType" to cleanType,
                    "title" to cleanTitle,
                    "extractedText" to cleanText,
                    "summary" to cleanSummary,
                    "uncertainTerms" to cleanUncertain,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- SOS EVENTS ---

    fun observeSosEvents(): Flow<List<SosEvent>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/sos_events"
        emitAll(
            db.collection("users").document(uid).collection("sos_events")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        SosEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    suspend fun logSosEvent(
        latitude: Double,
        longitude: Double,
        addressSummary: String,
        status: String,
        contactsNotifiedCount: Long,
        notes: String
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/sos_events"
        return try {
            val uid = requireUserId()
            val validStatus = when (status) {
                "PENDING", "DISPATCHED", "CANCELLED" -> status
                else -> "DISPATCHED"
            }
            val docRef = db.collection("users").document(uid)
                .collection("sos_events").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "latitude" to latitude.coerceIn(-90.0, 90.0),
                    "longitude" to longitude.coerceIn(-180.0, 180.0),
                    "addressSummary" to addressSummary.trim().take(250),
                    "status" to validStatus,
                    "contactsNotifiedCount" to contactsNotifiedCount.coerceIn(0L, 100L),
                    "notes" to notes.trim().take(300),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- DRIVER PROFILES ---

    fun observeMyDriverProfile(): Flow<DriverProfile?> = flow {
        val uid = requireUserId()
        val path = "driver_profiles/$uid"
        emitAll(
            db.collection("driver_profiles").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        DriverProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.GET, path)
        )
    }

    suspend fun registerDriverProfile(
        driverName: String,
        operatorName: String,
        licenseNumber: String,
        contactPhone: String
    ): Result<Unit> {
        var docPath = "driver_profiles/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanName = driverName.trim()
            val cleanOp = operatorName.trim()
            val cleanLic = licenseNumber.trim()
            val cleanPhone = contactPhone.trim()
            require(cleanName.length in 2..80) { "Driver name must be 2 to 80 characters." }
            require(cleanOp.length in 2..80) { "Operator name must be 2 to 80 characters." }
            require(cleanLic.length in 4..40) { "License number must be 4 to 40 characters." }
            require(cleanPhone.length in 6..20) { "Phone must be 6 to 20 characters." }

            val docRef = db.collection("driver_profiles").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "driverName" to cleanName,
                        "operatorName" to cleanOp,
                        "licenseNumber" to cleanLic,
                        "contactPhone" to cleanPhone,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "driverId" to uid,
                        "driverName" to cleanName,
                        "operatorName" to cleanOp,
                        "licenseNumber" to cleanLic,
                        "contactPhone" to cleanPhone,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // --- BUS ROUTES & BOOKINGS ---

    fun observeActiveBusRoutes(): Flow<List<BusRoute>> = flow {
        val uid = requireUserId()
        val path = "bus_routes"
        emitAll(
            db.collection("bus_routes")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BusRoute::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    fun observeDriverRoutes(): Flow<List<BusRoute>> = flow {
        val uid = requireUserId()
        val path = "bus_routes"
        emitAll(
            db.collection("bus_routes")
                .whereEqualTo("driverId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BusRoute::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    suspend fun publishBusRoute(
        operatorName: String,
        busNumber: String,
        origin: String,
        destination: String,
        departureTime: String,
        fareInr: Long,
        seatsAvailable: Long,
        demoRoute: Boolean = false
    ): Result<String> {
        var docPath = "bus_routes"
        return try {
            val uid = requireUserId()
            require(operatorName.trim().length in 2..80) { "Operator name required." }
            require(busNumber.trim().length in 2..30) { "Bus number required." }
            require(origin.trim().length in 2..80) { "Origin city required." }
            require(destination.trim().length in 2..80) { "Destination city required." }
            require(departureTime.trim().length in 3..30) { "Departure time required." }
            require(fareInr in 1L..50000L) { "Fare must be positive." }
            require(seatsAvailable in 1L..100L) { "Seats must be 1 to 100." }

            val docRef = db.collection("bus_routes").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "driverId" to uid,
                    "operatorName" to operatorName.trim(),
                    "busNumber" to busNumber.trim().uppercase(),
                    "origin" to origin.trim(),
                    "destination" to destination.trim(),
                    "departureTime" to departureTime.trim(),
                    "fareInr" to fareInr,
                    "seatsAvailable" to seatsAvailable,
                    "demoRoute" to demoRoute,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observePassengerBookings(): Flow<List<BusBooking>> = flow {
        val uid = requireUserId()
        val path = "bus_bookings"
        emitAll(
            db.collection("bus_bookings")
                .whereEqualTo("passengerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BusBooking::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    fun observeDriverBookings(): Flow<List<BusBooking>> = flow {
        val uid = requireUserId()
        val path = "bus_bookings"
        emitAll(
            db.collection("bus_bookings")
                .whereEqualTo("driverId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BusBooking::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleObserveError(uid, OperationType.LIST, path)
        )
    }

    suspend fun createBusBooking(
        route: BusRoute,
        passengerName: String,
        seatCount: Long = 1L
    ): Result<String> {
        var docPath = "bus_bookings"
        return try {
            val uid = requireUserId()
            require(route.id.isNotBlank()) { "Route ID required." }
            require(passengerName.trim().length in 1..100) { "Passenger name required." }
            require(seatCount in 1L..10L) { "Seat count must be 1 to 10." }

            val docRef = db.collection("bus_bookings").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "passengerId" to uid,
                    "driverId" to route.driverId,
                    "routeId" to route.id,
                    "busNumber" to route.busNumber,
                    "origin" to route.origin,
                    "destination" to route.destination,
                    "departureTime" to route.departureTime,
                    "passengerName" to passengerName.trim(),
                    "seatCount" to seatCount,
                    "status" to "CONFIRMED",
                    "demoBooking" to route.demoRoute,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun cancelBusBooking(bookingId: String): Result<Unit> {
        var docPath = "bus_bookings/$bookingId"
        return try {
            requireUserId()
            require(bookingId.isNotBlank()) { "Booking ID required." }
            val docRef = db.collection("bus_bookings").document(bookingId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to "CANCELLED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }
}
