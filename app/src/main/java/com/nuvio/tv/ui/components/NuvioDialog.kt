package com.nuvio.tv.ui.components

import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection

import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.LocalAppleTvBorderEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassButtonsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassDropdownsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassHazeState
import com.nuvio.tv.ui.components.LocalLiquidGlassModeEnabled
import com.nuvio.tv.ui.components.appleLiquidGlassSurface
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.screens.settings.LocalSettingsHost
import com.nuvio.tv.ui.screens.settings.SettingsPane

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioDialog(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String? = null,
    width: Dp = 520.dp,
    titleTextAlign: TextAlign = TextAlign.Start,
    suppressFirstKeyUp: Boolean = true,
    usePlatformDefaultWidth: Boolean = true,
    containerBrush: Brush? = null,
    containerBorderColor: Color? = null,
    containerBorderWidth: Dp = NuvioTheme.spacing.hairline,
    containerCornerRadius: Dp = NuvioTheme.radii.xl,
    contentPadding: Dp = NuvioTheme.spacing.xl,
    contentSpacing: Dp = NuvioTheme.spacing.lg,
    scrollContent: Boolean = false,
    /** A short question: on the Settings page it is asked on the right without moving the page over. */
    compact: Boolean = false,
    backgroundContent: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    var isReady by remember { mutableStateOf(!suppressFirstKeyUp) }
    val liquidGlassEnabled = LocalLiquidGlassDropdownsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current
    val firstPress = Modifier.onPreviewKeyEvent { event ->
        val native = event.nativeKeyEvent
        if (isSelectKey(native.keyCode) || native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
            if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0) isReady = true
            if (!isReady) return@onPreviewKeyEvent true
        }
        false
    }
    if (LocalSettingsHost.current != null) {
        SettingsPane(title = title, onDismiss = onDismiss, wide = !compact, subtitle = subtitle) {
            Column(
                modifier = Modifier.fillMaxWidth().then(firstPress)
                    .then(if (scrollContent) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(top = 3.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(contentSpacing.coerceAtMost(12.dp)),
                content = content
            )
        }
        return
    }
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp.dp - NuvioTheme.spacing.xxxl).coerceAtLeast(320.dp)
    val containerShape = RoundedCornerShape(if (liquidGlassEnabled) 24.dp else containerCornerRadius)
    val backgroundModifier = if (containerBrush == null) {
        if (liquidGlassEnabled) {
            Modifier.appleLiquidGlassSurface(
                shape = containerShape,
                hazeState = hazeState,
                blurEnabled = true,
                tintAlpha = 0.78f,
                isHighlighted = true
            )
        } else {
            Modifier
                .clip(containerShape)
                .background(NuvioTheme.colors.BackgroundElevated, containerShape)
                .border(
                    containerBorderWidth,
                    containerBorderColor ?: NuvioTheme.colors.Border,
                    containerShape
                )
        }
    } else {
        Modifier
            .clip(containerShape)
            .background(containerBrush, containerShape)
            .border(
                containerBorderWidth,
                containerBorderColor ?: NuvioTheme.colors.Border,
                containerShape
            )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = usePlatformDefaultWidth)
    ) {
        AmbientDialogEffect(onDismiss)
        Box(
            modifier = Modifier
                .width(width)
                .heightIn(max = maxDialogHeight)
                .then(backgroundModifier)
                .then(
                    if (liquidGlassEnabled) Modifier else Modifier.border(
                        containerBorderWidth,
                        containerBorderColor ?: NuvioTheme.colors.Border,
                        containerShape
                    )
                )
                .then(firstPress)
        ) {
            backgroundContent()
            val contentModifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding)
            Column(
                modifier = if (scrollContent) {
                    contentModifier.verticalScroll(rememberScrollState())
                } else {
                    contentModifier
                },
                verticalArrangement = Arrangement.spacedBy(contentSpacing)
            ) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            textDirection = title.contentTextDirection()
                        ),
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = titleTextAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }

                content()
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioDialogActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val liquidGlassEnabled = LocalLiquidGlassButtonsEnabled.current
    if (!liquidGlassEnabled) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            colors = ButtonDefaults.colors(
                containerColor = if (isDestructive) Color(0xFF4A2323) else NuvioTheme.colors.BackgroundCard,
                contentColor = NuvioTheme.colors.TextPrimary
            ),
            content = content
        )
        return
    }

    val hazeState = LocalLiquidGlassHazeState.current
    val showBorder = LocalAppleTvBorderEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "dialogActionBtnScale"
    )
    val shape = RoundedCornerShape(999.dp)
    val tintAlpha = when {
        !enabled -> 0.24f
        isDestructive && isFocused -> 0.64f
        isDestructive -> 0.44f
        isFocused -> 0.62f
        else -> 0.38f
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused }
            .appleLiquidGlassSurface(
                shape = shape,
                hazeState = hazeState,
                blurEnabled = hazeState != null,
                tintAlpha = tintAlpha,
                isHighlighted = isFocused
            )
            .then(
                if (isDestructive) {
                    Modifier.background(Color(0xFF6B2424).copy(alpha = if (isFocused) 0.36f else 0.20f), shape)
                } else {
                    Modifier
                }
            )
            .then(
                if (showBorder && isFocused) {
                    Modifier.border(
                        width = APPLE_TV_FOCUS_BORDER_WIDTH,
                        brush = NuvioTheme.focusRing.brush(),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            ),
        shape = ButtonDefaults.shape(shape = shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContentColor = Color.White,
            pressedContentColor = Color.White,
            disabledContentColor = Color.White.copy(alpha = 0.4f)
        ),
        content = content
    )
}

private fun isSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}
