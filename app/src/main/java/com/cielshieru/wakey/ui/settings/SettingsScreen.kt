package com.cielshieru.wakey.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import com.cielshieru.wakey.data.calendar.getReadableCalendars
import com.cielshieru.wakey.domain.model.AlarmConfig
import com.cielshieru.wakey.domain.model.DiscoveryMode
import com.cielshieru.wakey.domain.model.BedtimeReminderMode
import com.cielshieru.wakey.domain.model.PermissionEntry
import com.cielshieru.wakey.domain.model.PermissionStatus
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
private fun DefaultNumberTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    defaultValue: Int,
    min: Int,
    max: Int,
    validationLabel: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text("$defaultValue (default)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            supportingText = {
                ValidationSupportingText(value, min, max, validationLabel)
            }
        )
    }
}

@Composable
private fun ValidationSupportingText(
    value: String,
    min: Int,
    max: Int,
    label: String
) {
    val intValue = value.toIntOrNull()
    if (intValue != null && (intValue < min || intValue > max)) {
        Text(
            text = "$label must be $min-$max",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExposedDropdownCalendarPicker(
    state: CalendarDropdownUiState,
    label: String,
    onSelectCalendar: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = state.calendars.find { it.id == state.selectedId }?.displayName ?: "Select a calendar",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(),
            enabled = state.permissionGranted,
            supportingText = {
                if (state.permissionDenied) {
                    Text("Permission denied — grant in app settings")
                } else if (!state.permissionGranted) {
                    Text("Permission required")
                } else if (state.isLoading) {
                    Text("Loading calendars...")
                }
            }
        )

        ExposedDropdownMenu(
            expanded = expanded && state.permissionGranted && !state.isLoading,
            onDismissRequest = { expanded = false }
        ) {
            if (state.calendars.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("No calendars available") },
                    onClick = { expanded = false }
                )
            } else {
                state.calendars.forEach { calendar ->
                    DropdownMenuItem(
                        text = { Text(calendar.displayName) },
                        onClick = {
                            onSelectCalendar(calendar.id)
                            expanded = false
                        },
                        leadingIcon = {
                            if (calendar.id == state.selectedId) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiSelectCalendarPicker(
    state: MultiSelectCalendarPickerUiState,
    label: String,
    onCalendarToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    val selectedDisplayText = when {
        state.selectedIds.isEmpty() -> "Select calendars"
        state.selectedIds.size <= 2 -> {
            state.calendars
                .filter { it.id in state.selectedIds }
                .joinToString(", ") { it.displayName }
        }
        else -> {
            val count = state.selectedIds.size
            "$count calendars selected"
        }
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedDisplayText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(),
            enabled = state.permissionGranted,
            supportingText = {
                if (state.permissionDenied) {
                    Text("Permission denied — grant in app settings")
                } else if (!state.permissionGranted) {
                    Text("Permission required")
                } else if (state.isLoading) {
                    Text("Loading calendars...")
                }
            }
        )

        ExposedDropdownMenu(
            expanded = expanded && state.permissionGranted && !state.isLoading,
            onDismissRequest = { expanded = false }
        ) {
            if (state.calendars.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("No calendars available") },
                    onClick = { expanded = false }
                )
            } else {
                state.calendars.forEach { calendar ->
                    val isSelected = calendar.id in state.selectedIds
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { onCalendarToggle(calendar.id) }
                                )
                                Text(calendar.displayName)
                            }
                        },
                        onClick = {
                            onCalendarToggle(calendar.id)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onNavigateToRingtonePicker: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val savedServerSettings by viewModel.savedServerSettings.collectAsState()
    val tailcatState by viewModel.tailcatState.collectAsState()
    val scanTailcat = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::pairTailcat)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navigateBack: () -> Unit = {
        scope.launch {
            viewModel.flushPendingAutoSave()
            onNavigateBack()
        }
    }
    BackHandler(onBack = navigateBack)
    var showTestAlarmDialog by remember { mutableStateOf(false) }
    val testAlarmCount = (uiState.maxRepeats.toIntOrNull() ?: AlarmConfig.DEFAULT_MAX_REPEATS)
        .coerceIn(1, 20)

    LaunchedEffect(savedServerSettings.discoveryMode, savedServerSettings.remoteServerUrl) {
        if (savedServerSettings.discoveryMode == DiscoveryMode.RemoteServer) {
            viewModel.fetchServerStatus()
        }
    }

    val postNotificationsGranted = uiState.permissionStatus
        .firstOrNull { it.permission == "POST_NOTIFICATIONS" }
        ?.status == PermissionStatus.Granted

    LaunchedEffect(uiState.onlineCalendarPicker.permissionGranted, uiState.discoveryMode, uiState.externalEnabled) {
        val calendarsNeedLoading =
            uiState.onlineCalendarPicker.calendars.isEmpty() ||
                uiState.campusCalendarPicker.calendars.isEmpty() ||
                uiState.externalEventCalendarPicker.calendars.isEmpty()
        val anyPickerLoading =
            uiState.onlineCalendarPicker.isLoading ||
                uiState.campusCalendarPicker.isLoading ||
                uiState.externalEventCalendarPicker.isLoading

        if ((uiState.discoveryMode == DiscoveryMode.DeviceCalendar || uiState.externalEnabled) &&
            uiState.onlineCalendarPicker.permissionGranted &&
            calendarsNeedLoading &&
            !anyPickerLoading
        ) {
            viewModel.setDeviceCalendarLoading(true)
            try {
                viewModel.loadDeviceCalendars(getReadableCalendars(context))
            } catch (e: kotlinx.coroutines.CancellationException) {
                viewModel.setDeviceCalendarLoading(false)
                throw e
            } catch (e: Exception) {
                viewModel.setDeviceCalendarLoading(false)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissionState(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setPermissionGranted("READ_CALENDAR", true)
        } else {
            viewModel.setPermissionGranted("READ_CALENDAR", false)
        }
    }

    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setPermissionGranted("POST_NOTIFICATIONS", granted)
    }

    val permissionLauncherMap = remember {
        mapOf(
            "POST_NOTIFICATIONS" to { postNotificationsLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) },
            "READ_CALENDAR" to { permissionLauncher.launch(android.Manifest.permission.READ_CALENDAR) }
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            item {
                Text(
                    "Changes save automatically. Alarm schedules refresh after edits settle.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Text("Alarm Offsets", style = MaterialTheme.typography.titleLarge)
            }

            item {
                DefaultNumberTextField(
                    value = uiState.onlineOffset,
                    onValueChange = viewModel::updateOnlineOffset,
                    label = "Online offset (minutes)",
                    defaultValue = 60,
                    min = 1,
                    max = 720,
                    validationLabel = "Online offset"
                )
            }

            item {
                DefaultNumberTextField(
                    value = uiState.campusOffset,
                    onValueChange = viewModel::updateCampusOffset,
                    label = "Campus offset (minutes)",
                    defaultValue = 90,
                    min = 1,
                    max = 720,
                    validationLabel = "Campus offset"
                )
            }

            item {
                Text("SIT-ICS-Go Discovery", style = MaterialTheme.typography.titleLarge)
            }

            item {
                DiscoveryModeSegmentedButton(
                    selectedMode = uiState.discoveryMode,
                    onModeSelected = viewModel::selectDiscoveryMode
                )
            }

            if (uiState.discoveryMode == DiscoveryMode.RemoteServer) {
                item {
                    OutlinedTextField(
                        value = uiState.remoteServerUrl,
                        onValueChange = viewModel::updateRemoteServerUrl,
                        label = { Text("Remote Server URL") },
                        placeholder = { Text("http://localhost:42748") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = {
                            Text("URL of your SIT-ICS-Go server running wakey-sitizen plugin")
                        }
                    )
                }
            }

            if (savedServerSettings.discoveryMode == DiscoveryMode.RemoteServer) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Use Tailcat", modifier = Modifier.weight(1f))
                            Switch(checked = tailcatState.enabled, onCheckedChange = viewModel::toggleTailcat)
                        }
                        if (tailcatState.enabled) {
                            Button(onClick = {
                                scanTailcat.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt("Scan the server pairing code").setBeepEnabled(false))
                            }) { Text("Scan pairing QR code") }
                            if (tailcatState.pairing) {
                                OutlinedButton(onClick = viewModel::cancelTailcatPairing) { Text("Cancel pairing") }
                            }
                            tailcatState.message?.let { Text(it) }
                        }
                    }
                }
                item {
                    RemoteServerStatusCard(
                        state = uiState,
                        onRefresh = viewModel::requestServerRefresh
                    )
                }
            }

            if (uiState.discoveryMode == DiscoveryMode.DeviceCalendar) {
                item {
                    Text("Online Timetable Calendar", style = MaterialTheme.typography.titleMedium)
                }

                item {
                    ExposedDropdownCalendarPicker(
                        state = uiState.onlineCalendarPicker,
                        label = "Online Timetable Calendar",
                        onSelectCalendar = viewModel::selectOnlineCalendar
                    )
                }

                item {
                    Text("In-Campus Timetable Calendar", style = MaterialTheme.typography.titleMedium)
                }

                item {
                    ExposedDropdownCalendarPicker(
                        state = uiState.campusCalendarPicker,
                        label = "In-Campus Timetable Calendar",
                        onSelectCalendar = viewModel::selectCampusCalendar
                    )
                }

                item {
                    if (uiState.onlineCalendarPicker.permissionGranted &&
                        uiState.onlineCalendarPicker.calendars.isEmpty() &&
                        !uiState.onlineCalendarPicker.isLoading
                    ) {
                        Text(
                            "No readable calendars found on this device",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            item {
                Text("Repeat Pattern", style = MaterialTheme.typography.titleLarge)
            }

            item {
                DefaultNumberTextField(
                    value = uiState.repeatInterval,
                    onValueChange = viewModel::updateRepeatInterval,
                    label = "Repeat interval (minutes, 1-30)",
                    defaultValue = 5,
                    min = 1,
                    max = 30,
                    validationLabel = "Repeat interval"
                )
            }

            item {
                DefaultNumberTextField(
                    value = uiState.maxRepeats,
                    onValueChange = viewModel::updateMaxRepeats,
                    label = "Max repeats (1-20)",
                    defaultValue = 6,
                    min = 1,
                    max = 20,
                    validationLabel = "Max repeats"
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = uiState.bedtimeEnabled,
                        onCheckedChange = viewModel::toggleBedtimeEnabled
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Enable bedtime reminders")
                }
            }

            if (uiState.bedtimeEnabled) {
                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = uiState.bedtimeReminderMode == BedtimeReminderMode.Relative,
                            onClick = { viewModel.selectBedtimeReminderMode(BedtimeReminderMode.Relative) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) { Text("Relative") }
                        SegmentedButton(
                            selected = uiState.bedtimeReminderMode == BedtimeReminderMode.Absolute,
                            onClick = { viewModel.selectBedtimeReminderMode(BedtimeReminderMode.Absolute) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) { Text("Absolute") }
                    }

                    if (uiState.bedtimeReminderMode == BedtimeReminderMode.Relative) {
                        DefaultNumberTextField(
                            value = uiState.bedtimeOffset,
                            onValueChange = viewModel::updateBedtimeOffset,
                            label = "Reminder before bedtime (minutes, 5-1440)",
                            defaultValue = 30,
                            min = 5,
                            max = 1440,
                            validationLabel = "Bedtime offset"
                        )
                    } else {
                        OutlinedTextField(
                            value = uiState.bedtimeAbsoluteTime,
                            onValueChange = viewModel::updateBedtimeAbsoluteTime,
                            label = { Text("Notify at (24-hour HH:mm)") },
                            placeholder = { Text("19:00") },
                            singleLine = true,
                            supportingText = { Text("Notify at this time on the evening of the calculated bedtime.") }
                        )
                    }

                    DefaultNumberTextField(
                        value = uiState.sleepDuration,
                        onValueChange = viewModel::updateSleepDuration,
                        label = "Target sleep (hours, 1-24)",
                        defaultValue = 8,
                        min = 1,
                        max = 24,
                        validationLabel = "Target sleep"
                    )
                }

            }

            if (uiState.bedtimeEnabled && !postNotificationsGranted) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Bedtime reminders require notification permission.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { postNotificationsLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("Grant")
                            }
                        }
                    }
                }
            }

            item {
                Text("Ringtones", style = MaterialTheme.typography.titleLarge)
            }

            item {
                Button(
                    onClick = { onNavigateToRingtonePicker() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Manage Ringtones")
                }
            }

            item {
                Text("External Events", style = MaterialTheme.typography.titleLarge)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = uiState.externalEnabled,
                        onCheckedChange = viewModel::toggleExternalEvents
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Enable external event adjustment")
                }
            }

            if (uiState.externalEnabled) {
                item {
                    DefaultNumberTextField(
                        value = uiState.externalBuffer,
                        onValueChange = viewModel::updateExternalBuffer,
                        label = "Buffer minutes (1-720)",
                        defaultValue = 30,
                        min = 1,
                        max = 720,
                        validationLabel = "Buffer"
                    )
                }

                item {
                    MultiSelectCalendarPicker(
                        state = uiState.externalEventCalendarPicker,
                        onCalendarToggle = viewModel::toggleExternalEventCalendar,
                        label = "External Event Calendars"
                    )
                }

                item {
                    if (uiState.externalEventCalendarPicker.permissionGranted &&
                        uiState.externalEventCalendarPicker.calendars.isEmpty() &&
                        !uiState.externalEventCalendarPicker.isLoading
                    ) {
                        Text(
                            "No readable calendars found on this device",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            item {
                Text("Debug", style = MaterialTheme.typography.titleLarge)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = uiState.debugModeEnabled,
                        onCheckedChange = viewModel::toggleDebugMode
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Enable debug mode")
                }
            }

            if (uiState.debugModeEnabled) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Debug mode overrides may produce unexpected alarm behavior. Do not use in production.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                item {
                    Button(
                        onClick = { showTestAlarmDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Test Alarm Now")
                    }
                }

                item {
                    val context = LocalContext.current
                    var showDatePicker by remember { mutableStateOf(false) }
                    val selectedDateText = uiState.targetDateMillis?.let { millis ->
                        val instant = Instant.ofEpochMilli(millis)
                        val date = instant.atZone(ZoneId.systemDefault()).toLocalDate()
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(java.util.Date(millis))
                    } ?: "Select target date"

                    Button(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(selectedDateText)
                    }

                    if (showDatePicker) {
                        var selectedInstant by remember { mutableStateOf<Instant?>(null) }
                        val initialDate = uiState.targetDateMillis?.let { millis ->
                            Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
                        }
                        val datePickerState = rememberDatePickerState(
                            initialSelectedDate = initialDate
                        )
                        DatePickerDialog(
                            onDismissRequest = { showDatePicker = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    datePickerState.selectedDateMillis?.let { millis ->
                                        viewModel.setTargetDate(millis)
                                    }
                                    showDatePicker = false
                                }) {
                                    Text("OK")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    showDatePicker = false
                                }) {
                                    Text("Cancel")
                                }
                            }
                        ) {
                            DatePicker(
                                state = datePickerState,
                                showModeToggle = true
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            viewModel.setTargetDate(null)
                        }) {
                            Text("Clear date")
                        }
                    }
                }
            }

            item {
                Text("Pebble integration", style = MaterialTheme.typography.titleLarge)
            }

            item {
                PebbleExportCard()
            }

            item {
                Text("Permissions", style = MaterialTheme.typography.titleLarge)
            }

            items(uiState.permissionStatus, key = { it.permission }) { entry ->
                PermissionCard(
                    entry = entry,
                    onRequestPermission = { permissionLauncherMap[entry.permission]?.invoke() },
                    onOpenSettings = { viewModel.openAppSettings(context) }
                )
            }
        }

    }

    if (showTestAlarmDialog) {
        AlertDialog(
            onDismissRequest = { showTestAlarmDialog = false },
            title = { Text("Select test alarm number") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (1..testAlarmCount).forEach { alarmNumber ->
                        OutlinedButton(
                            onClick = {
                                showTestAlarmDialog = false
                                viewModel.testAlarmNow(alarmNumber)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Alarm $alarmNumber")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTestAlarmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun formatServerFetchTime(value: String?): String {
    if (value.isNullOrBlank()) return "No fetch job has run yet"
    return runCatching {
        Instant.parse(value)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
    }.getOrDefault(value)
}

private fun formatServerStatus(value: String): String = when (value.lowercase()) {
    "running" -> "Running"
    "finished" -> "Finished"
    "successful" -> "Successful"
    "failed" -> "Failed"
    else -> "Unknown"
}

private fun formatFingerprint(value: String): String =
    value.chunked(16).joinToString(" ")

@Composable
private fun RemoteServerStatusCard(
    state: SettingsUiState,
    onRefresh: () -> Unit
) {
    var detailsExpanded by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Remote Server Status", style = MaterialTheme.typography.titleMedium)

            if (state.serverStatusLoading) {
                Text("Loading server status…", style = MaterialTheme.typography.bodySmall)
            }
            state.serverStatusError?.let { message ->
                Text(
                    text = "Unable to load server status: $message",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            state.serverRefreshMessage?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall)
            }

            val status = state.serverStatus
            if (status != null) {
                Text(
                    text = "Last fetch job: ${formatServerFetchTime(status.last_fetch_job_time)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Job status: ${formatServerStatus(status.job_status)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "IN4SIT: ${formatServerStatus(status.last_status_in4sit)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "xSITe: ${formatServerStatus(status.last_status_xsite)}",
                    style = MaterialTheme.typography.bodyMedium
                )

                TextButton(onClick = { detailsExpanded = !detailsExpanded }) {
                    Text(if (detailsExpanded) "Collapse details" else "Expand to view details")
                }

                if (detailsExpanded) {
                    Text("ETags", style = MaterialTheme.typography.titleSmall)
                    if (status.etags.isEmpty()) {
                        Text("No ETags reported", style = MaterialTheme.typography.bodySmall)
                    } else {
                        status.etags.toSortedMap().forEach { (path, etag) ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(path, style = MaterialTheme.typography.labelMedium)
                                Text(
                                    formatFingerprint(etag),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("SHA-256 file hashes", style = MaterialTheme.typography.titleSmall)
                    if (status.sha256.isEmpty()) {
                        Text("No file hashes reported", style = MaterialTheme.typography.bodySmall)
                    } else {
                        status.sha256.toSortedMap().forEach { (filename, hash) ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(filename, style = MaterialTheme.typography.labelMedium)
                                Text(
                                    formatFingerprint(hash),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onRefresh,
                enabled = !state.serverRefreshInProgress
            ) {
                Text(if (state.serverRefreshInProgress) "Scheduling refresh…" else "Fetch now")
            }
        }
    }
}
@Composable
private fun DiscoveryModeSegmentedButton(
    selectedMode: DiscoveryMode,
    onModeSelected: (DiscoveryMode) -> Unit
) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth()
    ) {
        SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            selected = selectedMode == DiscoveryMode.DeviceCalendar,
            onClick = { onModeSelected(DiscoveryMode.DeviceCalendar) },
            icon = {
                if (selectedMode == DiscoveryMode.DeviceCalendar) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                }
            }
        ) {
            Text("Device Calendar")
        }

        SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            selected = selectedMode == DiscoveryMode.RemoteServer,
            onClick = { onModeSelected(DiscoveryMode.RemoteServer) },
            icon = {
                if (selectedMode == DiscoveryMode.RemoteServer) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                }
            }
        ) {
            Text("Remote Server")
        }
    }
}

@Composable
fun PermissionCard(
    entry: PermissionEntry,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val icon = when (entry.status) {
        PermissionStatus.Granted -> Icons.Default.CheckCircle
        else -> Icons.Default.Warning
    }

    val statusColor = if (entry.status == PermissionStatus.Granted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }

    val statusText = when (entry.status) {
        PermissionStatus.Granted -> "Granted"
        PermissionStatus.Denied -> "Denied"
        PermissionStatus.Required -> "Required"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = statusColor
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = entry.featureName,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = statusColor
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = entry.justification,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (entry.isRuntimePermission && entry.status != PermissionStatus.Granted) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onRequestPermission) {
                    Text("Grant")
                }
            }
        }
    }
}
