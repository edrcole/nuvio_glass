package com.nuvio.one.wear

import android.content.Context
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders as L
import androidx.wear.protolayout.ModifiersBuilders as M
import androidx.wear.protolayout.ResourceBuilders as R2
import androidx.wear.protolayout.StateBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.nuvio.one.link.Key
import com.nuvio.one.link.Theme
import com.nuvio.one.wear.ui.Button
import com.nuvio.one.wear.ui.Muted
import com.nuvio.one.wear.ui.look
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers

/** What is on, with a pause button that works without opening the app. */
class TvTile : TileService() {
    override fun onTileRequest(r: RequestBuilders.TileRequest): ListenableFuture<Tile> = SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
        if (r.currentState.lastClickableId == PRESS) tvLink.once(Key("pp"))
        Tile.Builder().setResourcesVersion(VERSION).setTileTimeline(Timeline.fromLayoutElement(TileLook(this@TvTile).layout(r.deviceConfiguration))).build()
    }

    override fun onTileResourcesRequest(r: RequestBuilders.ResourcesRequest): ListenableFuture<R2.Resources> = SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
        tileResources()
    }
}

internal fun tileResources(): R2.Resources = R2.Resources.Builder().setVersion(VERSION).apply {
            for ((n, d) in listOf("remote" to R.drawable.ic_remote, "play" to R.drawable.ic_play, "pause" to R.drawable.ic_pause, "mic" to R.drawable.ic_mic, "logo" to R.mipmap.ic_launcher_foreground))
                addIdToImageMapping(n, R2.ImageResource.Builder().setAndroidResourceByResId(R2.AndroidImageResourceByResId.Builder().setResourceId(d).build()).build())
        }.build()

/** How the tile looks. Apart from the service, so it can be drawn in a test. */
internal class TileLook(private val c: Context) {
    private fun getString(id: Int) = c.getString(id)

    fun layout(d: DeviceParameters): L.LayoutElement {
        val s = store.last; val p = s?.play; val look = (if (store.matchColors) s?.theme ?: Theme() else Theme()).look()
        // Three circles, smaller on a small watch so the outer two stay clear of the edge.
        val k = (d.screenWidthDp / 228f).coerceAtMost(1f); val side = 52f * k; val main = 64f * k
        val wide = (d.screenWidthDp * .68f)
        val text = L.Column.Builder().setModifiers(tap("open", launch(if (p != null) "now" else "picks"), getString(R.string.app_name)).build())
            .addContent(line(p?.title ?: s?.name ?: getString(R.string.app_name), 15f, Color.White, true, wide))
            .addContent(line(p?.let { if (it.kind == "live") it.channel else it.sub } ?: getString(R.string.nothing_on), 13f, Muted, false, wide)).build()
        val middle = if (p != null) round(if (p.paused) "play" else "pause", main, look.accent, look.onAccent, tap(PRESS, ActionBuilders.LoadAction.Builder().setRequestState(StateBuilders.State.Builder().build()).build(), getString(R.string.play_pause)))
            else round("play", main, look.accent, look.onAccent, tap("picks", launch("picks"), getString(R.string.pick)))
        val row = L.Row.Builder().addContent(round("remote", side, Button, Color.White, tap("remote", launch("remote"), getString(R.string.remote)))).addContent(gap(8f * k, 0f))
            .addContent(middle).addContent(gap(8f * k, 0f)).addContent(round("mic", side, Button, Color.White, tap("mic", launch("voice"), getString(R.string.voice)))).build()
        val all = L.Column.Builder().addContent(L.Image.Builder().setResourceId("logo").setWidth(dp(40f)).setHeight(dp(40f)).build())
            .addContent(text).addContent(gap(0f, 10f)).addContent(row).build()
        return L.Box.Builder().setWidth(expand()).setHeight(expand()).setHorizontalAlignment(L.HORIZONTAL_ALIGN_CENTER).setVerticalAlignment(L.VERTICAL_ALIGN_CENTER).addContent(all).build()
    }

    private fun gap(w: Float, h: Float) = L.Spacer.Builder().setWidth(dp(w)).setHeight(dp(h)).build()
    private fun line(t: String, size: Float, c: Color, bold: Boolean, wide: Float) = L.Box.Builder().setWidth(dp(wide)).addContent(
        L.Text.Builder().setText(t).setMaxLines(1).setOverflow(L.TEXT_OVERFLOW_ELLIPSIZE).setFontStyle(
            L.FontStyle.Builder().setSize(sp(size)).setColor(argb(c.toArgb())).setWeight(if (bold) L.FONT_WEIGHT_BOLD else L.FONT_WEIGHT_NORMAL).build()).build()).build()
    private fun round(icon: String, size: Float, bg: Color, fg: Color, m: M.Modifiers.Builder) = L.Box.Builder().setWidth(dp(size)).setHeight(dp(size))
        .setModifiers(m.setBackground(M.Background.Builder().setColor(argb(bg.toArgb())).setCorner(M.Corner.Builder().setRadius(dp(size / 2)).build()).build()).build())
        .addContent(L.Image.Builder().setResourceId(icon).setWidth(dp(24f)).setHeight(dp(24f)).setColorFilter(L.ColorFilter.Builder().setTint(argb(fg.toArgb())).build()).build()).build()
    private fun tap(id: String, a: ActionBuilders.Action, label: String) = M.Modifiers.Builder().setClickable(M.Clickable.Builder().setId(id).setOnClick(a).build())
        .setSemantics(M.Semantics.Builder().setContentDescription(label).build())
    private fun launch(go: String) = ActionBuilders.LaunchAction.Builder().setAndroidActivity(ActionBuilders.AndroidActivity.Builder().setPackageName(c.packageName).setClassName(MainActivity::class.java.name)
        .addKeyToExtraMapping(MainActivity.GO, ActionBuilders.stringExtra(go)).build()).build()
}

private const val VERSION = "1"
private const val PRESS = "pp"
