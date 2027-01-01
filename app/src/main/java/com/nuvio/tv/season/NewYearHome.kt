package com.nuvio.tv.season

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.DevicePerformance
import com.nuvio.tv.kids.KidsWatch
import com.nuvio.tv.smallwindow.SmallWindow
import com.nuvio.tv.ui.components.LocalStartupLoadingState
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** The New Year fireworks over Home's big picture. */
@Composable
internal fun NewYearHome(place: NewYearPlace, modifier: Modifier) {
    val context = LocalContext.current
    val store = remember { context.getSharedPreferences("season", Context.MODE_PRIVATE) }
    // Nothing is asked for outside these days, or once they were seen.
    val due = remember { NewYear.inSeason(KidsWatch.clock().day) && !store.getBoolean(NewYear.PLAYED, false) }
    if (!due) return
    val startup = LocalStartupLoadingState.current
    val speed = remember { DevicePerformance.state.value }
    NewYearSky(
        stringResource(R.string.new_year_words), place, few = speed.lighter || speed.smallBox, modifier,
        mayPlay = {
            // Not behind the opening picture.
            snapshotFlow { startup?.complete != false }.first { it }
            !SmallWindow.open && !KidsWatch.halted && withContext(Dispatchers.IO) { ask() }
        },
        onPlayed = { store.edit().putBoolean(NewYear.PLAYED, true).apply() }
    )
}

private fun ask(): Boolean = runCatching {
    val http = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
    http.newCall(Request.Builder().url(NewYear.ADDRESS).build()).execute().use { it.isSuccessful && NewYear.wanted(it.body?.string().orEmpty()) }
}.getOrDefault(false)
