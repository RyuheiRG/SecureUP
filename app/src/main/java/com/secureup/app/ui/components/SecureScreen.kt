package com.secureup.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bloquea capturas de pantalla y grabación de vídeo mientras la pantalla que
 * lo llama está en primer plano (`WindowManager.LayoutParams.FLAG_SECURE`).
 *
 * Se usa en las pantallas donde se escribe una contraseña: login, registro y
 * verificador de brechas. La bandera se quita al salir (`onDispose`), así el
 * resto de la app permite capturas con normalidad.
 *
 * Es un efecto de interfaz, no lógica de negocio: no guarda estado ni altera
 * el UiState de la pantalla.
 */
@Composable
fun SecureScreen() {
    val view = LocalView.current

    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        SecureFlag.retain(window)

        onDispose {
            SecureFlag.release(window)
        }
    }
}

/**
 * Lleva la cuenta de cuántas pantallas seguras están activas.
 *
 * Al navegar, Compose compone la pantalla nueva **antes** de liberar la
 * anterior. Si cada pantalla quitara la bandera al salir, Registro perdería
 * `FLAG_SECURE` al venir de Login. Con la cuenta solo se quita cuando ya no
 * queda ninguna pantalla segura en pantalla.
 */
private object SecureFlag {
    private val activeScreens = AtomicInteger(0)

    fun retain(window: Window?) {
        if (window == null) return
        // addFlags es idempotente: si la ventana ya lo tiene, no pasa nada.
        // Se pone siempre para cubrir la recreación de la Activity, donde la
        // composición nueva puede llegar antes de liberar la anterior.
        activeScreens.incrementAndGet()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun release(window: Window?) {
        if (window == null) return
        if (activeScreens.decrementAndGet() <= 0) {
            activeScreens.set(0)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/**
 * Busca la Activity que envuelve un Context. En Compose el contexto de una
 * vista puede venir envuelto en `ContextThemeWrapper` u otros `ContextWrapper`,
 * así que se desenvuelve hasta encontrarla.
 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
