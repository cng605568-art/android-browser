// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.text.format.DateFormat
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.permissions.PermissionBroker
import io.github.cng605568art.browser.prompts.PromptController
import io.github.cng605568art.browser.prompts.UiPrompt
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import java.io.File
import java.io.IOException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Shows the first waiting prompt; answering it reveals the next one. */
@Composable
fun PromptHost(controller: PromptController, permissions: PermissionBroker, messages: UserMessages) {
    val prompts by controller.prompts.collectAsStateWithLifecycle()
    val prompt = prompts.firstOrNull() ?: return
    key(prompt.id) {
        when (prompt) {
            is UiPrompt.Alert -> AlertPromptDialog(prompt)
            is UiPrompt.Confirm -> ConfirmDialog(prompt)
            is UiPrompt.TextInput -> TextInputDialog(prompt)
            is UiPrompt.Credentials -> CredentialsDialog(prompt)
            is UiPrompt.Choice -> ChoiceDialog(prompt)
            is UiPrompt.ColorPick -> ColorDialog(prompt)
            is UiPrompt.DateTime -> DateTimeDialog(prompt)
            is UiPrompt.FilePick -> FilePicker(prompt, permissions, messages)
            is UiPrompt.ExtensionPermissions -> ExtensionPermissionsDialog(prompt)
            is UiPrompt.LoginSave -> LoginSaveDialog(prompt)
            is UiPrompt.LoginSelect -> LoginSelectDialog(prompt)
        }
    }
}

@Composable
private fun AlertPromptDialog(prompt: UiPrompt.Alert) {
    AlertDialog(
        onDismissRequest = prompt.onDismiss,
        confirmButton = { TextButton(onClick = prompt.onDismiss) { Text("OK") } },
        title = if (prompt.title != null) {
            { Text(prompt.title) }
        } else {
            null
        },
        text = { ScrollingMessage(prompt.message) },
    )
}

@Composable
private fun ConfirmDialog(prompt: UiPrompt.Confirm) {
    AlertDialog(
        onDismissRequest = { prompt.onResult(false) },
        confirmButton = {
            TextButton(onClick = { prompt.onResult(true) }) {
                Text(
                    prompt.confirmLabel,
                    color = if (prompt.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = { prompt.onResult(false) }) { Text(prompt.dismissLabel) } },
        title = { Text(prompt.title) },
        text = if (prompt.message != null) {
            { ScrollingMessage(prompt.message) }
        } else {
            null
        },
    )
}

@Composable
private fun TextInputDialog(prompt: UiPrompt.TextInput) {
    var value by remember { mutableStateOf(prompt.initialValue) }
    AlertDialog(
        onDismissRequest = { prompt.onResult(null) },
        confirmButton = { TextButton(onClick = { prompt.onResult(value) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { prompt.onResult(null) }) { Text("Cancel") } },
        title = if (prompt.title != null) {
            { Text(prompt.title) }
        } else {
            null
        },
        text = {
            Column {
                if (prompt.message != null) {
                    Text(prompt.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(value = value, onValueChange = { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
    )
}

@Composable
private fun CredentialsDialog(prompt: UiPrompt.Credentials) {
    var username by remember { mutableStateOf(prompt.initialUsername) }
    val password = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = prompt.onCancel,
        confirmButton = { TextButton(onClick = { prompt.onResult(username, password.text.toString()) }) { Text("Sign in") } },
        dismissButton = { TextButton(onClick = prompt.onCancel) { Text("Cancel") } },
        title = { Text(prompt.title ?: "Sign in") },
        text = {
            Column {
                if (prompt.message != null) {
                    Text(prompt.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                }
                if (!prompt.passwordOnly) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedSecureTextField(
                    state = password,
                    label = { Text("Password") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@Composable
private fun ChoiceDialog(prompt: UiPrompt.Choice) {
    var selected by remember {
        mutableStateOf(prompt.options.filter { it.selected && it.enabled }.map { it.id }.toSet())
    }
    AlertDialog(
        onDismissRequest = { prompt.onResult(null) },
        confirmButton = {
            if (prompt.multiple) {
                TextButton(onClick = { prompt.onResult(selected.toList()) }) { Text("OK") }
            } else {
                TextButton(onClick = { prompt.onResult(null) }) { Text("Cancel") }
            }
        },
        dismissButton = if (prompt.multiple) {
            { TextButton(onClick = { prompt.onResult(null) }) { Text("Cancel") } }
        } else {
            null
        },
        title = if (prompt.title != null) {
            { Text(prompt.title) }
        } else {
            null
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(prompt.options) { option ->
                    when {
                        option.isSeparator -> HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        option.isGroupHeader -> Text(
                            option.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                        )
                        else -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(enabled = option.enabled) {
                                    if (prompt.multiple) {
                                        selected = if (option.id in selected) selected - option.id else selected + option.id
                                    } else {
                                        prompt.onResult(listOf(option.id))
                                    }
                                }
                                .padding(start = (option.depth * 12).dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (prompt.multiple) {
                                Checkbox(checked = option.id in selected, onCheckedChange = null, enabled = option.enabled)
                            } else {
                                RadioButton(selected = option.id in selected, onClick = null, enabled = option.enabled)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                option.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (option.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun ColorDialog(prompt: UiPrompt.ColorPick) {
    var hex by remember { mutableStateOf(prompt.initial.uppercase()) }
    val parsed = parseHexColor(hex)
    val swatches = (prompt.presets + DEFAULT_SWATCHES).distinctBy { it.lowercase() }.take(24)
    AlertDialog(
        onDismissRequest = { prompt.onResult(null) },
        confirmButton = {
            TextButton(onClick = { prompt.onResult(hex.lowercase()) }, enabled = parsed != null) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { prompt.onResult(null) }) { Text("Cancel") } },
        title = { Text("Choose a colour") },
        text = {
            Column {
                swatches.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        row.forEach { swatch ->
                            val color = parseHexColor(swatch)
                            if (color != null) {
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(MaterialTheme.shapes.extraSmall)
                                        .background(color)
                                        .border(
                                            width = if (swatch.equals(hex, ignoreCase = true)) 2.dp else 1.dp,
                                            color = if (swatch.equals(hex, ignoreCase = true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = MaterialTheme.shapes.extraSmall,
                                        )
                                        .clickable { hex = swatch.uppercase() },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(parsed ?: Color.Transparent)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraSmall),
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { hex = it.trim().take(7) },
                        label = { Text("Hex (#RRGGBB)") },
                        singleLine = true,
                        isError = parsed == null,
                    )
                }
            }
        },
    )
}

private val DEFAULT_SWATCHES = listOf(
    "#000000", "#5B5E66", "#A1A3A9", "#FFFFFF", "#C2550E", "#FF9A52",
    "#B3261E", "#E8A33D", "#2E7D32", "#00796B", "#1565C0", "#6D4C41",
)

private fun parseHexColor(value: String): Color? {
    val match = Regex("^#([0-9a-fA-F]{6})$").find(value) ?: return null
    return Color(0xFF000000 or match.groupValues[1].toLong(16))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeDialog(prompt: UiPrompt.DateTime) {
    val context = LocalContext.current
    val kind = prompt.kind
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
    val needsDate = kind != UiPrompt.DateTime.Kind.TIME
    val needsTime = kind == UiPrompt.DateTime.Kind.TIME || kind == UiPrompt.DateTime.Kind.DATETIME_LOCAL

    if (needsDate && pickedDate == null) {
        val initial = parseDate(kind, prompt.initial) ?: LocalDate.now()
        val min = prompt.min?.let { parseDate(kind, it) }
        val max = prompt.max?.let { parseDate(kind, it) }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val day = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return (min == null || !day.isBefore(min)) && (max == null || !day.isAfter(max))
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = { prompt.onResult(null) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = state.selectedDateMillis ?: return@TextButton
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        if (needsTime) pickedDate = date else prompt.onResult(formatDate(kind, date))
                    },
                ) { Text(if (needsTime) "Next" else "OK") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { prompt.onResult("") }) { Text("Clear") }
                    TextButton(onClick = { prompt.onResult(null) }) { Text("Cancel") }
                }
            },
        ) {
            DatePicker(state = state)
        }
        return
    }

    val initialTime = parseTime(prompt.initial) ?: LocalTime.now()
    val timeState = rememberTimePickerState(
        initialHour = initialTime.hour,
        initialMinute = initialTime.minute,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = { prompt.onResult(null) },
        confirmButton = {
            TextButton(
                onClick = {
                    val time = String.format(Locale.ROOT, "%02d:%02d", timeState.hour, timeState.minute)
                    val date = pickedDate
                    prompt.onResult(if (date != null) "${date}T$time" else time)
                },
            ) { Text("OK") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { prompt.onResult("") }) { Text("Clear") }
                TextButton(onClick = { prompt.onResult(null) }) { Text("Cancel") }
            }
        },
        text = { TimePicker(state = timeState) },
    )
}

/** Parses the HTML input value formats: 2026-12-14, 2026-12, 2026-W51, 2026-12-14T09:30. */
private fun parseDate(kind: UiPrompt.DateTime.Kind, value: String): LocalDate? {
    if (value.isBlank()) return null
    return try {
        when (kind) {
            UiPrompt.DateTime.Kind.MONTH -> YearMonth.parse(value).atDay(1)
            UiPrompt.DateTime.Kind.WEEK -> {
                val (year, week) = value.split("-W").let { it[0].toInt() to it[1].toInt() }
                LocalDate.of(year, 1, 4)
                    .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.toLong())
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            }
            else -> LocalDate.parse(value.substringBefore('T'))
        }
    } catch (e: DateTimeParseException) {
        null
    } catch (e: NumberFormatException) {
        null
    } catch (e: IndexOutOfBoundsException) {
        null
    }
}

private fun parseTime(value: String): LocalTime? {
    val time = value.substringAfter('T', value)
    if (time.isBlank() || !time.contains(':')) return null
    return try {
        LocalTime.parse(time)
    } catch (e: DateTimeParseException) {
        null
    }
}

private fun formatDate(kind: UiPrompt.DateTime.Kind, date: LocalDate): String = when (kind) {
    UiPrompt.DateTime.Kind.MONTH -> String.format(Locale.ROOT, "%04d-%02d", date.year, date.monthValue)
    UiPrompt.DateTime.Kind.WEEK ->
        String.format(Locale.ROOT, "%04d-W%02d", date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
    else -> date.toString()
}

/** Opens the system file picker or camera for a page's upload field. */
@Composable
private fun FilePicker(prompt: UiPrompt.FilePick, permissions: PermissionBroker, messages: UserMessages) {
    val context = LocalContext.current
    var captureUri by remember { mutableStateOf<Uri?>(null) }
    val openOne = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        prompt.onResult(listOfNotNull(uri))
    }
    val openMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        prompt.onResult(uris)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        prompt.onResult(if (saved) listOfNotNull(captureUri) else emptyList())
    }
    val takeVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { saved ->
        prompt.onResult(if (saved) listOfNotNull(captureUri) else emptyList())
    }

    LaunchedEffect(prompt.id) {
        val types = prompt.mimeTypes.map(::toMimeType).ifEmpty { listOf("*/*") }.toTypedArray()
        fun pickFiles() {
            try {
                if (prompt.multiple) openMany.launch(types) else openOne.launch(types)
            } catch (e: ActivityNotFoundException) {
                messages.show("No file picker app is available.")
                prompt.onResult(emptyList())
            }
        }
        if (prompt.capture == UiPrompt.FilePick.Capture.NONE) {
            pickFiles()
            return@LaunchedEffect
        }
        // Apps that declare the camera permission must hold it to use the system camera.
        permissions.request(listOf(Manifest.permission.CAMERA)) { granted ->
            if (!granted) {
                pickFiles()
                return@request
            }
            val video = prompt.capture == UiPrompt.FilePick.Capture.VIDEO
            try {
                val uri = captureTarget(context, if (video) "mp4" else "jpg")
                captureUri = uri
                if (video) takeVideo.launch(uri) else takePhoto.launch(uri)
            } catch (e: IOException) {
                messages.show("Couldn't prepare the camera: ${e.message}")
                pickFiles()
            } catch (e: ActivityNotFoundException) {
                messages.show("No camera app is available.")
                pickFiles()
            }
        }
    }
}

private fun toMimeType(accept: String): String =
    if (accept.startsWith(".")) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(accept.removePrefix(".").lowercase()) ?: "*/*"
    } else {
        accept
    }

private fun captureTarget(context: Context, extension: String): Uri {
    val directory = File(context.cacheDir, "captures").apply { mkdirs() }
    val file = File.createTempFile("capture-", ".$extension", directory)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
private fun ExtensionPermissionsDialog(prompt: UiPrompt.ExtensionPermissions) {
    AlertDialog(
        onDismissRequest = { prompt.onResult(false) },
        confirmButton = { TextButton(onClick = { prompt.onResult(true) }) { Text(prompt.confirmLabel) } },
        dismissButton = { TextButton(onClick = { prompt.onResult(false) }) { Text("Cancel") } },
        title = { Text(prompt.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (prompt.permissions.isEmpty()) {
                    Text("${prompt.extensionName} doesn't ask for any special access.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("It will be able to:", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    prompt.permissions.forEach { line ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text("•", modifier = Modifier.width(16.dp))
                            Text(line, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun LoginSaveDialog(prompt: UiPrompt.LoginSave) {
    var username by remember { mutableStateOf(prompt.initialUsername) }
    val password = rememberTextFieldState(prompt.initialPassword)
    var revealed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = prompt.onDismiss,
        icon = { Icon(BrowserIcons.Key, contentDescription = null) },
        title = { Text(if (prompt.isUpdate) "Update password for ${prompt.site}?" else "Save password for ${prompt.site}?") },
        confirmButton = {
            TextButton(
                onClick = { prompt.onSave(username, password.text.toString()) },
                enabled = password.text.isNotEmpty(),
            ) { Text(if (prompt.isUpdate) "Update" else "Save") }
        },
        dismissButton = {
            Row {
                if (!prompt.isUpdate) TextButton(onClick = prompt.onNever) { Text("Never") }
                TextButton(onClick = prompt.onDismiss) { Text("Not now") }
            }
        },
        text = {
            Column {
                Text(
                    "Passwords are encrypted and stay on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedSecureTextField(
                    state = password,
                    label = { Text("Password") },
                    textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                    trailingIcon = {
                        ToolbarButton(
                            icon = if (revealed) BrowserIcons.EyeOff else BrowserIcons.Eye,
                            contentDescription = if (revealed) "Hide password" else "Show password",
                            onClick = { revealed = !revealed },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@Composable
private fun LoginSelectDialog(prompt: UiPrompt.LoginSelect) {
    AlertDialog(
        onDismissRequest = prompt.onDismiss,
        title = { Text("Sign in to ${prompt.site}") },
        confirmButton = { TextButton(onClick = prompt.onDismiss) { Text("Cancel") } },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(prompt.options.size) { index ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { prompt.onSelect(index) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(BrowserIcons.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(prompt.options[index], style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
    )
}

@Composable
private fun ScrollingMessage(message: String) {
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Launches Android's permission dialog for requests from GeckoView and downloads. */
@Composable
fun PermissionRequestHost(broker: PermissionBroker) {
    val pending by broker.pending.collectAsStateWithLifecycle()
    var inFlight by remember { mutableStateOf<PermissionBroker.Request?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        inFlight?.let { broker.complete(it, results) }
        inFlight = null
    }
    val next = pending.firstOrNull()
    LaunchedEffect(next, inFlight) {
        if (next != null && inFlight == null) {
            inFlight = next
            launcher.launch(next.permissions.toTypedArray())
        }
    }
}
