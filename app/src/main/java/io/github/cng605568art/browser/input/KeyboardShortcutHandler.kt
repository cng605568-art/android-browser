// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.input

import android.view.KeyEvent

enum class ShortcutAction {
    NEW_TAB,
    CLOSE_TAB,
    REOPEN_CLOSED_TAB,
    NEXT_TAB,
    PREVIOUS_TAB,
    FOCUS_ADDRESS_BAR,
    RELOAD,
    HARD_RELOAD,
    BACK,
    FORWARD,
    NEW_PRIVATE_TAB,
    FIND_IN_PAGE,
    FIND_NEXT,
    FIND_PREVIOUS,
    HISTORY,
    READER_VIEW,
}

/**
 * Desktop browser shortcuts for hardware keyboards (DeX, tablets with keyboard covers).
 * Handled in the Activity before the page sees the key, so they work while a page has focus.
 */
object KeyboardShortcutHandler {

    fun resolve(event: KeyEvent): ShortcutAction? {
        if (event.action != KeyEvent.ACTION_DOWN) return null
        val ctrl = event.isCtrlPressed
        val shift = event.isShiftPressed
        val alt = event.isAltPressed
        val repeated = event.repeatCount > 0

        val action = when (event.keyCode) {
            KeyEvent.KEYCODE_T -> when {
                ctrl && shift && !alt -> ShortcutAction.REOPEN_CLOSED_TAB
                ctrl && !alt -> ShortcutAction.NEW_TAB
                else -> null
            }
            KeyEvent.KEYCODE_P -> if (ctrl && shift && !alt) ShortcutAction.NEW_PRIVATE_TAB else null
            KeyEvent.KEYCODE_F -> if (ctrl && !shift && !alt) ShortcutAction.FIND_IN_PAGE else null
            KeyEvent.KEYCODE_G -> when {
                ctrl && !alt && shift -> ShortcutAction.FIND_PREVIOUS
                ctrl && !alt -> ShortcutAction.FIND_NEXT
                else -> null
            }
            KeyEvent.KEYCODE_F3 -> when {
                ctrl || alt -> null
                shift -> ShortcutAction.FIND_PREVIOUS
                else -> ShortcutAction.FIND_NEXT
            }
            KeyEvent.KEYCODE_H -> if (ctrl && !shift && !alt) ShortcutAction.HISTORY else null
            KeyEvent.KEYCODE_W -> if (ctrl && !shift && !alt) ShortcutAction.CLOSE_TAB else null
            KeyEvent.KEYCODE_TAB -> when {
                ctrl && !alt && shift -> ShortcutAction.PREVIOUS_TAB
                ctrl && !alt -> ShortcutAction.NEXT_TAB
                else -> null
            }
            KeyEvent.KEYCODE_PAGE_DOWN -> if (ctrl && !shift && !alt) ShortcutAction.NEXT_TAB else null
            KeyEvent.KEYCODE_PAGE_UP -> if (ctrl && !shift && !alt) ShortcutAction.PREVIOUS_TAB else null
            KeyEvent.KEYCODE_L -> if (ctrl && !shift && !alt) ShortcutAction.FOCUS_ADDRESS_BAR else null
            KeyEvent.KEYCODE_R -> when {
                ctrl && alt && !shift -> ShortcutAction.READER_VIEW
                ctrl && !alt && shift -> ShortcutAction.HARD_RELOAD
                ctrl && !alt -> ShortcutAction.RELOAD
                else -> null
            }
            KeyEvent.KEYCODE_F5 -> when {
                alt -> null
                ctrl || shift -> ShortcutAction.HARD_RELOAD
                else -> ShortcutAction.RELOAD
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (alt && !ctrl && !shift) ShortcutAction.BACK else null
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (alt && !ctrl && !shift) ShortcutAction.FORWARD else null
            else -> null
        } ?: return null

        // Holding Ctrl+Tab or F3 keeps going; holding Ctrl+T must not open a stack of tabs.
        val repeatable = action == ShortcutAction.NEXT_TAB || action == ShortcutAction.PREVIOUS_TAB ||
            action == ShortcutAction.FIND_NEXT || action == ShortcutAction.FIND_PREVIOUS
        return if (repeated && !repeatable) null else action
    }
}
