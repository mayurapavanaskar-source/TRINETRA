package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.TrinetraModule
import com.example.navigation.LocationAndPlacesService
import com.example.viewmodel.DataLoadState
import com.example.viewmodel.TrinetraUiState
import com.example.viewmodel.TrinetraViewModel
import com.example.vision.VisionScanMode

@Composable
fun HealthcareScreen(
    viewModel: TrinetraViewModel,
    hasCameraPermission: Boolean,
    hasLocationPermission: Boolean
) {
    val remindersState by viewModel.medicineRemindersState.collectAsStateWithLifecycle()
    val recordsState by viewModel.healthcareRecordsState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    var medName by remember { mutableStateOf("") }
    var dosageNote by remember { mutableStateOf("") }
    var scheduleTime by remember { mutableStateOf("10:00") }
    var selectedAmPm by remember { mutableStateOf("AM") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Healthcare Assistance",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() }
        )

        // Medical safety notice
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Assistive reading only: Trinetra reads printed medicine labels and prescriptions aloud. It never diagnoses illness, invents dosages, or advises changing treatment.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
        }

        // Quick scan buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    viewModel.startVisionMode(
                        VisionScanMode.OCR_MEDICINE,
                        TrinetraModule.VISION_OCR,
                        hasCameraPermission
                    )
                },
                modifier = Modifier.weight(1f).height(64.dp).testTag("scan_medicine_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Medication, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Scan Medicine", style = MaterialTheme.typography.labelLarge)
            }

            Button(
                onClick = {
                    viewModel.startVisionMode(
                        VisionScanMode.OCR_PRESCRIPTION,
                        TrinetraModule.VISION_OCR,
                        hasCameraPermission
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier.weight(1f).height(64.dp).testTag("scan_prescription_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Prescription", style = MaterialTheme.typography.labelLarge)
            }
        }

        OutlinedButton(
            onClick = {
                viewModel.openModule(TrinetraModule.NAVIGATION)
                viewModel.findNearbyPlaces("hospital", hasLocationPermission)
            },
            modifier = Modifier.fillMaxWidth().height(56.dp).testTag("healthcare_find_hospital_button"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.LocalHospital, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Find Nearest Hospitals via GPS", style = MaterialTheme.typography.labelLarge)
        }

        // Add Medicine Reminder Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.AddAlert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Add Medicine Reminder", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(
                    value = medName,
                    onValueChange = { medName = it },
                    label = { Text("Medicine Name (e.g., Vitamin D3)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reminder_medicine_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = scheduleTime,
                        onValueChange = { scheduleTime = it },
                        label = { Text("Time (e.g., 10:00)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("reminder_time_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedAmPm == "AM",
                            onClick = { selectedAmPm = "AM" },
                            label = { Text("AM") }
                        )
                        FilterChip(
                            selected = selectedAmPm == "PM",
                            onClick = { selectedAmPm = "PM" },
                            label = { Text("PM") }
                        )
                    }
                }
                OutlinedTextField(
                    value = dosageNote,
                    onValueChange = { dosageNote = it },
                    label = { Text("Note (e.g., After meals)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reminder_note_input")
                )
                Button(
                    onClick = {
                        if (medName.isNotBlank()) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            val rawTime = scheduleTime.trim()
                            val formattedTime = if (rawTime.contains("am", ignoreCase = true) ||
                                rawTime.contains("pm", ignoreCase = true)
                            ) {
                                rawTime
                            } else {
                                "$rawTime $selectedAmPm"
                            }
                            viewModel.addMedicineReminder(medName, dosageNote, formattedTime)
                            medName = ""
                            dosageNote = ""
                        }
                    },
                    enabled = medName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(54.dp).testTag("save_reminder_button")
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save & Schedule Notification", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Saved Medicine Reminders List
        Text(
            text = "Scheduled Reminders",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )

        when (val state = remindersState) {
            is DataLoadState.Loading -> CircularProgressIndicator()
            is DataLoadState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
            is DataLoadState.Success -> {
                if (state.data.isEmpty()) {
                    Text(
                        text = "No reminders saved yet. Say \"Remind me to take Metformin at 8 AM\" or use the form above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.data.forEach { reminder ->
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("reminder_card_${reminder.id}"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(reminder.medicineName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${reminder.scheduleTime} • ${reminder.frequency}" +
                                            if (reminder.dosageNote.isNotBlank()) " • ${reminder.dosageNote}" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = reminder.active,
                                    onCheckedChange = { viewModel.toggleMedicineReminder(reminder) }
                                )
                                IconButton(
                                    onClick = { viewModel.deleteMedicineReminder(reminder) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete reminder for ${reminder.medicineName}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Scanned Healthcare Records
        Text(
            text = "Saved Prescriptions & Labels",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )

        when (val recState = recordsState) {
            is DataLoadState.Loading -> CircularProgressIndicator()
            is DataLoadState.Error -> Text(recState.message, color = MaterialTheme.colorScheme.error)
            is DataLoadState.Success -> {
                if (recState.data.isEmpty()) {
                    Text(
                        text = "Scanned prescriptions and medicine labels appear here for easy audio replay.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    recState.data.forEach { rec ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(rec.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                if (rec.summary.isNotBlank()) {
                                    Text(rec.summary, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (rec.uncertainTerms.isNotEmpty()) {
                                    Text(
                                        text = "Uncertain OCR terms: ${rec.uncertainTerms.joinToString(", ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.voiceController.speak(rec.extractedText.ifBlank { rec.summary }) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Read Aloud")
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
fun NavigationScreen(
    uiState: TrinetraUiState,
    viewModel: TrinetraViewModel,
    hasLocationPermission: Boolean
) {
    var destinationInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "GPS Navigation",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() }
        )

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Safety notice: GPS routes come from standard map providers and cannot guarantee obstacle-free sidewalks for visually impaired pedestrians. Use a white cane or guide assistance.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
        }

        // Current Location Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Where Am I?", style = MaterialTheme.typography.titleMedium)
                }
                if (uiState.isLocationLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Fetching live GPS coordinates…", style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (uiState.currentLocation != null) {
                    Text(
                        text = uiState.currentLocation.addressText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = LocationAndPlacesService.formatCoords(
                            uiState.currentLocation.latitude,
                            uiState.currentLocation.longitude
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                } else {
                    Text(
                        text = "Tap Locate Me or say \"Where am I?\" to hear your live address.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { viewModel.fetchCurrentLocation(hasLocationPermission, speakResult = true) },
                    modifier = Modifier.fillMaxWidth().height(54.dp).testTag("locate_me_button")
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Speak Current Location", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Quick nearby category search via live Overpass API
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.findNearbyPlaces("hospital", hasLocationPermission) },
                modifier = Modifier.weight(1f).height(56.dp).testTag("nearby_hospitals_button")
            ) {
                Icon(Icons.Default.LocalHospital, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Hospitals")
            }
            OutlinedButton(
                onClick = { viewModel.findNearbyPlaces("pharmacy", hasLocationPermission) },
                modifier = Modifier.weight(1f).height(56.dp).testTag("nearby_pharmacy_button")
            ) {
                Icon(Icons.Default.LocalPharmacy, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Pharmacy")
            }
            OutlinedButton(
                onClick = { viewModel.findNearbyPlaces("bus_station", hasLocationPermission) },
                modifier = Modifier.weight(1f).height(56.dp).testTag("nearby_bus_stand_button")
            ) {
                Icon(Icons.Default.DirectionsBus, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Bus Stand")
            }
        }

        // Direct destination navigation
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Navigate to Destination", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = destinationInput,
                    onValueChange = { destinationInput = it },
                    label = { Text("Enter destination (e.g., Central Bus Stand)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("nav_destination_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (destinationInput.isNotBlank()) {
                                viewModel.startNavigationToDestination(destinationInput.trim())
                            }
                        },
                        enabled = destinationInput.isNotBlank(),
                        modifier = Modifier.weight(1f).height(54.dp).testTag("start_nav_button")
                    ) {
                        Icon(Icons.Default.Navigation, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start Route")
                    }
                    if (uiState.navigationActiveDestination != null) {
                        OutlinedButton(
                            onClick = { viewModel.stopActiveOperation() },
                            modifier = Modifier.height(54.dp).testTag("stop_nav_button")
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop")
                        }
                    }
                }
            }
        }

        // Nearby search results
        if (uiState.nearbyPlaces.isNotEmpty()) {
            Text("Nearby Locations Found", style = MaterialTheme.typography.titleLarge)
            uiState.nearbyPlaces.forEach { place ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(place.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${LocationAndPlacesService.formatDistance(place.distanceMeters)} • ${place.address}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { viewModel.startNavigationToPlace(place) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.DirectionsWalk, contentDescription = "Navigate to ${place.name}")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Go")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
