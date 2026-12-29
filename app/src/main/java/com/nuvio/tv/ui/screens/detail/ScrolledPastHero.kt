package com.nuvio.tv.ui.screens.detail

import androidx.annotation.DoNotInline
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf

/**
 * True once the details page has scrolled past its hero (the first item).
 *
 * Keep this out of MetaDetailsContent. That function is so large that the release build's shrinker
 * ran out of registers and gave this block the number of another block it had been merged with, so
 * opening any details page crashed with a ClassCastException (1.2.0-beta.8). DoNotInline stops the
 * shrinker from folding it back in.
 */
@DoNotInline
internal fun scrolledPastHeroState(listState: LazyListState): State<Boolean> = derivedStateOf {
    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 200
}
