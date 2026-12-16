// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.passwords

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult

/**
 * Gecko finds login forms and asks here for saved logins (to fill them in) and to store the
 * logins the user chose to save. The save question itself is asked by the prompt delegate.
 */
class LoginStorageDelegate(
    private val store: LoginStore,
    private val scope: CoroutineScope,
) : Autocomplete.StorageDelegate {

    override fun onLoginFetch(domain: String): GeckoResult<Array<Autocomplete.LoginEntry>>? {
        val result = GeckoResult<Array<Autocomplete.LoginEntry>>()
        scope.launch { result.complete(store.forDomain(domain).map(::toEntry).toTypedArray()) }
        return result
    }

    override fun onLoginFetch(): GeckoResult<Array<Autocomplete.LoginEntry>>? {
        val result = GeckoResult<Array<Autocomplete.LoginEntry>>()
        scope.launch { result.complete(store.loaded().logins.map(::toEntry).toTypedArray()) }
        return result
    }

    override fun onLoginSave(login: Autocomplete.LoginEntry) {
        store.save(
            LoginInput(
                origin = login.origin,
                username = login.username,
                password = login.password,
                formActionOrigin = login.formActionOrigin,
                httpRealm = login.httpRealm,
                guid = login.guid,
            ),
        )
    }

    override fun onLoginUsed(login: Autocomplete.LoginEntry, usedFields: Int) {
        store.markUsed(login.guid)
    }

    companion object {
        fun toEntry(login: SavedLogin): Autocomplete.LoginEntry =
            Autocomplete.LoginEntry.Builder()
                .guid(login.guid)
                .origin(login.origin)
                .formActionOrigin(login.formActionOrigin)
                .httpRealm(login.httpRealm)
                .username(login.username)
                .password(login.password)
                .build()
    }
}
