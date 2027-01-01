package com.nuvio.one.wear

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.nuvio.one.link.Game
import com.nuvio.one.link.Side
import com.nuvio.one.wear.link.first
import com.nuvio.one.wear.ui.score
import com.nuvio.one.wear.ui.time

/** The score of your team's game on the watch face, or when the next one starts. */
class GameComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        data(type, Game("", "Northern League", "football", "live", listOf(Side("Harbor", "2", color = "#8f2630", short = "HAR"), Side("Ridgeway", "1", color = "#1f62b5", short = "RID")), clock = "64'", done = .71f))
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = data(request.complicationType, store.games.first(System.currentTimeMillis()))

    private fun data(type: ComplicationType, g: Game?): ComplicationData? {
        val ball = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_ball)).build()
        val tap = PendingIntent.getActivity(this, 11, Intent(this, MainActivity::class.java).putExtra(MainActivity.GO, if (g == null) "sports" else "game").putExtra(MainActivity.GAME, g?.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val hide = store.hideScores
        val short = if (g == null) "" else if (g.state == "pre") time(this, g.at) else if (hide) getString(R.string.live) else g.score(false).replace(" ", "")
        val under = if (g == null || g.state == "pre" || hide) g?.sides?.firstOrNull()?.short.orEmpty() else if (g.state == "live") g.clock else getString(R.string.finished)
        val about = text(if (g == null) getString(R.string.no_game) else "${g.title.ifBlank { GameAlerts.line(g) }}, $short $under")
        return when (type) {
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(when { g == null -> getString(R.string.no_game); g.state == "pre" -> "${if (g.sides.size == 2) "${g.sides[0].short} v ${g.sides[1].short}" else g.title} $short"; hide -> "${g.sides.firstOrNull()?.short.orEmpty()} v ${g.sides.getOrNull(1)?.short.orEmpty()}"; else -> GameAlerts.line(g) }), about).setTapAction(tap).apply {
                if (g != null && under.isNotBlank() && g.state != "pre" && !hide) setTitle(text(under))
                if (g != null && g.sides.size == 2) setSmallImage(SmallImage.Builder(Icon.createWithBitmap(both(g)), SmallImageType.ICON).build()) else setMonochromaticImage(ball)
            }.build()
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(if (g == null) "-" else short.take(7)), about).setTapAction(tap).apply { if (under.isNotBlank()) setTitle(text(under.take(7))) else setMonochromaticImage(ball) }.build()
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(if (g?.state == "live") g.done.coerceIn(0f, 1f) else 0f, 0f, 1f, about).setText(text(if (g == null) "-" else short.take(7))).setTapAction(tap).apply { if (under.isNotBlank()) setTitle(text(under.take(7))) }.build()
            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(ball, about).setTapAction(tap).build()
            else -> null
        }
    }
    /** Both crests in one picture: a watch face has room for one. */
    private fun both(g: Game): Bitmap { val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawBitmap(crestOf(g.sides[0]), null, RectF(0f, 0f, 116f, 116f), null); c.drawBitmap(crestOf(g.sides[1]), null, RectF(76f, 76f, 192f, 192f), null); return b }
    private fun text(t: String) = PlainComplicationText.Builder(t).build()
}
