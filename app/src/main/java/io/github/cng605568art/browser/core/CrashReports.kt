// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.core

import android.content.Context
import android.os.Build
import android.util.Log
import io.github.cng605568art.browser.BuildConfig
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * Local crash reports. The stack trace of a crash is written to the app's private storage and
 * shown on the next launch, where the user can copy or share it. Nothing is ever sent anywhere
 * by the app itself.
 */
object CrashReports {

    private const val TAG = "CrashReports"
    private const val FILE_NAME = "last-crash.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            save(appContext, format(throwable, "Crash on thread \"${thread.name}\""))
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    fun format(throwable: Throwable, headline: String): String {
        val trace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }
        return buildString {
            appendLine("Kestrel ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
            appendLine("GeckoView ${BuildConfig.GECKOVIEW_VERSION}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine(OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            appendLine(headline)
            appendLine()
            append(trace.toString().trimEnd())
        }
    }

    fun save(context: Context, report: String) {
        try {
            File(context.filesDir, FILE_NAME).writeText(report)
        } catch (e: IOException) {
            Log.e(TAG, "Could not save the crash report:\n$report", e)
        }
    }

    fun read(context: Context): String? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return try {
            file.readText().takeIf { it.isNotBlank() }
        } catch (e: IOException) {
            Log.e(TAG, "Could not read the saved crash report", e)
            null
        }
    }

    fun clear(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists() && !file.delete()) Log.w(TAG, "Could not delete ${file.path}")
    }
}
