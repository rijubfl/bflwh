package com.bfl.bflwh.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * When [keyboardEnabled] is false (Settings > Keyboard Enable off), text fields inside [content] never show
 * the on-screen keyboard, but still accept scanner input.
 *
 * The input session is still started (the Honeywell scanner wedge delivers barcodes through it, so blocking it
 * would drop scans). The keyboard is kept from showing instead:
 *  - keyboard "show" requests from the fields (e.g. tapping the field) are ignored;
 *  - the show that comes with starting the session is cancelled right away;
 *  - if the keyboard still starts to appear, it is hidden before the next frame is drawn (no flash).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SoftKeyboardGate(keyboardEnabled: Boolean, content: @Composable () -> Unit) {
    if (keyboardEnabled) {
        content()
        return
    }
    val view = LocalView.current
    // Android itself also opens the keyboard when a window with a focused text field gains focus or restarts
    // input (soft input state "unspecified"). Mark this window "always hidden" while the gate is on screen.
    DisposableEffect(view) {
        val window = windowOf(view)
        val before = window?.attributes?.softInputMode
        window?.setSoftInputState(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        // Clear a "keyboard requested visible" left over from an earlier field, and close a keyboard that an
        // earlier free-text field (e.g. a shop search or remarks box) left open when this gate appears.
        window?.let { hideImeInsets(it) }
        hideIme(view)
        view.postDelayed({ hideIme(view) }, 150)
        onDispose {
            if (window != null && before != null) {
                window.setSoftInputState(before and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
            }
            // Leaving the screen right after a scan field asked for the keyboard (before the gate's own hide ran)
            // left the keyboard open on the next screen (e.g. Home). Hide it on the way out, and again once the
            // late show request has arrived. The root view outlives this screen, so the posts still run.
            hideIme(view)
            view.postDelayed({ hideIme(view) }, 150)
            view.postDelayed({ hideIme(view) }, 400)
        }
    }
    // Ignores show(); hide() still works.
    val noKeyboard = remember(view) {
        object : SoftwareKeyboardController {
            override fun show() {}
            override fun hide() = hideIme(view)
        }
    }
    CompositionLocalProvider(LocalSoftwareKeyboardController provides noKeyboard) {
        InterceptPlatformTextInput(
            interceptor = { request, nextHandler ->
                coroutineScope {
                    // Checked before every frame, so a keyboard that starts to show is hidden before it is seen.
                    val listener = ViewTreeObserver.OnPreDrawListener {
                        if (isImeVisible(view)) hideIme(view)
                        true
                    }
                    view.viewTreeObserver.addOnPreDrawListener(listener)
                    // While this scan field has the input session, keyboard show requests are dropped.
                    ImeShowBlocker.begin(view.context)
                    try {
                        // The field asks for the keyboard right after the session starts: cancel it at once,
                        // and once more shortly after in case the request arrives late.
                        launch {
                            yield()
                            hideIme(view)
                            delay(50)
                            hideIme(view)
                        }
                        nextHandler.startInputMethod(request)
                    } finally {
                        ImeShowBlocker.end()
                        view.viewTreeObserver.removeOnPreDrawListener(listener)
                    }
                }
            },
            content = content
        )
    }
}

/** The window [view] is in: a dialog's own window, else the activity's. */
private fun windowOf(view: View): Window? {
    (view.parent as? DialogWindowProvider)?.let { return it.window }
    var p = view.parent
    while (p != null) {
        if (p is DialogWindowProvider) return p.window
        p = p.parent
    }
    var c: Context? = view.context
    while (c is ContextWrapper) {
        if (c is Activity) return c.window
        c = c.baseContext
    }
    return null
}

/** Changes only the keyboard state bits of the window's soft input mode; the adjust bits are kept. */
fun Window.setSoftInputState(state: Int) {
    val mode = attributes.softInputMode
    setSoftInputMode((mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv()) or state)
}

/** Changes only the adjust bits of the window's soft input mode; the keyboard state bits are kept. */
fun Window.setSoftInputAdjust(adjust: Int) {
    val mode = attributes.softInputMode
    setSoftInputMode((mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or adjust)
}

private fun isImeVisible(view: View): Boolean =
    ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true

private fun hideIme(view: View) {
    // Through the window's insets controller first: on Android 11 the window remembers "keyboard requested
    // visible" and shows it again on every input restart unless it is hidden this way.
    windowOf(view)?.let { hideImeInsets(it) }
    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    imm.hideSoftInputFromWindow(view.windowToken, 0)
}

/**
 * Marks the keyboard "not requested" on the window itself (platform API, Android 11+). The androidx compat
 * helper is not used: on Android 11 its hide workaround asks the keyboard to show.
 */
private fun hideImeInsets(window: Window) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        window.insetsController?.hide(android.view.WindowInsets.Type.ime())
    }
}
