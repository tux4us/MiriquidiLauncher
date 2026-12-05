// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Einheitlicher Befehls-Button (Zurück, Öffnen, Löschen …): Beschriftung mit Rahmen und leichter Füllung in der
 * Schriftfarbe [color], damit Befehle von reinem Text unterscheidbar sind. Der waagrechte Außenabstand trennt
 * nebeneinanderliegende Buttons.
 */
@Composable
internal fun CommandButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.padding(horizontal = 3.dp),
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = color.copy(alpha = 0.14f),
            contentColor = color,
            disabledContainerColor = color.copy(alpha = 0.04f),
            disabledContentColor = color.copy(alpha = 0.38f),
        ),
        border = BorderStroke(1.dp, color.copy(alpha = if (enabled) 0.60f else 0.20f)),
        contentPadding = contentPadding,
        content = content,
    )
}
