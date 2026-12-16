// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.BuildConfig
import io.github.cng605568art.browser.extensions.ExtensionManager
import io.github.cng605568art.browser.search.SearchEngineException
import io.github.cng605568art.browser.settings.ThemeMode
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.Screen
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.SectionHeader
import io.github.cng605568art.browser.ui.components.SettingRow
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import java.time.LocalDate
import kotlinx.coroutines.launch
import org.mozilla.geckoview.StorageController

@Composable
fun SettingsScreen(container: AppContainer, ui: BrowserUiController) {
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val engines by container.searchEngines.engines.collectAsStateWithLifecycle()
    val extensions by container.extensions.extensions.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var addingEngine by remember { mutableStateOf(false) }

    fun report(message: String) = container.messages.show(message)

    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { report(container.backup.exportBackup(uri)) }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { report(container.backup.importBackup(uri)) }
    }
    val exportHtml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null) scope.launch { report(container.backup.exportBookmarksHtml(uri)) }
    }
    val importHtml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { report(container.backup.importBookmarksHtml(uri)) }
    }

    ScreenScaffold(title = "Settings", onBack = ui::closeScreen) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionHeader("Search engine")
            engines.forEach { engine ->
                SettingRow(
                    title = engine.name,
                    subtitle = if (engine.isCustom) engine.urlTemplate else null,
                    onClick = { container.searchEngines.select(engine.id) },
                    trailing = {
                        if (engine.isCustom) {
                            ToolbarButton(BrowserIcons.Delete, "Remove ${engine.name}", { container.searchEngines.remove(engine.id) })
                        }
                        RadioButton(selected = settings.searchEngineId == engine.id, onClick = { container.searchEngines.select(engine.id) })
                    },
                )
            }
            SettingRow(
                title = "Add search engine",
                subtitle = "A URL with %s, such as a SearXNG instance, or an OpenSearch description",
                icon = BrowserIcons.Add,
                onClick = { addingEngine = true },
            )
            Hairline()

            SectionHeader("Desktop mode")
            SettingRow(
                title = "Request desktop sites by default",
                subtitle = "Full desktop layouts for Google Docs, Notion, Figma and GitHub. You can still switch each site from the menu.",
                icon = BrowserIcons.Desktop,
                onClick = { container.desktopMode.setDefault(!settings.desktopModeByDefault) },
                trailing = {
                    Switch(checked = settings.desktopModeByDefault, onCheckedChange = container.desktopMode::setDefault)
                },
            )
            val rules = settings.desktopSites.map { it to true } + settings.mobileSites.map { it to false }
            rules.sortedBy { it.first }.forEach { (site, desktop) ->
                SettingRow(
                    title = site,
                    subtitle = if (desktop) "Always desktop site" else "Always mobile site",
                    icon = if (desktop) BrowserIcons.Desktop else BrowserIcons.Phone,
                    trailing = {
                        ToolbarButton(BrowserIcons.Delete, "Remove rule for $site", { container.desktopMode.removeSiteRule(site) })
                    },
                )
            }
            Hairline()

            SectionHeader("Appearance")
            ThemeMode.entries.forEach { mode ->
                SettingRow(
                    title = when (mode) {
                        ThemeMode.SYSTEM -> "Follow system"
                        ThemeMode.LIGHT -> "Light"
                        ThemeMode.DARK -> "Dark"
                    },
                    onClick = { container.settings.update { it.copy(theme = mode) } },
                    trailing = {
                        RadioButton(selected = settings.theme == mode, onClick = { container.settings.update { it.copy(theme = mode) } })
                    },
                )
            }
            SettingRow(
                title = "Pure black dark theme",
                subtitle = "True #000000 backgrounds, which save battery on OLED screens",
                onClick = { container.settings.update { it.copy(pureBlackDarkTheme = !it.pureBlackDarkTheme) } },
                trailing = {
                    Switch(
                        checked = settings.pureBlackDarkTheme,
                        onCheckedChange = { value -> container.settings.update { it.copy(pureBlackDarkTheme = value) } },
                    )
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingRow(
                    title = "Accent colour from wallpaper",
                    subtitle = "Material You accent; backgrounds stay neutral",
                    onClick = { container.settings.update { it.copy(dynamicColor = !it.dynamicColor) } },
                    trailing = {
                        Switch(
                            checked = settings.dynamicColor,
                            onCheckedChange = { value -> container.settings.update { it.copy(dynamicColor = value) } },
                        )
                    },
                )
            }
            Hairline()

            SectionHeader("Passwords")
            val savedCount = container.logins.vault.collectAsStateWithLifecycle().value?.logins?.size
            SettingRow(
                title = "Saved passwords",
                subtitle = when (savedCount) {
                    null -> "Encrypted on this device"
                    1 -> "1 password, encrypted on this device"
                    else -> "$savedCount passwords, encrypted on this device"
                },
                icon = BrowserIcons.Key,
                onClick = { ui.openScreen(Screen.PASSWORDS) },
            )
            SettingRow(
                title = "Offer to save passwords",
                subtitle = "Ask after you sign in to a site",
                onClick = { container.settings.update { it.copy(offerToSavePasswords = !it.offerToSavePasswords) } },
                trailing = {
                    Switch(
                        checked = settings.offerToSavePasswords,
                        onCheckedChange = { value -> container.settings.update { it.copy(offerToSavePasswords = value) } },
                    )
                },
            )
            SettingRow(
                title = "Fill in saved passwords",
                subtitle = "On sign-in forms of the site each password belongs to",
                onClick = { container.settings.update { it.copy(autofillPasswords = !it.autofillPasswords) } },
                trailing = {
                    Switch(
                        checked = settings.autofillPasswords,
                        onCheckedChange = { value -> container.settings.update { it.copy(autofillPasswords = value) } },
                    )
                },
            )
            Hairline()

            SectionHeader("Privacy and security")
            SettingRow(
                title = "HTTPS-only mode",
                subtitle = "Only connect to sites over a secure connection",
                icon = BrowserIcons.Lock,
                onClick = { container.settings.update { it.copy(httpsOnly = !it.httpsOnly) } },
                trailing = {
                    Switch(
                        checked = settings.httpsOnly,
                        onCheckedChange = { value -> container.settings.update { it.copy(httpsOnly = value) } },
                    )
                },
            )
            SettingRow(
                title = "History",
                subtitle = "Pages you visited in normal tabs",
                icon = BrowserIcons.History,
                onClick = { ui.openScreen(Screen.HISTORY) },
            )
            SettingRow(
                title = "Site permissions",
                subtitle = "Location, notifications and other access you allowed or blocked",
                icon = BrowserIcons.Permissions,
                onClick = { ui.openScreen(Screen.SITE_PERMISSIONS) },
            )
            SettingRow(
                title = "Clear browsing data",
                subtitle = "History, cookies, site storage, cache and site permissions",
                icon = BrowserIcons.Delete,
                onClick = {
                    container.prompts.confirm(
                        title = "Clear browsing data?",
                        message = "You'll be signed out of websites. Bookmarks, saved passwords, tabs and settings are kept.",
                        confirmLabel = "Clear",
                        destructive = true,
                    ) { confirmed ->
                        if (!confirmed) return@confirm
                        container.history.deleteSince(0L)
                        container.runtime.storageController.clearData(StorageController.ClearFlags.ALL).accept(
                            { report("Browsing data cleared") },
                            { error -> report("Couldn't clear data: ${error?.message}") },
                        )
                    }
                },
            )
            Hairline()

            SectionHeader("Your data")
            Text(
                "Everything stays on this device. Export to a file you choose; there are no accounts or servers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            SettingRow(
                title = "Export settings and bookmarks",
                subtitle = "JSON backup",
                icon = BrowserIcons.Upload,
                onClick = { exportBackup.launch("kestrel-backup-${LocalDate.now()}.json") },
            )
            SettingRow(
                title = "Import settings and bookmarks",
                subtitle = "From a Kestrel JSON backup",
                icon = BrowserIcons.Download,
                onClick = { importBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            )
            SettingRow(
                title = "Export bookmarks as HTML",
                subtitle = "bookmarks.html for Firefox, Chrome and other browsers",
                icon = BrowserIcons.Upload,
                onClick = { exportHtml.launch("bookmarks.html") },
            )
            SettingRow(
                title = "Import bookmarks from HTML",
                subtitle = "A bookmarks.html exported by another browser",
                icon = BrowserIcons.Download,
                onClick = { importHtml.launch(arrayOf("text/html", "application/octet-stream")) },
            )
            Hairline()

            SectionHeader("Advanced")
            SettingRow(
                title = "Add-ons",
                subtitle = "uBlock Origin and other Firefox add-ons",
                icon = BrowserIcons.Extensions,
                onClick = { ui.openScreen(Screen.ADDONS) },
            )
            SettingRow(
                title = "about:config",
                subtitle = "Gecko's internal preferences, for experts",
                icon = BrowserIcons.Code,
                onClick = ui::openAboutConfig,
            )
            Hairline()

            SectionHeader("About")
            val ublock = extensions.firstOrNull { it.id == ExtensionManager.UBLOCK_ORIGIN_ID }
            SettingRow(title = "Kestrel ${BuildConfig.VERSION_NAME}", subtitle = "Build ${BuildConfig.VERSION_CODE}", icon = BrowserIcons.Info)
            SettingRow(title = "Engine", subtitle = "GeckoView ${BuildConfig.GECKOVIEW_VERSION}", icon = BrowserIcons.Globe)
            SettingRow(
                title = "uBlock Origin",
                subtitle = ublock?.let { "Version ${it.version}${if (it.enabled) "" else " (turned off)"}" } ?: "Not installed",
                icon = BrowserIcons.Extensions,
            )
            SettingRow(
                title = "Source code and licence",
                subtitle = "GNU GPL v3 or later · github.com/cng605568-art/android-browser",
                icon = BrowserIcons.Code,
                onClick = { ui.newTab(SOURCE_URL) },
            )
        }
    }

    if (addingEngine) {
        AddSearchEngineDialog(
            onDismiss = { addingEngine = false },
            onAddTemplate = { name, template ->
                try {
                    container.searchEngines.addCustom(name, template)
                    addingEngine = false
                    null
                } catch (e: SearchEngineException) {
                    e.message
                }
            },
            onAddOpenSearch = { url -> container.searchEngines.addFromOpenSearch(url) },
        )
    }
}

/** Two ways to add an engine: a URL template with %s, or an OpenSearch description file. */
@Composable
private fun AddSearchEngineDialog(
    onDismiss: () -> Unit,
    onAddTemplate: (name: String, template: String) -> String?,
    onAddOpenSearch: suspend (url: String) -> Unit,
) {
    var openSearch by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add search engine") },
        confirmButton = {
            TextButton(
                enabled = !working && address.isNotBlank(),
                onClick = {
                    error = null
                    if (!openSearch) {
                        error = onAddTemplate(name, address)
                        return@TextButton
                    }
                    working = true
                    scope.launch {
                        try {
                            onAddOpenSearch(address)
                            onDismiss()
                        } catch (e: SearchEngineException) {
                            error = e.message
                        } finally {
                            working = false
                        }
                    }
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !openSearch, onClick = { openSearch = false })
                    Text("Search URL", modifier = Modifier.padding(end = 12.dp))
                    RadioButton(selected = openSearch, onClick = { openSearch = true })
                    Text("OpenSearch file")
                }
                Spacer(Modifier.height(8.dp))
                if (!openSearch) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(if (openSearch) "Description address (…/opensearch.xml)" else "https://searx.example/search?q=%s") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (working) {
                    Spacer(Modifier.height(12.dp))
                    CircularProgressIndicator(Modifier.padding(start = 4.dp), strokeWidth = 2.dp)
                }
                val message = error
                if (message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
    )
}

private const val SOURCE_URL = "https://github.com/cng605568-art/android-browser"
