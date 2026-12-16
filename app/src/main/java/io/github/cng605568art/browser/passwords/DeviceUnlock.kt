// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.passwords

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

sealed interface UnlockResult {
    data object Unlocked : UnlockResult
    data object Cancelled : UnlockResult

    /** The phone has no PIN, pattern, password or biometric, so there's nothing to check. */
    data object NoScreenLock : UnlockResult
    data class Failed(val message: String) : UnlockResult
}

/**
 * Returns a function that asks for the fingerprint, face or screen lock (PIN, pattern or
 * password) before saved passwords are shown, using only Android's own APIs.
 */
@Composable
fun rememberDeviceUnlock(title: String, onResult: (UnlockResult) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentResult by rememberUpdatedState(onResult)
    val confirmCredential = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        currentResult(if (result.resultCode == Activity.RESULT_OK) UnlockResult.Unlocked else UnlockResult.Cancelled)
    }
    return remember(context, title) {
        {
            val keyguard = context.getSystemService(KeyguardManager::class.java)
            when {
                !keyguard.isDeviceSecure -> currentResult(UnlockResult.NoScreenLock)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> showBiometricPrompt(context, title) { currentResult(it) }
                else -> {
                    val intent = legacyCredentialIntent(keyguard, title)
                    if (intent != null) confirmCredential.launch(intent) else currentResult(UnlockResult.NoScreenLock)
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun showBiometricPrompt(context: Context, title: String, onResult: (UnlockResult) -> Unit) {
    val builder = BiometricPrompt.Builder(context)
        .setTitle(title)
        .setDescription("Use your fingerprint, face or screen lock")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        builder.setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
    } else {
        allowDeviceCredentialAndroid10(builder)
    }
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            onResult(UnlockResult.Unlocked)
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            val cancelled = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
            onResult(if (cancelled) UnlockResult.Cancelled else UnlockResult.Failed(errString.toString()))
        }
    }
    builder.build().authenticate(CancellationSignal(), context.mainExecutor, callback)
}

/** Android 10 only: the replacement, setAllowedAuthenticators, arrived in Android 11. */
@RequiresApi(Build.VERSION_CODES.Q)
@Suppress("DEPRECATION")
private fun allowDeviceCredentialAndroid10(builder: BiometricPrompt.Builder) {
    builder.setDeviceCredentialAllowed(true)
}

/** Android 8 and 9: the system's own "confirm your screen lock" screen. */
@Suppress("DEPRECATION")
private fun legacyCredentialIntent(keyguard: KeyguardManager, title: String): Intent? =
    keyguard.createConfirmDeviceCredentialIntent(title, "Confirm your screen lock to see saved passwords")
