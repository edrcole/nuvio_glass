@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import kotlinx.coroutines.delay

/** Resting on a poster this long shows it large, so passing over one doesn't load it. */
private const val MOVE_SETTLE_MS = 220L

/**
 * The titles on offer when a film or show ends, as a short row of posters. Moving to one shows it large
 * behind, OK opens it, and holding OK (or Menu) opens the same menu as on any other poster.
 */
@Composable
internal fun PostPlayChoicesRow(
    choices: List<PostPlayRecommendation?>,
    selectedIndex: Int,
    firstFocusRequester: FocusRequester,
    playFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester?,
    onMoveTo: (Int) -> Unit,
    onOpen: (PostPlayRecommendation) -> Unit,
    onHold: (PostPlayRecommendation) -> Unit,
    modifier: Modifier = Modifier
) {
    val firstIndex = choices.indexOfFirst { it != null }
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    val currentOnMoveTo by rememberUpdatedState(onMoveTo)
    var focusedIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(focusedIndex) {
        val index = focusedIndex ?: return@LaunchedEffect
        delay(MOVE_SETTLE_MS)
        currentOnMoveTo(index)
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        verticalAlignment = Alignment.Bottom
    ) {
        choices.forEachIndexed { index, choice ->
            if (choice == null) return@forEachIndexed
            val holdTracker = rememberLongPressKeyTracker()
            Card(
                onClick = { onOpen(choice) },
                modifier = Modifier
                    .size(width = 108.dp, height = 162.dp)
                    .then(if (index == firstIndex) Modifier.focusRequester(firstFocusRequester) else Modifier)
                    .focusProperties {
                        if (index == firstIndex) left = playFocusRequester
                        upFocusRequester?.let { up = it }
                    }
                    .onFocusChanged { focus ->
                        if (focus.isFocused) focusedIndex = index
                        else if (focusedIndex == index) focusedIndex = null
                    }
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                            // On the release, so it can't reach the menu that opens and close it again.
                            if (native.action == AndroidKeyEvent.ACTION_UP) onHold(choice)
                            true
                        } else {
                            holdTracker.handle(native, ::isSelectKey) { onHold(choice) }
                        }
                    }
                    .semantics { contentDescription = choice.title },
                colors = CardDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundCard,
                    focusedContainerColor = NuvioTheme.colors.BackgroundCard
                ),
                shape = CardDefaults.shape(shape = shape),
                border = CardDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            NuvioTheme.spacing.hairline,
                            Color.White.copy(alpha = if (index == selectedIndex) 0.7f else 0.15f)
                        ),
                        shape = shape
                    ),
                    focusedBorder = Border(border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
                ),
                scale = CardDefaults.scale(focusedScale = 1.06f)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    // Under the poster, for a title that has none.
                    Text(
                        text = choice.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(NuvioTheme.spacing.sm)
                    )
                    AsyncImage(
                        model = choice.poster,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
