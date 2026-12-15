// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons

/** Shown instead of the browser when it failed to start, so the error can be reported. */
@Composable
fun StartupFailureScreen(report: String, onClose: () -> Unit) {
    val context = LocalContext.current
    ScreenScaffold(
        title = "Kestrel couldn't start",
        onBack = onClose,
        actions = {
            ToolbarButton(BrowserIcons.Copy, "Copy error details", onClick = { copyReport(context, report) })
            ToolbarButton(BrowserIcons.Share, "Share error details", onClick = { shareReport(context, report) })
        },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                "Something went wrong while starting the browser. Copy or share the details below " +
                    "to report the problem. They stay on this device unless you send them.",
                style = MaterialTheme.typography.bodyMedium,
            )
            ReportText(report, Modifier.padding(top = 16.dp))
        }
    }
}

/** Offered once on the launch after a crash; closing it deletes the saved report. */
@Composable
fun PreviousCrashDialog(report: String, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Kestrel closed unexpectedly") },
        text = {
            Column {
                Text(
                    "Copy or share the error details to report the problem. They stay on this " +
                        "device unless you send them.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ReportText(
                    report,
                    Modifier
                        .padding(top = 12.dp)
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { shareReport(context, report) }) { Text("Share") }
                TextButton(onClick = { copyReport(context, report) }) { Text("Copy") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
private fun ReportText(report: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        SelectionContainer {
            Text(report, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}

private fun copyReport(context: Context, report: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("Kestrel error details", report))
    // Android 13+ shows its own confirmation when something is copied.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }
}

private fun shareReport(context: Context, report: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Kestrel error details")
        .putExtra(Intent.EXTRA_TEXT, report)
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app is available to share with.", Toast.LENGTH_SHORT).show()
    }
}
