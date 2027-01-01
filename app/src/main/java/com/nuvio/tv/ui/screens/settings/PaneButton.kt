@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonBorder
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ButtonScale
import androidx.tv.material3.ButtonShape
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.RoundButtonShape
import com.nuvio.tv.ui.theme.buttonBorder
import com.nuvio.tv.ui.theme.buttonFocusFill
import com.nuvio.tv.ui.theme.buttonFocusInk
import com.nuvio.tv.ui.theme.buttonGray

/**
 * The usual button. On the right side of Settings it has the shape and highlight of the rows there
 * and doesn't grow, since a full-width one would stick out past the edge of the screen.
 */
@Composable
internal fun PaneButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scale: ButtonScale? = null,
    shape: ButtonShape? = null,
    colors: ButtonColors? = null,
    border: ButtonBorder? = null,
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit
) {
    if (LocalSettingsPane.current == null) {
        Button(
            onClick = onClick, modifier = modifier, enabled = enabled,
            scale = scale ?: ButtonDefaults.scale(), shape = shape ?: ButtonDefaults.shape(RoundButtonShape),
            colors = colors ?: ButtonDefaults.colors(
                containerColor = buttonGray(), contentColor = NuvioTheme.colors.TextPrimary,
                focusedContainerColor = buttonFocusFill(), focusedContentColor = buttonFocusInk()
            ),
            border = border ?: buttonBorder(),
            contentPadding = contentPadding ?: ButtonDefaults.ContentPadding, content = content
        )
        return
    }
    val row = settingsRowShape()
    Button(
        onClick = onClick, modifier = modifier, enabled = enabled,
        scale = ButtonDefaults.scale(focusedScale = 1f, pressedScale = 1f),
        shape = ButtonDefaults.shape(row),
        colors = colors ?: ButtonDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard, contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = NuvioTheme.colors.FocusBackground, focusedContentColor = NuvioTheme.colors.FocusContent
        ),
        border = ButtonDefaults.border(focusedBorder = Border(NuvioTheme.focusRing.border(2.dp), shape = row)),
        contentPadding = contentPadding ?: ButtonDefaults.ContentPadding, content = content
    )
}
