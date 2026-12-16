// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.extensions

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.await
import io.github.cng605568art.browser.prompts.PromptController
import io.github.cng605568art.browser.prompts.UiPrompt
import io.github.cng605568art.browser.reader.ReaderMode
import io.github.cng605568art.browser.settings.SettingsRepository
import io.github.cng605568art.browser.tabs.TabRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.Image
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

/** An installed add-on as shown in the Add-ons manager. */
data class ExtensionInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String?,
    val enabled: Boolean,
    val builtIn: Boolean,
    /** Allowed to run in private tabs. */
    val allowedInPrivate: Boolean,
    val hasOptions: Boolean,
    val icon: Bitmap?,
    val extension: WebExtension,
)

/** An add-on's toolbar button (browser or page action) for the selected tab. */
data class ExtensionAction(
    val extensionId: String,
    val title: String,
    val icon: Bitmap?,
    val badgeText: String?,
    val badgeColor: Int?,
    val badgeTextColor: Int?,
    val action: WebExtension.Action,
)

/** An add-on popup (uBlock Origin's panel, Bitwarden's vault…) waiting to be shown by [ExtensionPopupHost]. */
data class ExtensionPopup(
    val extensionId: String,
    val title: String,
    val session: GeckoSession,
)

class ExtensionManager(
    private val context: Context,
    private val runtime: GeckoRuntime,
    private val scope: CoroutineScope,
    private val tabs: TabRepository,
    private val prompts: PromptController,
    private val settings: SettingsRepository,
    private val messages: UserMessages,
) {
    private val controller: WebExtensionController = runtime.webExtensionController
    private var installed: List<WebExtension> = emptyList()

    private val mutableExtensions = MutableStateFlow<List<ExtensionInfo>>(emptyList())
    val extensions: StateFlow<List<ExtensionInfo>> = mutableExtensions.asStateFlow()

    /** Actions declared for all tabs, by add-on id. */
    private val defaultActions = MutableStateFlow<Map<String, WebExtension.Action>>(emptyMap())

    /** Per-tab overrides (badge counts, icons), keyed by tab id and add-on id. */
    private val tabActions = MutableStateFlow<Map<Pair<Long, String>, WebExtension.Action>>(emptyMap())

    private val icons = MutableStateFlow<Map<Image, Bitmap>>(emptyMap())

    val actions: StateFlow<List<ExtensionAction>> = combine(
        defaultActions,
        tabActions,
        tabs.selectedId,
        icons,
        mutableExtensions,
    ) { defaults, perTab, selectedId, iconBitmaps, extensionList ->
        extensionList.filter { it.enabled }.mapNotNull { info ->
            val override = selectedId?.let { perTab[it to info.id] }
            val base = defaults[info.id]
            val action = when {
                override != null && base != null -> override.withDefault(base)
                else -> override ?: base
            } ?: return@mapNotNull null
            if (action.enabled == false) return@mapNotNull null
            ExtensionAction(
                extensionId = info.id,
                title = action.title ?: info.name,
                icon = action.icon?.let { iconBitmaps[it] } ?: info.icon,
                badgeText = action.badgeText?.takeIf { it.isNotEmpty() },
                badgeColor = action.badgeBackgroundColor,
                badgeTextColor = action.badgeTextColor,
                action = action,
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val mutablePopup = MutableStateFlow<ExtensionPopup?>(null)
    val popup: StateFlow<ExtensionPopup?> = mutablePopup.asStateFlow()

    private val actionDelegate = object : WebExtension.ActionDelegate {
        override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
            storeAction(extension, session, action)
        }

        override fun onPageAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
            storeAction(extension, session, action)
        }

        override fun onOpenPopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? =
            GeckoResult.fromValue(openPopup(extension, action))

        override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? {
            if (mutablePopup.value?.extensionId == extension.id) {
                closePopup()
                return null
            }
            return GeckoResult.fromValue(openPopup(extension, action))
        }
    }

    private val tabDelegate = object : WebExtension.TabDelegate {
        override fun onNewTab(source: WebExtension, createDetails: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? {
            closePopup()
            return GeckoResult.fromValue(
                tabs.adoptExtensionTab(active = createDetails.active != false, pinned = createDetails.pinned == true),
            )
        }

        override fun onOpenOptionsPage(source: WebExtension) {
            openOptions(source)
        }
    }

    private val sessionTabDelegate = object : WebExtension.SessionTabDelegate {
        override fun onCloseTab(source: WebExtension?, session: GeckoSession): GeckoResult<AllowOrDeny> {
            val tab = tabs.tabFor(session) ?: return GeckoResult.deny()
            tabs.close(tab)
            return GeckoResult.allow()
        }

        override fun onUpdateTab(
            extension: WebExtension,
            session: GeckoSession,
            updateDetails: WebExtension.UpdateTabDetails,
        ): GeckoResult<AllowOrDeny> {
            val tab = tabs.tabFor(session) ?: return GeckoResult.deny()
            if (updateDetails.active == true) tabs.select(tab)
            updateDetails.pinned?.let { tabs.setPinned(tab, it) }
            return GeckoResult.allow()
        }
    }

    private val installPrompts = object : WebExtensionController.PromptDelegate {
        override fun onInstallPromptRequest(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<WebExtension.PermissionPromptResponse>? {
            val result = GeckoResult<WebExtension.PermissionPromptResponse>()
            askPermissions(
                title = "Add ${displayName(extension)}?",
                extension = extension,
                permissions = permissions,
                origins = origins,
                dataCollection = dataCollectionPermissions,
                confirmLabel = "Add",
            ) { allowed ->
                result.complete(WebExtension.PermissionPromptResponse(allowed, false, false))
            }
            return result
        }

        override fun onUpdatePrompt(
            extension: WebExtension,
            newPermissions: Array<String>,
            newOrigins: Array<String>,
            newDataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny>? = askAllowOrDeny(
            "${displayName(extension)} wants new permissions",
            extension, newPermissions, newOrigins, newDataCollectionPermissions, "Update",
        )

        override fun onOptionalPrompt(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny>? = askAllowOrDeny(
            "${displayName(extension)} requests more access",
            extension, permissions, origins, dataCollectionPermissions, "Allow",
        )
    }

    private val addonEvents = object : WebExtensionController.AddonManagerDelegate {
        override fun onInstalled(extension: WebExtension) {
            refresh()
            if (extension.id !in INTERNAL_IDS) messages.show("${displayName(extension)} was added")
        }

        override fun onUninstalled(extension: WebExtension) {
            forgetActions(extension.id)
            refresh()
        }

        override fun onEnabled(extension: WebExtension) = refresh()

        override fun onDisabled(extension: WebExtension) {
            forgetActions(extension.id)
            refresh()
        }

        override fun onInstallationFailed(extension: WebExtension?, installException: WebExtension.InstallException) {
            installErrorMessage(installException)?.let { messages.show(it) }
        }
    }

    /** Hooks into GeckoView and installs or updates the bundled uBlock Origin. Call once at startup. */
    fun start() {
        controller.setPromptDelegate(installPrompts)
        controller.setAddonManagerDelegate(addonEvents)
        tabs.addSessionListener(::attachToSession)
        controller.ensureBuiltIn(UBLOCK_ORIGIN_URI, UBLOCK_ORIGIN_ID).accept(
            { extension ->
                if (extension != null) allowUblockInPrivateOnce(extension)
                refresh()
            },
            { error ->
                messages.show("uBlock Origin couldn't be loaded: ${error?.message ?: "unknown error"}")
                refresh()
            },
        )
    }

    fun refresh() {
        scope.launch {
            val list = try {
                controller.list().await().orEmpty()
            } catch (e: Exception) {
                messages.show("Couldn't read installed add-ons: ${e.message ?: e.javaClass.simpleName}")
                return@launch
            }
            // Kestrel's own reader extension is part of the browser, not an add-on to manage.
            val visible = list.filterNot { it.id in INTERNAL_IDS }
            installed = visible
            visible.forEach(::register)
            mutableExtensions.value = visible.map { it.toInfo(null) }.sortedWith(compareBy({ !it.builtIn }, { it.name.lowercase() }))
            visible.forEach { extension ->
                val icon = extension.metaData.icon
                val bitmap = loadIcon(icon) ?: return@forEach
                mutableExtensions.update { current ->
                    current.map { if (it.id == extension.id) it.copy(icon = bitmap) else it }
                }
            }
        }
    }

    fun setEnabled(info: ExtensionInfo, enabled: Boolean) {
        val request = if (enabled) {
            controller.enable(info.extension, WebExtensionController.EnableSource.USER)
        } else {
            controller.disable(info.extension, WebExtensionController.EnableSource.USER)
        }
        request.accept(
            { refresh() },
            { error -> messages.show("Couldn't ${if (enabled) "enable" else "disable"} ${info.name}: ${error?.message}") },
        )
    }

    fun setAllowedInPrivate(info: ExtensionInfo, allowed: Boolean) {
        controller.setAllowedInPrivateBrowsing(info.extension, allowed).accept(
            { refresh() },
            { error -> messages.show("Couldn't change ${info.name} for private tabs: ${error?.message}") },
        )
    }

    /** Ad blocking matters in private tabs too, so uBlock Origin starts allowed there; the user can turn that off. */
    private fun allowUblockInPrivateOnce(extension: WebExtension) {
        if (settings.current.ublockPrivateDefaultApplied) return
        settings.update { it.copy(ublockPrivateDefaultApplied = true) }
        if (extension.metaData.allowedInPrivateBrowsing) return
        controller.setAllowedInPrivateBrowsing(extension, true).accept(
            { refresh() },
            { error -> messages.show("Couldn't turn on uBlock Origin for private tabs: ${error?.message}") },
        )
    }

    fun uninstall(info: ExtensionInfo) {
        if (info.builtIn) {
            messages.show("${info.name} is built in. Turn it off instead.")
            return
        }
        prompts.confirm(
            title = "Remove ${info.name}?",
            message = "Its settings and data will be deleted.",
            confirmLabel = "Remove",
            destructive = true,
        ) { confirmed ->
            if (!confirmed) return@confirm
            controller.uninstall(info.extension).accept(
                { messages.show("${info.name} was removed") },
                { error -> messages.show("Couldn't remove ${info.name}: ${error?.message}") },
            )
        }
    }

    fun openOptions(extension: WebExtension) {
        val url = extension.metaData.optionsPageUrl
        if (url.isNullOrEmpty()) {
            messages.show("${displayName(extension)} has no settings page.")
            return
        }
        closePopup()
        tabs.newTab(url)
    }

    /** Installs a local .xpi chosen with the system file picker or opened from a file manager. */
    fun installFromFile(uri: Uri) {
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) { copyToCache(uri) }
            } catch (e: IOException) {
                messages.show("Couldn't read the add-on file: ${e.message}")
                return@launch
            } catch (e: SecurityException) {
                messages.show("The browser wasn't allowed to read that file.")
                return@launch
            }
            try {
                controller.install(Uri.fromFile(file).toString(), WebExtensionController.INSTALLATION_METHOD_FROM_FILE).await()
            } catch (e: WebExtension.InstallException) {
                installErrorMessage(e)?.let { messages.show(it) }
            } finally {
                withContext(Dispatchers.IO) { file.delete() }
            }
        }
    }

    fun clickAction(action: ExtensionAction) {
        action.action.click()
    }

    fun closePopup() {
        val current = mutablePopup.value ?: return
        mutablePopup.value = null
        if (current.session.isOpen) current.session.close()
    }

    private fun openPopup(extension: WebExtension, action: WebExtension.Action): GeckoSession {
        closePopup()
        val session = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(false).build())
        session.setContentDelegate(
            object : GeckoSession.ContentDelegate {
                override fun onCloseRequest(session: GeckoSession) = closePopup()
            },
        )
        session.setNavigationDelegate(
            object : GeckoSession.NavigationDelegate {
                // Links in a popup (uBlock Origin's logger, "Open dashboard") open as normal tabs.
                override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                    closePopup()
                    return GeckoResult.fromValue(tabs.adoptExtensionTab(active = true, pinned = false))
                }
            },
        )
        session.open(runtime)
        mutablePopup.value = ExtensionPopup(extension.id, action.title ?: displayName(extension), session)
        return session
    }

    private fun attachToSession(session: GeckoSession) {
        installed.forEach { attach(session, it) }
    }

    private fun attach(session: GeckoSession, extension: WebExtension) {
        session.webExtensionController.setActionDelegate(extension, actionDelegate)
        session.webExtensionController.setTabDelegate(extension, sessionTabDelegate)
    }

    private fun register(extension: WebExtension) {
        extension.setActionDelegate(actionDelegate)
        extension.setTabDelegate(tabDelegate)
        tabs.tabs.value.forEach { attach(it.session, extension) }
    }

    private fun storeAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
        if (session == null) {
            defaultActions.update { it + (extension.id to action) }
        } else {
            val tab = tabs.tabFor(session) ?: return
            tabActions.update { it + ((tab.id to extension.id) to action) }
        }
        action.icon?.let { image ->
            if (image !in icons.value) {
                scope.launch { loadIcon(image)?.let { bitmap -> icons.update { it + (image to bitmap) } } }
            }
        }
    }

    private fun forgetActions(extensionId: String) {
        defaultActions.update { it - extensionId }
        tabActions.update { map -> map.filterKeys { it.second != extensionId } }
        if (mutablePopup.value?.extensionId == extensionId) closePopup()
    }

    private suspend fun loadIcon(image: Image): Bitmap? =
        try {
            image.getBitmap(ICON_SIZE_PX).await()
        } catch (e: Image.ImageProcessingException) {
            null
        }

    private fun askPermissions(
        title: String,
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollection: Array<String>,
        confirmLabel: String,
        onResult: (Boolean) -> Unit,
    ) {
        lateinit var prompt: UiPrompt.ExtensionPermissions
        prompt = UiPrompt.ExtensionPermissions(
            title = title,
            extensionName = displayName(extension),
            permissions = PermissionDescriptions.describe(permissions, origins, dataCollection),
            confirmLabel = confirmLabel,
        ) { allowed ->
            prompts.remove(prompt)
            onResult(allowed)
        }
        prompts.show(prompt)
    }

    private fun askAllowOrDeny(
        title: String,
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollection: Array<String>,
        confirmLabel: String,
    ): GeckoResult<AllowOrDeny> {
        val result = GeckoResult<AllowOrDeny>()
        askPermissions(title, extension, permissions, origins, dataCollection, confirmLabel) { allowed ->
            result.complete(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        }
        return result
    }

    private fun copyToCache(uri: Uri): File {
        val directory = File(context.cacheDir, "addon-install").apply { mkdirs() }
        val file = File(directory, "install-${System.currentTimeMillis()}.xpi")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("the file could not be opened")
        input.use { source -> file.outputStream().use { source.copyTo(it) } }
        return file
    }

    private fun WebExtension.toInfo(icon: Bitmap?) = ExtensionInfo(
        id = id,
        name = displayName(this),
        version = metaData.version,
        description = metaData.description,
        enabled = metaData.enabled,
        builtIn = isBuiltIn,
        allowedInPrivate = metaData.allowedInPrivateBrowsing,
        hasOptions = !metaData.optionsPageUrl.isNullOrEmpty(),
        icon = icon,
        extension = this,
    )

    private fun displayName(extension: WebExtension): String = extension.metaData.name ?: extension.id

    private fun installErrorMessage(error: WebExtension.InstallException): String? {
        val name = error.extensionName ?: "The add-on"
        return when (error.code) {
            WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED -> null
            WebExtension.InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED ->
                "$name isn't signed by Mozilla. Only signed add-ons can be installed."
            WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE ->
                "$name doesn't support this version of Firefox's engine."
            WebExtension.InstallException.ErrorCodes.ERROR_CORRUPT_FILE ->
                "The add-on file is damaged or isn't a Firefox add-on."
            WebExtension.InstallException.ErrorCodes.ERROR_NETWORK_FAILURE ->
                "$name couldn't be downloaded. Check your connection."
            WebExtension.InstallException.ErrorCodes.ERROR_BLOCKLISTED,
            WebExtension.InstallException.ErrorCodes.ERROR_SOFT_BLOCKED ->
                "$name is blocked by Mozilla for security or stability reasons."
            WebExtension.InstallException.ErrorCodes.ERROR_UNSUPPORTED_ADDON_TYPE ->
                "This type of add-on (theme, language pack) isn't supported."
            else -> "$name couldn't be installed (error ${error.code})."
        }
    }

    companion object {
        const val UBLOCK_ORIGIN_ID = "uBlock0@raymondhill.net"
        const val UBLOCK_ORIGIN_URI = "resource://android/assets/extensions/ublock_origin/"
        private const val ICON_SIZE_PX = 96
        private val INTERNAL_IDS = setOf(ReaderMode.EXTENSION_ID)
    }
}
