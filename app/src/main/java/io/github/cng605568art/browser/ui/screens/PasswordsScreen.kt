// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.passwords.CsvLogins
import io.github.cng605568art.browser.passwords.LoginInput
import io.github.cng605568art.browser.passwords.LoginStore
import io.github.cng605568art.browser.passwords.SavedLogin
import io.github.cng605568art.browser.passwords.UnlockResult
import io.github.cng605568art.browser.passwords.rememberDeviceUnlock
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.SectionHeader
import io.github.cng605568art.browser.ui.components.SettingRow
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saved passwords, shown only after the fingerprint, face or screen lock is confirmed. */
@Composable
fun PasswordsScreen(container: AppContainer, ui: BrowserUiController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vault by container.logins.vault.collectAsStateWithLifecycle()
    var unlocked by remember { mutableStateOf(ui.passwordsUnlocked()) }
    var noScreenLock by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<SavedLogin?>(null) }
    var editing by remember { mutableStateOf<SavedLogin?>(null) }
    var adding by remember { mutableStateOf(false) }

    val unlock = rememberDeviceUnlock("Unlock saved passwords") { result ->
        when (result) {
            UnlockResult.Unlocked -> {
                ui.markPasswordsUnlocked()
                unlocked = true
            }
            UnlockResult.NoScreenLock -> {
                // Nothing to check against; say so instead of pretending the list is protected.
                noScreenLock = true
                unlocked = true
            }
            UnlockResult.Cancelled -> Unit
            is UnlockResult.Failed -> container.messages.show("Couldn't unlock: ${result.message}")
        }
    }
    LaunchedEffect(Unit) { if (!unlocked) unlock() }

    val importCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { container.messages.show(importLogins(context, container.logins, uri)) }
    }

    ScreenScaffold(
        title = "Passwords",
        onBack = ui::closeScreen,
        actions = {
            if (unlocked) {
                ToolbarButton(BrowserIcons.Add, "Add password", { adding = true })
                ToolbarButton(
                    BrowserIcons.Download,
                    "Import passwords from a CSV file",
                    { importCsv.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) },
                )
            }
        },
    ) {
        if (!unlocked) {
            LockedNotice(onUnlock = unlock)
            return@ScreenScaffold
        }
        val current = vault
        val logins = remember(current, filter) {
            val text = filter.trim()
            current?.logins.orEmpty()
                .filter { text.isEmpty() || it.origin.contains(text, true) || it.username.contains(text, true) }
                .sortedWith(compareBy({ siteOf(it.origin) }, { it.username.lowercase() }))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (noScreenLock) item { NoScreenLockBanner() }
            item {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Search passwords") },
                    leadingIcon = { Icon(BrowserIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                )
            }
            if (current != null && logins.isEmpty()) {
                item {
                    Text(
                        if (current.logins.isEmpty()) {
                            "No saved passwords yet. When you sign in to a site, Kestrel offers to save the password. " +
                                "You can also import a CSV export from Chrome, Firefox or Bitwarden with the import button above."
                        } else {
                            "No saved passwords match \"$filter\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(logins, key = { it.guid }) { login ->
                LoginRow(login, onClick = { shown = login })
                Hairline(Modifier.padding(start = 56.dp))
            }
            val neverSaved = current?.neverSave.orEmpty().sorted()
            if (neverSaved.isNotEmpty()) {
                item { SectionHeader("Never saved for") }
                items(neverSaved, key = { "never-$it" }) { origin ->
                    SettingRow(
                        title = siteOf(origin),
                        subtitle = origin,
                        trailing = {
                            ToolbarButton(BrowserIcons.Delete, "Allow saving for ${siteOf(origin)}", { container.logins.allowSaving(origin) })
                        },
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    shown?.let { login ->
        LoginDetailsDialog(
            login = login,
            onDismiss = { shown = null },
            onCopy = { label, text, sensitive -> copy(context, label, text, sensitive) },
            onOpenSite = {
                shown = null
                ui.newTab(login.origin)
            },
            onEdit = {
                shown = null
                editing = login
            },
            onDelete = {
                container.prompts.confirm(
                    title = "Delete this password?",
                    message = "${siteOf(login.origin)} · ${login.username.ifEmpty { "no username" }}",
                    confirmLabel = "Delete",
                    destructive = true,
                ) { confirmed ->
                    if (confirmed) {
                        container.logins.delete(login.guid)
                        shown = null
                    }
                }
            },
        )
    }
    if (adding || editing != null) {
        EditLoginDialog(
            login = editing,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { input ->
                container.logins.save(input)
                adding = false
                editing = null
            },
        )
    }
}

@Composable
private fun LockedNotice(onUnlock: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(BrowserIcons.Lock, contentDescription = null, modifier = Modifier.size(28.dp))
            Text("Saved passwords are locked", style = MaterialTheme.typography.titleMedium)
            Text(
                "Confirm it's you with your fingerprint, face or screen lock to see them.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onUnlock, shape = MaterialTheme.shapes.small) { Text("Unlock") }
        }
    }
}

@Composable
private fun NoScreenLockBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BrowserIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            "This phone has no screen lock, so anyone holding it can see these passwords. " +
                "Set a PIN, pattern or password in Android settings to protect them.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun LoginRow(login: SavedLogin, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BrowserIcons.Key, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(siteOf(login.origin), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                login.username.ifEmpty { "No username" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LoginDetailsDialog(
    login: SavedLogin,
    onDismiss: () -> Unit,
    onCopy: (label: String, text: String, sensitive: Boolean) -> Unit,
    onOpenSite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(siteOf(login.origin)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onEdit) { Text("Edit") }
            }
        },
        text = {
            Column {
                DetailRow(label = "Site", value = login.origin) {
                    ToolbarButton(BrowserIcons.OpenInNew, "Open ${siteOf(login.origin)}", onOpenSite)
                }
                Hairline()
                DetailRow(label = "Username", value = login.username.ifEmpty { "No username" }) {
                    if (login.username.isNotEmpty()) {
                        ToolbarButton(BrowserIcons.Copy, "Copy username", { onCopy("Username", login.username, false) })
                    }
                }
                Hairline()
                DetailRow(
                    label = "Password",
                    value = if (revealed) login.password else "•".repeat(login.password.length.coerceIn(8, 16)),
                    monospace = revealed,
                ) {
                    ToolbarButton(
                        if (revealed) BrowserIcons.EyeOff else BrowserIcons.Eye,
                        if (revealed) "Hide password" else "Show password",
                        { revealed = !revealed },
                    )
                    ToolbarButton(BrowserIcons.Copy, "Copy password", { onCopy("Password", login.password, true) })
                }
            }
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String, monospace: Boolean = false, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (monospace) FontFamily.Monospace else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        actions()
    }
}

/** Adds a password by hand, or edits a saved one. */
@Composable
private fun EditLoginDialog(login: SavedLogin?, onDismiss: () -> Unit, onSave: (LoginInput) -> Unit) {
    var site by remember { mutableStateOf(login?.origin.orEmpty()) }
    var username by remember { mutableStateOf(login?.username.orEmpty()) }
    val password = rememberTextFieldState(login?.password.orEmpty())
    var revealed by remember { mutableStateOf(false) }
    val origin = LoginStore.originOf(site)
    val valid = origin != null && password.text.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (login == null) "Add password" else "Edit password") },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (origin != null) {
                        onSave(
                            LoginInput(
                                origin = origin,
                                username = username,
                                password = password.text.toString(),
                                formActionOrigin = login?.formActionOrigin,
                                httpRealm = login?.httpRealm,
                                guid = login?.guid,
                            ),
                        )
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column {
                OutlinedTextField(
                    value = site,
                    onValueChange = { site = it },
                    label = { Text("Site (example.com)") },
                    singleLine = true,
                    isError = site.isNotBlank() && origin == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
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
                            if (revealed) BrowserIcons.EyeOff else BrowserIcons.Eye,
                            if (revealed) "Hide password" else "Show password",
                            { revealed = !revealed },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

private fun siteOf(origin: String): String = Urls.siteKey(origin) ?: origin

/** Copies text; passwords are marked sensitive so Android 13+ hides them in the clipboard preview. */
private fun copy(context: Context, label: String, text: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private suspend fun importLogins(context: Context, store: LoginStore, uri: Uri): String {
    val text = try {
        withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        } ?: return "The file couldn't be opened."
    } catch (e: IOException) {
        return "Couldn't read the file: ${e.message ?: e.javaClass.simpleName}"
    } catch (e: SecurityException) {
        return "The browser wasn't allowed to read that file."
    }
    val parsed = try {
        CsvLogins.parse(text)
    } catch (e: CsvLogins.FormatException) {
        return e.message ?: "This isn't a password export."
    }
    if (parsed.logins.isEmpty()) return "No passwords found in the file."
    val (added, updated) = store.import(parsed.logins)
    val skipped = if (parsed.skipped > 0) ", ${parsed.skipped} rows skipped" else ""
    return "Imported: $added new, $updated updated$skipped. Delete the CSV file now: it isn't encrypted."
}
