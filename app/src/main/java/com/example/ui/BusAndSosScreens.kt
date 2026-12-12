package com.example.ui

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Sos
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.EmergencyCrimson
import com.example.viewmodel.DataLoadState
import com.example.viewmodel.TrinetraUiState
import com.example.viewmodel.TrinetraViewModel

@Composable
fun BusBookingScreen(
    uiState: TrinetraUiState,
    viewModel: TrinetraViewModel
) {
    val activeRoutesState by viewModel.activeBusRoutesState.collectAsStateWithLifecycle()
    val passengerBookingsState by viewModel.passengerBookingsState.collectAsStateWithLifecycle()
    val driverProfileState by viewModel.driverProfileState.collectAsStateWithLifecycle()
    val driverRoutesState by viewModel.driverBusRoutesState.collectAsStateWithLifecycle()
    val driverBookingsState by viewModel.driverBookingsState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Bus Booking",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() }
        )

        // Passenger vs Driver portal switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = !uiState.busDriverPortalSelected,
                onClick = { viewModel.setBusDriverPortal(false) },
                label = { Text("Passenger Mode", style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.weight(1f).height(50.dp).testTag("bus_passenger_tab")
            )
            FilterChip(
                selected = uiState.busDriverPortalSelected,
                onClick = { viewModel.setBusDriverPortal(true) },
                label = { Text("Driver Portal", style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.weight(1f).height(50.dp).testTag("bus_driver_tab")
            )
        }

        if (!uiState.busDriverPortalSelected) {
            // PASSENGER INTERFACE
            OutlinedTextField(
                value = uiState.busSearchQuery,
                onValueChange = { viewModel.updateBusSearchQuery(it) },
                label = { Text("Search destination (e.g., Mangalore)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("bus_search_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.searchBuses(uiState.busSearchQuery) },
                    modifier = Modifier.weight(1f).height(52.dp).testTag("bus_search_button")
                ) {
                    Icon(Icons.Default.DirectionsBus, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Search Buses")
                }
                OutlinedButton(
                    onClick = { viewModel.seedDemoBusRoutes() },
                    modifier = Modifier.height(52.dp).testTag("bus_seed_demo_button")
                ) {
                    Text("Load Demo Routes")
                }
            }

            Text("Available Routes", style = MaterialTheme.typography.titleLarge)

            when (val routesState = activeRoutesState) {
                is DataLoadState.Loading -> CircularProgressIndicator()
                is DataLoadState.Error -> Text(routesState.message, color = MaterialTheme.colorScheme.error)
                is DataLoadState.Success -> {
                    val filtered = viewModel.filteredBusRoutes(uiState.busSearchQuery)
                    if (filtered.isEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Text(
                                text = "No published bus routes match right now. Tap \"Load Demo Routes\" to publish clearly labeled demo Mangalore routes to Firestore, or publish real schedules in Driver Portal.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        filtered.forEach { route ->
                            Card(
                                modifier = Modifier.fillMaxWidth().testTag("bus_route_card_${route.id}"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${route.origin} → ${route.destination}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (route.demoRoute) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = "DEMO DATA",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${route.operatorName} • Bus ${route.busNumber}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "Departs: ${route.departureTime} • ₹${route.fareInr} • ${route.seatsAvailable} seats",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Button(
                                        onClick = { viewModel.requestBusBookingConfirmation(route, 1L) },
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("book_route_${route.id}")
                                    ) {
                                        Icon(Icons.Default.ConfirmationNumber, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Book Seat (Confirm First)")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Text("My Confirmed Bookings", style = MaterialTheme.typography.titleLarge)

            when (val bState = passengerBookingsState) {
                is DataLoadState.Loading -> CircularProgressIndicator()
                is DataLoadState.Error -> Text(bState.message, color = MaterialTheme.colorScheme.error)
                is DataLoadState.Success -> {
                    if (bState.data.isEmpty()) {
                        Text(
                            text = "No bookings yet. Search for a destination or say \"Find a bus to Mangalore\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        bState.data.forEach { booking ->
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
                                        Text(
                                            text = "${booking.origin} → ${booking.destination}" +
                                                if (booking.demoBooking) " [DEMO]" else "",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "Bus ${booking.busNumber} • ${booking.departureTime} • Status: ${booking.status}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (booking.status == "CONFIRMED") {
                                        OutlinedButton(
                                            onClick = { viewModel.cancelBusBooking(booking) },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.Default.Cancel, contentDescription = "Cancel booking")
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Cancel")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // DRIVER PORTAL
            var driverName by remember { mutableStateOf("") }
            var operatorName by remember { mutableStateOf("") }
            var licenseNo by remember { mutableStateOf("") }
            var driverPhone by remember { mutableStateOf("") }

            var busNumber by remember { mutableStateOf("") }
            var origin by remember { mutableStateOf("") }
            var destination by remember { mutableStateOf("") }
            var departureTime by remember { mutableStateOf("09:00 AM") }
            var fareText by remember { mutableStateOf("450") }
            var seatsText by remember { mutableStateOf("32") }

            val existingDriver = (driverProfileState as? DataLoadState.Success)?.data

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (existingDriver != null) "Verified Driver Profile" else "Driver Registration",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (existingDriver != null) {
                        Text(
                            text = "${existingDriver.driverName} • ${existingDriver.operatorName}\nLicense: ${existingDriver.licenseNumber} • Phone: ${existingDriver.contactPhone}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        OutlinedTextField(
                            value = driverName,
                            onValueChange = { driverName = it },
                            label = { Text("Driver Full Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("driver_name_input")
                        )
                        OutlinedTextField(
                            value = operatorName,
                            onValueChange = { operatorName = it },
                            label = { Text("Bus Operator / Agency") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("driver_operator_input")
                        )
                        OutlinedTextField(
                            value = licenseNo,
                            onValueChange = { licenseNo = it },
                            label = { Text("Driver License Number") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("driver_license_input")
                        )
                        OutlinedTextField(
                            value = driverPhone,
                            onValueChange = { driverPhone = it },
                            label = { Text("Contact Phone") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("driver_phone_input")
                        )
                        Button(
                            onClick = {
                                viewModel.registerAsDriver(driverName, operatorName, licenseNo, driverPhone)
                            },
                            enabled = driverName.isNotBlank() && operatorName.isNotBlank() && licenseNo.isNotBlank() && driverPhone.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("register_driver_button")
                        ) {
                            Text("Register as Bus Driver")
                        }
                    }
                }
            }

            if (existingDriver != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Publish Bus Route & Schedule", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = busNumber,
                            onValueChange = { busNumber = it },
                            label = { Text("Bus Number (e.g., KA-19-F-1200)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("driver_bus_number_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = origin,
                                onValueChange = { origin = it },
                                label = { Text("Origin") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = destination,
                                onValueChange = { destination = it },
                                label = { Text("Destination") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = departureTime,
                                onValueChange = { departureTime = it },
                                label = { Text("Time") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = fareText,
                                onValueChange = { fareText = it.filter { c -> c.isDigit() } },
                                label = { Text("Fare ₹") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                            OutlinedTextField(
                                value = seatsText,
                                onValueChange = { seatsText = it.filter { c -> c.isDigit() } },
                                label = { Text("Seats") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                        }
                        Button(
                            onClick = {
                                viewModel.publishDriverBusRoute(
                                    operatorName = existingDriver.operatorName,
                                    busNumber = busNumber,
                                    origin = origin,
                                    destination = destination,
                                    departureTime = departureTime,
                                    fareInr = fareText.toLongOrNull() ?: 250L,
                                    seatsAvailable = seatsText.toLongOrNull() ?: 30L
                                )
                                busNumber = ""
                                origin = ""
                                destination = ""
                            },
                            enabled = busNumber.isNotBlank() && origin.isNotBlank() && destination.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("publish_route_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Publish Route")
                        }
                    }
                }

                Text("My Published Routes", style = MaterialTheme.typography.titleLarge)
                val myRoutes = (driverRoutesState as? DataLoadState.Success)?.data.orEmpty()
                if (myRoutes.isEmpty()) {
                    Text("No routes published yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    myRoutes.forEach { route ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("${route.origin} → ${route.destination} (${route.busNumber})", style = MaterialTheme.typography.titleMedium)
                                Text("Departs ${route.departureTime} • ₹${route.fareInr}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                Text("Incoming Passenger Bookings", style = MaterialTheme.typography.titleLarge)
                val incomingBookings = (driverBookingsState as? DataLoadState.Success)?.data.orEmpty()
                if (incomingBookings.isEmpty()) {
                    Text("No passenger bookings on your buses yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    incomingBookings.forEach { b ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("${b.passengerName} • ${b.seatCount} seat(s)", style = MaterialTheme.typography.titleMedium)
                                Text("Bus ${b.busNumber} • ${b.origin} → ${b.destination} • ${b.status}", style = MaterialTheme.typography.bodyMedium)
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
fun EmergencySosScreen(
    uiState: TrinetraUiState,
    viewModel: TrinetraViewModel,
    hasLocationPermission: Boolean
) {
    val contactsState by viewModel.emergencyContactsState.collectAsStateWithLifecycle()
    val sosEventsState by viewModel.sosEventsState.collectAsStateWithLifecycle()

    var contactName by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var relationship by remember { mutableStateOf("Family") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Emergency SOS",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { heading() }
        )

        // Primary SOS Action Button
        Button(
            onClick = { viewModel.requestEmergencySosConfirmation() },
            colors = ButtonDefaults.buttonColors(
                containerColor = EmergencyCrimson,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .testTag("trigger_sos_button")
        ) {
            Icon(Icons.Default.Sos, contentDescription = "Trigger Emergency SOS", modifier = Modifier.size(36.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text("Trigger Emergency SOS", style = MaterialTheme.typography.headlineSmall)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { viewModel.dialEmergency112() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.weight(1f).height(60.dp).testTag("dial_112_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Call, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Dial 112 (India)", style = MaterialTheme.typography.labelLarge)
            }

            OutlinedButton(
                onClick = { viewModel.launchSosSmsComposer() },
                modifier = Modifier.weight(1f).height(60.dp).testTag("sos_sms_composer_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Sms, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("SMS Contacts", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (uiState.sosStatusMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = uiState.sosStatusMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        // Add Emergency Contact Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Add Emergency Contact", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { contactName = it },
                    label = { Text("Contact Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sos_contact_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = contactPhone,
                        onValueChange = { contactPhone = it },
                        label = { Text("Phone Number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1.2f).testTag("sos_contact_phone_input")
                    )
                    OutlinedTextField(
                        value = relationship,
                        onValueChange = { relationship = it },
                        label = { Text("Relation") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Button(
                    onClick = {
                        if (contactName.isNotBlank() && contactPhone.isNotBlank()) {
                            viewModel.addEmergencyContact(contactName, contactPhone, relationship)
                            contactName = ""
                            contactPhone = ""
                        }
                    },
                    enabled = contactName.isNotBlank() && contactPhone.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_sos_contact_button")
                ) {
                    Text("Save Emergency Contact")
                }
            }
        }

        Text("Trusted Emergency Contacts", style = MaterialTheme.typography.titleLarge)
        when (val cState = contactsState) {
            is DataLoadState.Loading -> CircularProgressIndicator()
            is DataLoadState.Error -> Text(cState.message, color = MaterialTheme.colorScheme.error)
            is DataLoadState.Success -> {
                if (cState.data.isEmpty()) {
                    Text("No emergency contacts added yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    cState.data.forEach { contact ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${contact.name} (${contact.relationship})", style = MaterialTheme.typography.titleMedium)
                                    Text(contact.phone, style = MaterialTheme.typography.bodyMedium)
                                }
                                IconButton(
                                    onClick = { viewModel.deleteEmergencyContact(contact) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Remove ${contact.name}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Text("SOS Dispatch Log", style = MaterialTheme.typography.titleLarge)
        val events = (sosEventsState as? DataLoadState.Success)?.data.orEmpty()
        if (events.isEmpty()) {
            Text("No emergency dispatches recorded.", style = MaterialTheme.typography.bodyMedium)
        } else {
            events.take(5).forEach { ev ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Status: ${ev.status} • Contacts prepared: ${ev.contactsNotifiedCount}", style = MaterialTheme.typography.titleSmall)
                        Text(ev.addressSummary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
fun SettingsScreen(
    viewModel: TrinetraViewModel,
    onSignOutClick: () -> Unit
) {
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val profile = (profileState as? DataLoadState.Success)?.data

    var speechRate by remember(profile?.speechRate) {
        mutableFloatStateOf((profile?.speechRate ?: 1.0).toFloat())
    }
    var voiceGuidance by remember(profile?.voiceGuidanceEnabled) {
        mutableStateOf(profile?.voiceGuidanceEnabled ?: true)
    }
    var autoConfirmSos by remember(profile?.autoConfirmSos) {
        mutableStateOf(profile?.autoConfirmSos ?: false)
    }
    var darkTheme by remember(profile?.highContrastDark) {
        mutableStateOf(profile?.highContrastDark ?: true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings & Accessibility",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() }
        )

        if (profile != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(profile.fullName, style = MaterialTheme.typography.titleLarge)
                    Text("Mobile: ${profile.phoneNumber}", style = MaterialTheme.typography.bodyMedium)
                    Text("Hardware shortcut: Press Volume Up to speak, Volume Down to stop.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Speech Rate: ${"%.1f".format(speechRate)}x", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = speechRate,
                    onValueChange = { speechRate = it },
                    onValueChangeFinished = {
                        viewModel.updatePreferences(speechRate.toDouble(), voiceGuidance, autoConfirmSos, darkTheme)
                    },
                    valueRange = 0.6f..1.6f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Spoken Voice Guidance", style = MaterialTheme.typography.titleMedium)
                        Text("Automatically speak assistant results aloud", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = voiceGuidance,
                        onCheckedChange = {
                            voiceGuidance = it
                            viewModel.updatePreferences(speechRate.toDouble(), voiceGuidance, autoConfirmSos, darkTheme)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Immediate SOS Dispatch", style = MaterialTheme.typography.titleMedium)
                        Text("Skip spoken confirmation when saying Emergency SOS", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = autoConfirmSos,
                        onCheckedChange = {
                            autoConfirmSos = it
                            viewModel.updatePreferences(speechRate.toDouble(), voiceGuidance, autoConfirmSos, darkTheme)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("High-Contrast Deep Navy Mode", style = MaterialTheme.typography.titleMedium)
                        Text("Switch between dark navy and crisp light palette", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = darkTheme,
                        onCheckedChange = {
                            darkTheme = it
                            viewModel.updatePreferences(speechRate.toDouble(), voiceGuidance, autoConfirmSos, darkTheme)
                        }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onSignOutClick,
            modifier = Modifier.fillMaxWidth().height(56.dp).testTag("sign_out_button"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Sign Out", style = MaterialTheme.typography.titleMedium)
        }
    }
}
