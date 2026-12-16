// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.prompts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.passwords.LoginStore
import io.github.cng605568art.browser.settings.SettingsRepository
import java.util.concurrent.atomic.AtomicBoolean
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AlertPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AuthPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AutocompleteRequest
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BeforeUnloadPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ButtonPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ColorPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PopupPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptInstanceDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSession.PromptDelegate.RepostConfirmPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.SharePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.TextPrompt

/**
 * Turns Gecko's page dialogs (alert, confirm, <select>, date pickers, file inputs, saving and
 * choosing passwords…) into [UiPrompt]s.
 */
class GeckoPromptDelegate(
    private val context: Context,
    private val controller: PromptController,
    private val messages: UserMessages,
    private val logins: LoginStore,
    private val settings: SettingsRepository,
) : GeckoSession.PromptDelegate {

    override fun onAlertPrompt(session: GeckoSession, prompt: AlertPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? AlertPrompt }) { current, finish ->
            UiPrompt.Alert(current.title, current.message.orEmpty()) { finish(current.dismiss()) }
        }

    override fun onButtonPrompt(session: GeckoSession, prompt: ButtonPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? ButtonPrompt }) { current, finish ->
            UiPrompt.Confirm(
                title = current.title ?: "This page says",
                message = current.message,
                confirmLabel = "OK",
                dismissLabel = "Cancel",
            ) { accepted ->
                finish(current.confirm(if (accepted) ButtonPrompt.Type.POSITIVE else ButtonPrompt.Type.NEGATIVE))
            }
        }

    override fun onTextPrompt(session: GeckoSession, prompt: TextPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? TextPrompt }) { current, finish ->
            UiPrompt.TextInput(current.title, current.message, current.defaultValue.orEmpty()) { text ->
                finish(if (text == null) current.dismiss() else current.confirm(text))
            }
        }

    override fun onAuthPrompt(session: GeckoSession, prompt: AuthPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? AuthPrompt }) { current, finish ->
            val passwordOnly = current.authOptions.flags and AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
            UiPrompt.Credentials(
                title = current.title ?: "Sign in",
                message = current.message,
                initialUsername = current.authOptions.username.orEmpty(),
                passwordOnly = passwordOnly,
                onResult = { username, password ->
                    finish(if (passwordOnly) current.confirm(password) else current.confirm(username, password))
                },
                onCancel = { finish(current.dismiss()) },
            )
        }

    override fun onChoicePrompt(session: GeckoSession, prompt: ChoicePrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? ChoicePrompt }) { current, finish ->
            UiPrompt.Choice(
                title = current.title,
                message = current.message,
                options = flatten(current.choices, depth = 0),
                multiple = current.type == ChoicePrompt.Type.MULTIPLE,
            ) { selected ->
                finish(
                    when {
                        selected == null -> current.dismiss()
                        current.type == ChoicePrompt.Type.MULTIPLE -> current.confirm(selected.toTypedArray())
                        selected.isEmpty() -> current.dismiss()
                        else -> current.confirm(selected.first())
                    },
                )
            }
        }

    override fun onColorPrompt(session: GeckoSession, prompt: ColorPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? ColorPrompt }) { current, finish ->
            UiPrompt.ColorPick(
                initial = current.defaultValue ?: "#000000",
                presets = current.predefinedValues?.toList().orEmpty(),
            ) { color -> finish(if (color == null) current.dismiss() else current.confirm(color)) }
        }

    override fun onDateTimePrompt(session: GeckoSession, prompt: DateTimePrompt): GeckoResult<PromptResponse>? {
        val kind = when (prompt.type) {
            DateTimePrompt.Type.DATE -> UiPrompt.DateTime.Kind.DATE
            DateTimePrompt.Type.MONTH -> UiPrompt.DateTime.Kind.MONTH
            DateTimePrompt.Type.WEEK -> UiPrompt.DateTime.Kind.WEEK
            DateTimePrompt.Type.TIME -> UiPrompt.DateTime.Kind.TIME
            DateTimePrompt.Type.DATETIME_LOCAL -> UiPrompt.DateTime.Kind.DATETIME_LOCAL
            else -> return GeckoResult.fromValue(prompt.dismiss())
        }
        return present(prompt, { it as? DateTimePrompt }) { current, finish ->
            UiPrompt.DateTime(kind, current.defaultValue.orEmpty(), current.minValue, current.maxValue) { value ->
                finish(if (value == null) current.dismiss() else current.confirm(value))
            }
        }
    }

    override fun onFilePrompt(session: GeckoSession, prompt: FilePrompt): GeckoResult<PromptResponse>? {
        if (prompt.type == FilePrompt.Type.FOLDER) {
            messages.show("Uploading whole folders isn't supported. Choose individual files instead.")
            return GeckoResult.fromValue(prompt.dismiss())
        }
        val mimeTypes = prompt.mimeTypes?.filter { it.isNotBlank() }.orEmpty()
        val wantsCamera = prompt.capture != FilePrompt.Capture.NONE
        val capture = when {
            wantsCamera && mimeTypes.any { it.startsWith("video/") } && mimeTypes.none { it.startsWith("image/") } ->
                UiPrompt.FilePick.Capture.VIDEO
            wantsCamera && (mimeTypes.isEmpty() || mimeTypes.any { it.startsWith("image/") }) ->
                UiPrompt.FilePick.Capture.PHOTO
            else -> UiPrompt.FilePick.Capture.NONE
        }
        return present(prompt, { it as? FilePrompt }) { current, finish ->
            UiPrompt.FilePick(mimeTypes, current.type == FilePrompt.Type.MULTIPLE, capture) { uris ->
                finish(
                    when {
                        uris.isEmpty() -> current.dismiss()
                        current.type == FilePrompt.Type.MULTIPLE -> current.confirm(context, uris.toTypedArray())
                        else -> current.confirm(context, uris.first())
                    },
                )
            }
        }
    }

    override fun onPopupPrompt(session: GeckoSession, prompt: PopupPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? PopupPrompt }) { current, finish ->
            val target = current.targetUri?.let { Urls.display(it) }
            UiPrompt.Confirm(
                title = "Allow pop-up window?",
                message = if (target != null) "The page wants to open $target in a new tab." else "The page wants to open a new tab.",
                confirmLabel = "Allow",
                dismissLabel = "Block",
            ) { allowed -> finish(current.confirm(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)) }
        }

    override fun onRepostConfirmPrompt(session: GeckoSession, prompt: RepostConfirmPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? RepostConfirmPrompt }) { current, finish ->
            UiPrompt.Confirm(
                title = "Send the form again?",
                message = "Reloading this page repeats the last action, such as a payment or a post.",
                confirmLabel = "Resend",
                dismissLabel = "Cancel",
            ) { allowed -> finish(current.confirm(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)) }
        }

    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: BeforeUnloadPrompt): GeckoResult<PromptResponse>? =
        present(prompt, { it as? BeforeUnloadPrompt }) { current, finish ->
            UiPrompt.Confirm(
                title = "Leave this page?",
                message = "Changes you made may not be saved.",
                confirmLabel = "Leave",
                dismissLabel = "Stay",
            ) { leave -> finish(current.confirm(if (leave) AllowOrDeny.ALLOW else AllowOrDeny.DENY)) }
        }

    override fun onSharePrompt(session: GeckoSession, prompt: SharePrompt): GeckoResult<PromptResponse>? {
        val text = listOfNotNull(prompt.text, prompt.uri).filter { it.isNotBlank() }.joinToString("\n")
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_SUBJECT, prompt.title)
        val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(chooser)
            GeckoResult.fromValue(prompt.confirm(SharePrompt.Result.SUCCESS))
        } catch (e: ActivityNotFoundException) {
            messages.show("No app is available to share with.")
            GeckoResult.fromValue(prompt.confirm(SharePrompt.Result.FAILURE))
        }
    }

    override fun onLoginSave(
        session: GeckoSession,
        request: AutocompleteRequest<Autocomplete.LoginSaveOption>,
    ): GeckoResult<PromptResponse>? {
        val login = request.options.firstOrNull()?.value ?: return GeckoResult.fromValue(request.dismiss())
        if (!settings.current.offerToSavePasswords || logins.isNeverSaved(login.origin)) {
            return GeckoResult.fromValue(request.dismiss())
        }
        val existing = logins.existing(login.origin, login.username)
        // The same login, unchanged: nothing to ask.
        if (existing != null && existing.password == login.password) return GeckoResult.fromValue(request.dismiss())
        val site = Urls.siteKey(login.origin) ?: login.origin
        return present(request, { it as? AutocompleteRequest<*> }) { current, finish ->
            UiPrompt.LoginSave(
                site = site,
                initialUsername = login.username,
                initialPassword = login.password,
                isUpdate = existing != null,
                onSave = { username, password ->
                    val edited = Autocomplete.LoginEntry.Builder()
                        .guid(login.guid)
                        .origin(login.origin)
                        .formActionOrigin(login.formActionOrigin)
                        .httpRealm(login.httpRealm)
                        .username(username)
                        .password(password)
                        .build()
                    // Gecko then hands the confirmed login to LoginStorageDelegate.onLoginSave.
                    finish(current.confirm(Autocomplete.LoginSaveOption(edited)))
                },
                onNever = {
                    logins.neverSave(login.origin)
                    finish(current.dismiss())
                },
                onDismiss = { finish(current.dismiss()) },
            )
        }
    }

    override fun onLoginSelect(
        session: GeckoSession,
        request: AutocompleteRequest<Autocomplete.LoginSelectOption>,
    ): GeckoResult<PromptResponse>? {
        val options = request.options.toList()
        if (options.isEmpty()) return GeckoResult.fromValue(request.dismiss())
        val site = Urls.siteKey(options.first().value.origin) ?: options.first().value.origin
        val labels = options.map { option ->
            when {
                option.hint and Autocomplete.SelectOption.Hint.GENERATED != 0 -> "Use a new strong password"
                option.value.username.isEmpty() -> "Saved password (no username)"
                else -> option.value.username
            }
        }
        return present(request, { it as? AutocompleteRequest<*> }) { current, finish ->
            UiPrompt.LoginSelect(
                site = site,
                options = labels,
                onSelect = { index -> finish(current.confirm(options[index])) },
                onDismiss = { finish(current.dismiss()) },
            )
        }
    }

    private fun flatten(choices: Array<ChoicePrompt.Choice>?, depth: Int): List<UiPrompt.Choice.Option> =
        choices.orEmpty().flatMap { choice ->
            val children = choice.items
            val option = UiPrompt.Choice.Option(
                id = choice.id,
                label = choice.label,
                selected = choice.selected,
                enabled = !choice.disabled && children == null && !choice.separator,
                isGroupHeader = children != null,
                isSeparator = choice.separator,
                depth = depth,
            )
            listOf(option) + flatten(children, depth + 1)
        }

    /**
     * Shows a prompt and completes Gecko's result exactly once, whether the user answers or the
     * page goes away first. When Gecko updates an open prompt (a <select> whose options changed),
     * the dialog is rebuilt from the new prompt object.
     */
    private fun <P : BasePrompt> present(
        initial: P,
        cast: (BasePrompt) -> P?,
        build: (prompt: P, finish: (PromptResponse) -> Unit) -> UiPrompt,
    ): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val finished = AtomicBoolean(false)
        var shown: UiPrompt? = null

        fun finish(response: PromptResponse) {
            if (finished.compareAndSet(false, true)) {
                shown?.let(controller::remove)
                result.complete(response)
            }
        }

        fun show(prompt: P) {
            val ui = build(prompt, ::finish)
            val previous = shown
            shown = ui
            if (previous == null) controller.show(ui) else controller.replace(previous, ui)
        }

        initial.setDelegate(
            object : PromptInstanceDelegate {
                override fun onPromptDismiss(prompt: BasePrompt) {
                    if (finished.compareAndSet(false, true)) {
                        shown?.let(controller::remove)
                    }
                }

                override fun onPromptUpdate(prompt: BasePrompt) {
                    if (!finished.get()) cast(prompt)?.let(::show)
                }
            },
        )
        show(initial)
        return result
    }
}
