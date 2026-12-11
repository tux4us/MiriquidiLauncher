// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Stellt das Fenster eines Vollbild-Dialogs auf die tatsächliche Bildschirmgröße ein. Ohne diese Angaben kann das
 * Fenster unter neueren Android-Versionen (Edge-to-Edge) über den sichtbaren Bereich hinausragen; Leisten am Rand
 * liegen dann außerhalb des Bildschirms. Muss innerhalb des Dialog-Inhalts aufgerufen werden.
 */
@Composable
internal fun FitDialogWindow() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.clearFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        WindowCompat.setDecorFitsSystemWindows(window, false)
    }
}

/**
 * Ersetzt im Paket `ui` das `AlertDialog` aus Material 3 (gleiche Parameter; die Dateien importieren das Original
 * deshalb nicht). Der Dialog hält Abstand zu Statusleiste, Navigationsleiste und Tastatur (`safeDrawing`):
 * - Je nach Android-Version und Gerät liegt das Dialogfenster Edge-to-Edge über den Systemleisten; hohe Dialoge
 *   reichten dann mit ihren Schaltflächen unter die Navigationsleiste.
 * - Bei geöffneter Tastatur wird der Dialog über der Tastatur angeordnet. Der Textbereich eines `AlertDialog` wird
 *   kleiner, die Schaltflächen bleiben sichtbar; ist der Inhalt scrollbar, rückt das fokussierte Feld ins Bild.
 * Erhält das Fenster keine Insets, weil es selbst schon innerhalb der Leisten liegt, bleibt nur der Mindestabstand.
 */
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.windowInsetsPadding(
            WindowInsets.safeDrawing.union(WindowInsets(top = DialogMinEdge, bottom = DialogMinEdge)),
        ),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}

/** Mindestabstand eines Dialogs zum oberen und unteren Fensterrand. */
private val DialogMinEdge = 24.dp

/**
 * Innenabstand eines Vollbild-Dialogs, damit Leisten oben und unten nicht unter Statusleiste, Navigationsleiste oder
 * Displayaussparung liegen. Liefert einen Modifier für den Wurzelcontainer (misst die Lage des Dialogfensters) und
 * den Abstand je Seite.
 *
 * Dialogfenster erhalten die Insets der Systemleisten je nach Android-Version und Gerät nicht zuverlässig: Manche
 * Geräte geben dem Fenster die volle Bildschirmgröße, liefern aber keine Insets; andere setzen es unterhalb der
 * Statusleiste an und lassen es unten über den Bildschirm hinausragen. Deshalb wird der sichere Bereich aus dem
 * Fenster der Activity gelesen (Edge-to-Edge, Insets kommen dort zuverlässig an) und mit der tatsächlichen Lage des
 * Dialogfensters auf dem Bildschirm verglichen. Je Seite gilt der größere Wert aus dieser Rechnung und den Insets,
 * die Compose im Dialog selbst sieht.
 */
@Composable
internal fun rememberDialogSafePadding(): Pair<Modifier, PaddingValues> {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    var measured by remember { mutableStateOf(Insets.NONE) }
    val measure = Modifier.onGloballyPositioned { measured = dialogSafeInsetsPx(view, context) }
    val compose = WindowInsets.safeDrawing
    val layoutDirection = LocalLayoutDirection.current
    val padding = with(density) {
        PaddingValues.Absolute(
            left = maxOf(measured.left.toDp(), compose.getLeft(density, layoutDirection).toDp()),
            top = maxOf(measured.top.toDp(), compose.getTop(density).toDp()),
            right = maxOf(measured.right.toDp(), compose.getRight(density, layoutDirection).toDp()),
            bottom = maxOf(measured.bottom.toDp(), compose.getBottom(density).toDp()),
        )
    }
    return measure to padding
}

/**
 * Wie weit das Dialogfenster `view` je Seite in Systemleisten oder Displayaussparung hineinragt oder über den
 * Bildschirm hinausreicht, in Pixeln. Bezug ist das Fenster der Activity, zu der der Dialog gehört.
 */
private fun dialogSafeInsetsPx(view: View, context: Context): Insets {
    val decor = context.findActivity()?.window?.decorView ?: return Insets.NONE
    val bars = ViewCompat.getRootWindowInsets(decor)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        ?: return Insets.NONE
    val decorPos = IntArray(2).also { decor.getLocationOnScreen(it) }
    val viewPos = IntArray(2).also { view.getLocationOnScreen(it) }
    val safeLeft = decorPos[0] + bars.left
    val safeTop = decorPos[1] + bars.top
    val safeRight = decorPos[0] + decor.width - bars.right
    val safeBottom = decorPos[1] + decor.height - bars.bottom
    return Insets.of(
        (safeLeft - viewPos[0]).coerceAtLeast(0),
        (safeTop - viewPos[1]).coerceAtLeast(0),
        (viewPos[0] + view.width - safeRight).coerceAtLeast(0),
        (viewPos[1] + view.height - safeBottom).coerceAtLeast(0),
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
