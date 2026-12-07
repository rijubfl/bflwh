package com.bfl.bflwh.ui.common

import android.content.Context
import android.util.Log
import android.view.inputmethod.InputMethodManager
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

/**
 * Drops "show keyboard" requests while a scanner-only field (Keyboard Enable off) is focused.
 *
 * On the PDA (Android 11) the framework itself asks for the keyboard every time a text field starts input,
 * even when the field and Compose never request it; hiding it afterwards always gives a short flash.
 * This wraps the app's link to the keyboard service and ignores showSoftInput while [blocking] is on, so the
 * keyboard is never asked for. The input connection is untouched, so scanner (wedge) input still arrives.
 * If the wrapper can't be installed (other Android versions), nothing changes and the gate's hide still works.
 */
internal object ImeShowBlocker {

    private const val TAG = "ImeShowBlocker"
    private val active = AtomicInteger(0)
    @Volatile private var installed = false
    @Volatile private var loggedCaller = false

    val blocking: Boolean get() = active.get() > 0

    fun begin(context: Context) {
        install(context)
        active.incrementAndGet()
    }

    fun end() {
        if (active.decrementAndGet() < 0) active.set(0)
    }

    @Synchronized
    private fun install(context: Context) {
        if (installed) return
        installed = true
        runCatching {
            val imm = context.applicationContext.getSystemService(InputMethodManager::class.java)
                ?: error("no InputMethodManager")
            wrap(imm)
            // An activity can have its own InputMethodManager instance: wrap that one too.
            context.getSystemService(InputMethodManager::class.java)?.takeIf { it !== imm }?.let { wrap(it) }
        }.onFailure { Log.w(TAG, "Not installed: ${it.message}") }
    }

    private fun wrap(imm: InputMethodManager) {
        val field = InputMethodManager::class.java.getDeclaredField("mService").apply { isAccessible = true }
        val service = field.get(imm) ?: error("mService is null")
        if (Proxy.isProxyClass(service.javaClass)) return
        val iface = Class.forName("com.android.internal.view.IInputMethodManager")
        val handler = InvocationHandler { _, method, args ->
            if (method.name == "showSoftInput" && blocking) {
                if (!loggedCaller) {
                    loggedCaller = true
                    Log.i(TAG, "Blocked keyboard show (Keyboard Enable off)", Throwable("caller"))
                }
                return@InvocationHandler false
            }
            try {
                method.invoke(service, *(args ?: emptyArray()))
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }
        field.set(imm, Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), handler))
        Log.i(TAG, "Installed")
    }
}
