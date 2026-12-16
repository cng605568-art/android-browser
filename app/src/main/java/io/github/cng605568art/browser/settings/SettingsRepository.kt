// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.settings

import android.content.Context
import io.github.cng605568art.browser.core.JsonFileStore
import io.github.cng605568art.browser.core.PersistentValue
import io.github.cng605568art.browser.core.UserMessages
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class CustomSearchEngine(
    val id: String,
    val name: String,
    val urlTemplate: String,
)

@Serializable
data class BrowserSettings(
    val searchEngineId: String = "duckduckgo",
    val customSearchEngines: List<CustomSearchEngine> = emptyList(),
    /** Request desktop sites everywhere unless a site rule says otherwise. */
    val desktopModeByDefault: Boolean = false,
    /** Sites (host without "www.") that always get the desktop site. */
    val desktopSites: Set<String> = emptySet(),
    /** Sites that always get the mobile site, even when desktop mode is the default. */
    val mobileSites: Set<String> = emptySet(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val pureBlackDarkTheme: Boolean = true,
    /** Material You accent colour from the wallpaper (Android 12+); surfaces stay neutral. */
    val dynamicColor: Boolean = true,
    val httpsOnly: Boolean = false,
    /** Ask to save passwords after signing in. */
    val offerToSavePasswords: Boolean = true,
    /** Fill in saved passwords on sign-in forms. */
    val autofillPasswords: Boolean = true,
    /** uBlock Origin was turned on for private tabs once; after that the user's choice stands. */
    val ublockPrivateDefaultApplied: Boolean = false,
)

class SettingsRepository(context: Context, scope: CoroutineScope, messages: UserMessages) {

    private val persistent = PersistentValue(
        store = JsonFileStore(File(context.filesDir, "settings.json"), BrowserSettings.serializer()),
        scope = scope,
        messages = messages,
        label = "settings",
        default = { BrowserSettings() },
    )

    val settings: StateFlow<BrowserSettings> = persistent.value

    val current: BrowserSettings get() = settings.value

    fun update(transform: (BrowserSettings) -> BrowserSettings) = persistent.update(transform)

    fun replaceAll(settings: BrowserSettings) = persistent.replace(settings)

    suspend fun flush() = persistent.flush()
}
