package com.nuvio.one.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders as L
import androidx.wear.protolayout.ModifiersBuilders as M
import androidx.wear.protolayout.ResourceBuilders as R2
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.nuvio.one.link.Game
import com.nuvio.one.link.Side
import com.nuvio.one.link.Theme
import com.nuvio.one.wear.link.first
import com.nuvio.one.wear.ui.look
import com.nuvio.one.wear.ui.score
import com.nuvio.one.wear.ui.time
import com.nuvio.one.wear.ui.tint
import com.nuvio.one.wear.ui.tonight
import kotlinx.coroutines.Dispatchers
import java.io.ByteArrayOutputStream

private fun game(): Game? = store.games.first(System.currentTimeMillis())
/** Changes with what the pictures show, or an old crest would stay. */
private fun version(g: Game?) = g?.sides?.joinToString("|") { it.art + it.color + (GameAlerts.crest(it.art) != null) }.hashCode().toString()

/** Your team's game: live, or the next one. */
class GameTile : TileService() {
    override fun onTileRequest(r: RequestBuilders.TileRequest): ListenableFuture<Tile> = SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
        val g = game()
        Tile.Builder().setResourcesVersion(version(g)).setFreshnessIntervalMillis(if (g?.state == "live") 60_000L else 15 * 60_000L)
            .setTileTimeline(Timeline.fromLayoutElement(GameTileLook(this@GameTile, g).layout(r.deviceConfiguration))).build()
    }
    override fun onTileResourcesRequest(r: RequestBuilders.ResourcesRequest): ListenableFuture<R2.Resources> = SuspendToFutureAdapter.launchFuture(Dispatchers.Main) { gameTileResources(this@GameTile, game()) }
    /** It is being looked at: ask how the game is now. */
    @Deprecated("Deprecated in Java") override fun onTileEnterEvent(e: androidx.wear.tiles.EventBuilders.TileEnterEvent) { sportsHub.refresh() }
}

private fun Bitmap.png() = R2.ImageResource.Builder().setInlineResource(R2.InlineImageResource.Builder().setData(ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
    .setWidthPx(width).setHeightPx(height).setFormat(R2.IMAGE_FORMAT_UNDEFINED).build()).build()

/** A crest, or the team's letter on its color. */
internal fun crestOf(s: Side, px: Int = 96): Bitmap {
    val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); val n = px.toFloat()
    val crest = GameAlerts.crest(s.art)
    if (crest != null) {
        val k = minOf(n / crest.width, n / crest.height) * .94f; val w = crest.width * k; val h = crest.height * k
        c.drawBitmap(crest, null, RectF((n - w) / 2, (n - h) / 2, (n + w) / 2, (n + h) / 2), p)
    } else {
        p.color = s.tint().toArgb(); c.drawCircle(n / 2, n / 2, n / 2, p)
        p.color = -1; p.textSize = n * .44f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER; c.drawText(s.name.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty(), n / 2, n * .655f, p)
    }
    return b
}
internal fun gameTileResources(c: Context, g: Game?): R2.Resources = R2.Resources.Builder().setVersion(version(g)).apply {
    addIdToImageMapping("tv", R2.ImageResource.Builder().setAndroidResourceByResId(R2.AndroidImageResourceByResId.Builder().setResourceId(R.drawable.ic_tv).build()).build())
    addIdToImageMapping("ball", R2.ImageResource.Builder().setAndroidResourceByResId(R2.AndroidImageResourceByResId.Builder().setResourceId(R.drawable.ic_ball).build()).build())
    if (g != null && g.sides.size == 2) {
        val back = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); val a = lerp(Color.Black, g.sides[0].tint(), .62f).toArgb(); val b = lerp(Color.Black, g.sides[1].tint(), .62f).toArgb()
        Canvas(back).drawRect(0f, 0f, 120f, 120f, Paint().apply { shader = LinearGradient(0f, 0f, 120f, 0f, intArrayOf(a, 0xFF0A0A0B.toInt(), b), null, Shader.TileMode.CLAMP) })
        addIdToImageMapping("back", back.png()); addIdToImageMapping("a", crestOf(g.sides[0]).png()); addIdToImageMapping("b", crestOf(g.sides[1]).png())
    }
}.build()

internal class GameTileLook(private val c: Context, private val g: Game?) {
    fun layout(d: DeviceParameters): L.LayoutElement {
        val look = (if (store.matchColors) store.theme else Theme()).look(); val k = d.screenWidthDp / 228f
        val all = L.Box.Builder().setWidth(expand()).setHeight(expand()).setHorizontalAlignment(L.HORIZONTAL_ALIGN_CENTER).setVerticalAlignment(L.VERTICAL_ALIGN_CENTER)
        if (g == null) return all.setModifiers(tap("sports", null)).addContent(L.Column.Builder().addContent(image("ball", 30f, Color.White)).addContent(gap(6f)).addContent(text(c.getString(R.string.no_game), 15f, Color.White, true)).addContent(text(c.getString(R.string.sports), 13f, Color(0xFFB9BDC1), false)).build()).build()
        if (g.sides.size == 2) all.addContent(L.Image.Builder().setResourceId("back").setWidth(expand()).setHeight(expand()).setContentScaleMode(L.CONTENT_SCALE_MODE_FILL_BOUNDS).build())
        val hide = store.hideScores; val live = g.state == "live"
        all.addContent(arc(Color.White.copy(alpha = .2f), 280f)); if (live && g.done > .004f) all.addContent(arc(look.accent, 280f * g.done.coerceIn(0f, 1f)))
        val mid = if (g.state == "pre" && g.at > 0) time(c, g.at) else g.score(hide)
        val board = if (g.sides.size == 2) L.Row.Builder().setVerticalAlignment(L.VERTICAL_ALIGN_CENTER).addContent(team("a", g.sides[0], k)).addContent(L.Box.Builder().setWidth(dp(84 * k)).addContent(text(mid, (if (mid.length > 5) 23f else 31f) * k, Color.White, true)).build()).addContent(team("b", g.sides[1], k)).build()
            else L.Box.Builder().setWidth(dp(170 * k)).addContent(text(g.title, 18f * k, Color.White, true, 2)).build()
        val first = when (g.state) { "live" -> if (hide) c.getString(R.string.live) else g.clock.ifBlank { c.getString(R.string.live) }; "pre" -> if (g.at < tonight()) c.getString(R.string.later_today) else android.text.format.DateFormat.format("EEE d MMM", g.at).toString(); else -> c.getString(R.string.finished) }
        val col = L.Column.Builder().addContent(gap(14f * k)).addContent(board).addContent(gap(3f)).addContent(L.Box.Builder().setWidth(dp(170 * k)).addContent(text(listOf(first, g.channel.ifBlank { g.league }).joinToString(", "), 12.5f * k, Color(0xFFD8DBDE), false)).build()).addContent(gap(9f * k))
        if (live && g.channel.isNotBlank()) col.addContent(L.Box.Builder().setHeight(dp(46 * k)).setModifiers(tap("watch", g.id, look.accent)).addContent(L.Row.Builder().setVerticalAlignment(L.VERTICAL_ALIGN_CENTER).addContent(image("tv", 20f * k, look.onAccent)).addContent(L.Spacer.Builder().setWidth(dp(6f)).build()).addContent(text(c.getString(R.string.watch_on_tv), 14f * k, look.onAccent, true)).build()).build())
        else col.addContent(gap(30f * k))
        return all.setModifiers(tap("game", g.id)).addContent(col.build()).build()
    }
    private fun arc(color: Color, length: Float) = L.Arc.Builder().setAnchorAngle(degrees(220f)).setAnchorType(L.ARC_ANCHOR_START).addContent(L.ArcLine.Builder().setLength(degrees(length)).setThickness(dp(4.5f)).setColor(argb(color.toArgb())).build())
        .setModifiers(M.Modifiers.Builder().setPadding(M.Padding.Builder().setAll(dp(3f)).build()).build()).build()
    private fun team(id: String, s: Side, k: Float) = L.Column.Builder().setWidth(dp(56 * k)).addContent(L.Image.Builder().setResourceId(id).setWidth(dp(42 * k)).setHeight(dp(42 * k)).build()).addContent(gap(3f)).addContent(text(s.short.ifBlank { s.name }, 13f * k, Color.White, true)).build()
    private fun gap(h: Float) = L.Spacer.Builder().setHeight(dp(h)).build()
    private fun image(id: String, size: Float, tint: Color) = L.Image.Builder().setResourceId(id).setWidth(dp(size)).setHeight(dp(size)).setColorFilter(L.ColorFilter.Builder().setTint(argb(tint.toArgb())).build()).build()
    private fun text(t: String, size: Float, color: Color, bold: Boolean, lines: Int = 1) = L.Text.Builder().setText(t).setMaxLines(lines).setOverflow(L.TEXT_OVERFLOW_ELLIPSIZE)
        .setFontStyle(L.FontStyle.Builder().setSize(sp(size)).setColor(argb(color.toArgb())).setWeight(if (bold) L.FONT_WEIGHT_BOLD else L.FONT_WEIGHT_NORMAL).build()).build()
    private fun tap(go: String, id: String?, bg: Color? = null): M.Modifiers {
        val a = ActionBuilders.AndroidActivity.Builder().setPackageName(c.packageName).setClassName(MainActivity::class.java.name).addKeyToExtraMapping(MainActivity.GO, ActionBuilders.stringExtra(go))
        if (id != null) a.addKeyToExtraMapping(MainActivity.GAME, ActionBuilders.stringExtra(id))
        return M.Modifiers.Builder().setClickable(M.Clickable.Builder().setId(go).setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(a.build()).build()).build())
            .setSemantics(M.Semantics.Builder().setContentDescription(c.getString(if (go == "watch") R.string.watch_on_tv else R.string.sports)).build())
            .apply { if (bg != null) { setBackground(M.Background.Builder().setColor(argb(bg.toArgb())).setCorner(M.Corner.Builder().setRadius(dp(23f)).build()).build()); setPadding(M.Padding.Builder().setStart(dp(15f)).setEnd(dp(15f)).build()) } }.build()
    }
}
