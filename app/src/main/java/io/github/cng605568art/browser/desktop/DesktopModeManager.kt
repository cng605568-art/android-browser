// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.desktop

import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.settings.SettingsRepository
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings

/**
 * Desktop mode for all sites or per site. A desktop session sends Gecko's desktop user agent
 * and lays pages out on a desktop-width viewport (GeckoView's equivalent of WebView's
 * wide-viewport and overview mode), so web apps serve their full desktop interface.
 */
class DesktopModeManager(private val settings: SettingsRepository) {

    fun wantsDesktop(url: String?): Boolean {
        val current = settings.current
        val site = Urls.siteKey(url) ?: return current.desktopModeByDefault
        return when (site) {
            in current.desktopSites -> true
            in current.mobileSites -> false
            else -> current.desktopModeByDefault
        }
    }

    /** Remembers the choice for this page's site. Choosing the default removes the rule. */
    fun setForSite(url: String, desktop: Boolean) {
        val site = Urls.siteKey(url) ?: return
        settings.update { current ->
            val matchesDefault = desktop == current.desktopModeByDefault
            current.copy(
                desktopSites = if (desktop && !matchesDefault) current.desktopSites + site else current.desktopSites - site,
                mobileSites = if (!desktop && !matchesDefault) current.mobileSites + site else current.mobileSites - site,
            )
        }
    }

    fun setDefault(desktop: Boolean) {
        settings.update { it.copy(desktopModeByDefault = desktop) }
    }

    fun removeSiteRule(site: String) {
        settings.update { it.copy(desktopSites = it.desktopSites - site, mobileSites = it.mobileSites - site) }
    }

    companion object {
        fun isDesktop(session: GeckoSession): Boolean =
            session.settings.userAgentMode == GeckoSessionSettings.USER_AGENT_MODE_DESKTOP

        /** Returns true when the session's mode actually changed. */
        fun apply(session: GeckoSession, desktop: Boolean): Boolean {
            if (isDesktop(session) == desktop) return false
            session.settings.setUserAgentMode(
                if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE,
            )
            session.settings.setViewportMode(
                if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE,
            )
            return true
        }

        fun sessionSettings(desktop: Boolean, private: Boolean): GeckoSessionSettings =
            GeckoSessionSettings.Builder()
                .usePrivateMode(private)
                .useTrackingProtection(true)
                .userAgentMode(
                    if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE,
                )
                .viewportMode(
                    if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE,
                )
                .build()
    }
}
