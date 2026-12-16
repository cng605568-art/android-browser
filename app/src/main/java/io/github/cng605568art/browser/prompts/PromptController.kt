// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.prompts

import android.net.Uri
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Something that needs an answer from the user, rendered by the Compose prompt host. */
sealed class UiPrompt {
    val id: Long = ids.incrementAndGet()

    class Alert(val title: String?, val message: String, val onDismiss: () -> Unit) : UiPrompt()

    class Confirm(
        val title: String,
        val message: String?,
        val confirmLabel: String,
        val dismissLabel: String,
        val destructive: Boolean = false,
        val onResult: (Boolean) -> Unit,
    ) : UiPrompt()

    class TextInput(
        val title: String?,
        val message: String?,
        val initialValue: String,
        val onResult: (String?) -> Unit,
    ) : UiPrompt()

    class Credentials(
        val title: String?,
        val message: String?,
        val initialUsername: String,
        val passwordOnly: Boolean,
        val onResult: (username: String, password: String) -> Unit,
        val onCancel: () -> Unit,
    ) : UiPrompt()

    class Choice(
        val title: String?,
        val message: String?,
        val options: List<Option>,
        val multiple: Boolean,
        val onResult: (selectedIds: List<String>?) -> Unit,
    ) : UiPrompt() {
        data class Option(
            val id: String,
            val label: String,
            val selected: Boolean,
            val enabled: Boolean,
            val isGroupHeader: Boolean,
            val isSeparator: Boolean,
            val depth: Int,
        )
    }

    class ColorPick(
        val initial: String,
        val presets: List<String>,
        val onResult: (String?) -> Unit,
    ) : UiPrompt()

    class DateTime(
        val kind: Kind,
        val initial: String,
        val min: String?,
        val max: String?,
        /** null = cancelled, "" = cleared, otherwise the value in HTML input format. */
        val onResult: (String?) -> Unit,
    ) : UiPrompt() {
        enum class Kind { DATE, MONTH, WEEK, TIME, DATETIME_LOCAL }
    }

    class FilePick(
        val mimeTypes: List<String>,
        val multiple: Boolean,
        val capture: Capture,
        val onResult: (List<Uri>) -> Unit,
    ) : UiPrompt() {
        enum class Capture { NONE, PHOTO, VIDEO }
    }

    /** "Save password for example.com?" after the user signs in. */
    class LoginSave(
        val site: String,
        val initialUsername: String,
        val initialPassword: String,
        val isUpdate: Boolean,
        val onSave: (username: String, password: String) -> Unit,
        val onNever: () -> Unit,
        val onDismiss: () -> Unit,
    ) : UiPrompt()

    /** Several saved logins fit a form; the user picks one. */
    class LoginSelect(
        val site: String,
        val options: List<String>,
        val onSelect: (index: Int) -> Unit,
        val onDismiss: () -> Unit,
    ) : UiPrompt()

    class ExtensionPermissions(
        val title: String,
        val extensionName: String,
        val permissions: List<String>,
        val confirmLabel: String,
        val onResult: (Boolean) -> Unit,
    ) : UiPrompt()

    private companion object {
        val ids = AtomicLong()
    }
}

/** Queue of open prompts. The UI shows the first one; answering it reveals the next. */
class PromptController {
    private val queue = MutableStateFlow<List<UiPrompt>>(emptyList())
    val prompts: StateFlow<List<UiPrompt>> = queue.asStateFlow()

    fun show(prompt: UiPrompt) = queue.update { it + prompt }

    fun remove(prompt: UiPrompt) = queue.update { list -> list.filterNot { it.id == prompt.id } }

    fun replace(old: UiPrompt, new: UiPrompt) = queue.update { list ->
        if (list.any { it.id == old.id }) list.map { if (it.id == old.id) new else it } else list + new
    }

    fun confirm(
        title: String,
        message: String?,
        confirmLabel: String,
        dismissLabel: String = "Cancel",
        destructive: Boolean = false,
        onResult: (Boolean) -> Unit,
    ) {
        lateinit var prompt: UiPrompt.Confirm
        prompt = UiPrompt.Confirm(title, message, confirmLabel, dismissLabel, destructive) { accepted ->
            remove(prompt)
            onResult(accepted)
        }
        show(prompt)
    }
}
