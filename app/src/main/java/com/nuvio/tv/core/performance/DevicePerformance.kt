package com.nuvio.tv.core.performance

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.staticCompositionLocalOf
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PerformanceState(
    /** Performance mode: lighter looks only. Nothing that can be opened, played or chosen depends on it. */
    val lighter: Boolean = false,
    /** Little memory. */
    val smallBox: Boolean = false,
    /** Browsing kept stuttering since the app opened. */
    val stuttered: Boolean = false,
    /** Performance mode has been offered, or the viewer has set it: never offer it again. */
    val offered: Boolean = false,
    /** The viewer's own choice for See all; null follows Performance mode. */
    val seeAllChoice: Boolean? = null,
    val quietForLaunchers: Boolean = true
) {
    val shouldOffer: Boolean get() = !offered && !lighter && (smallBox || stuttered)

    /** Long Home rows end with See all instead of loading on without end. */
    val seeAllRows: Boolean get() = seeAllChoice ?: lighter
}

/** True where blur, card depth and idle motion should be left out. */
val LocalLighterLooks = staticCompositionLocalOf { false }

/** Performance choices of this device. They belong to the box, so they are never synced or kept per profile. */
object DevicePerformance {
    private val _state = MutableStateFlow(PerformanceState())
    val state: StateFlow<PerformanceState> = _state.asStateFlow()

    private var prefs: SharedPreferences? = null
    private val watch = StutterWatch()

    fun init(context: Context) {
        val saved = context.getSharedPreferences("device_performance", Context.MODE_PRIVATE)
        prefs = saved
        val memory = ActivityManager.MemoryInfo()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        runCatching { manager?.getMemoryInfo(memory) }
        _state.value = PerformanceState(
            lighter = saved.getBoolean(KEY_LIGHTER, false),
            smallBox = isSmallBox(MemoryBudget.isLowRamTier, memory.totalMem),
            offered = saved.getBoolean(KEY_OFFERED, false),
            seeAllChoice = if (saved.contains(KEY_SEE_ALL)) saved.getBoolean(KEY_SEE_ALL, false) else null,
            quietForLaunchers = saved.getBoolean(KEY_QUIET, true)
        )
    }

    internal fun isSmallBox(lowRamTier: Boolean, totalBytes: Long): Boolean =
        lowRamTier || totalBytes in 1 until SMALL_BOX_BYTES

    fun setLighter(on: Boolean) {
        _state.update { it.copy(lighter = on, offered = true) }
        prefs?.edit()?.putBoolean(KEY_LIGHTER, on)?.putBoolean(KEY_OFFERED, true)?.apply()
    }

    /** Saved as soon as the offer is on screen, so it can only ever come up once. */
    fun markOffered() {
        _state.update { it.copy(offered = true) }
        prefs?.edit()?.putBoolean(KEY_OFFERED, true)?.apply()
    }

    fun setSeeAllRows(on: Boolean) {
        _state.update { it.copy(seeAllChoice = on) }
        prefs?.edit()?.putBoolean(KEY_SEE_ALL, on)?.apply()
    }

    fun setQuietForLaunchers(on: Boolean) {
        _state.update { it.copy(quietForLaunchers = on) }
        prefs?.edit()?.putBoolean(KEY_QUIET, on)?.apply()
    }

    /** Called for every frame drawn, from the frame counter's own thread. */
    fun frame(route: String?, isLate: Boolean) {
        val now = _state.value
        if (now.offered || now.lighter || now.smallBox || now.stuttered) return
        if (watch.frame(SystemClock.uptimeMillis(), browsingScreen(route), isLate)) {
            _state.update { it.copy(stuttered = true) }
            LiveTvLoadReport.add("Performance: browsing kept stuttering, Performance mode will be offered")
        }
    }

    /** Only screens that are browsed count; a player or the guide has frames of its own. */
    internal fun browsingScreen(route: String?): String? =
        route?.substringBefore('/')?.substringBefore('?')?.takeIf { it in BROWSING }

    private val BROWSING = setOf("home", "detail", "stream", "search", "library", "discover", "settings")
    private const val SMALL_BOX_BYTES = 1_536L * 1024 * 1024
    private const val KEY_LIGHTER = "performance_mode"
    private const val KEY_OFFERED = "performance_mode_offered"
    private const val KEY_SEE_ALL = "see_all_rows"
    private const val KEY_QUIET = "quiet_for_launchers"
}
