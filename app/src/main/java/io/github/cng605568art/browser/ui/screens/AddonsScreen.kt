// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.extensions.ExtensionInfo
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.SectionHeader
import io.github.cng605568art.browser.ui.components.SettingRow
import io.github.cng605568art.browser.ui.theme.BrowserIcons

@Composable
fun AddonsScreen(container: AppContainer, ui: BrowserUiController) {
    val extensions by container.extensions.extensions.collectAsStateWithLifecycle()
    val pickXpi = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) container.extensions.installFromFile(uri)
    }

    ScreenScaffold(title = "Add-ons", onBack = ui::closeScreen) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                AboutConfigBanner(onOpen = ui::openAboutConfig)
                SettingRow(
                    title = "Find add-ons",
                    subtitle = "Browse addons.mozilla.org and tap \"Add to Firefox\"",
                    icon = BrowserIcons.Search,
                    onClick = { ui.newTab(AMO_URL) },
                )
                SettingRow(
                    title = "Install add-on from file",
                    subtitle = "A Mozilla-signed .xpi file on this device",
                    icon = BrowserIcons.Folder,
                    // .xpi files are reported under different types by different file managers.
                    onClick = { pickXpi.launch(arrayOf("application/x-xpinstall", "application/zip", "application/octet-stream")) },
                )
                Hairline()
                SectionHeader("Installed")
            }
            if (extensions.isEmpty()) {
                item {
                    Text(
                        "No add-ons yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(extensions, key = { it.id }) { info ->
                ExtensionRow(
                    info = info,
                    onToggle = { enabled -> container.extensions.setEnabled(info, enabled) },
                    onTogglePrivate = { allowed -> container.extensions.setAllowedInPrivate(info, allowed) },
                    onOptions = {
                        ui.showBrowser()
                        container.extensions.openOptions(info.extension)
                    },
                    onRemove = { container.extensions.uninstall(info) },
                )
                Hairline(Modifier.padding(start = 72.dp))
            }
        }
    }
}

/** The power-user warning shown wherever about:config can be opened. */
@Composable
private fun AboutConfigBanner(onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.errorContainer)
            .clickable(onClick = onOpen)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BrowserIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("about:config", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                "Power-user settings for the Gecko engine. Wrong values can break websites or weaken security.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun ExtensionRow(
    info: ExtensionInfo,
    onToggle: (Boolean) -> Unit,
    onTogglePrivate: (Boolean) -> Unit,
    onOptions: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = info.icon
            if (icon != null) {
                Image(icon.asImageBitmap(), contentDescription = null, modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small))
            } else {
                Icon(BrowserIcons.Extensions, contentDescription = null, modifier = Modifier.size(40.dp).padding(8.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(info.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val detail = buildString {
                    append(info.version)
                    if (info.builtIn) append(" · built in")
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = info.enabled, onCheckedChange = onToggle)
        }
        val description = info.description
        if (!description.isNullOrBlank()) {
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 56.dp, top = 4.dp, end = 8.dp),
            )
        }
        if (info.enabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 56.dp, top = 4.dp)
                    .clickable(onClickLabel = "Run in private tabs") { onTogglePrivate(!info.allowedInPrivate) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Run in private tabs", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = info.allowedInPrivate, onCheckedChange = onTogglePrivate)
            }
        }
        Row(Modifier.padding(start = 48.dp)) {
            if (info.hasOptions && info.enabled) TextButton(onClick = onOptions) { Text("Settings") }
            if (!info.builtIn) {
                TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private const val AMO_URL = "https://addons.mozilla.org/android/"
