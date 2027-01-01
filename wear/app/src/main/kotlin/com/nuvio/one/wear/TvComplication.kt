package com.nuvio.one.wear

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService

/** A shortcut on the watch face: what is on, or the remote when nothing is. */
class TvComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type, getString(R.string.tv_remote), getString(R.string.on_tv), "remote")
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val p = store.last?.play
        return if (p == null) data(request.complicationType, getString(R.string.tv_remote), store.last?.name.orEmpty(), "remote")
        else data(request.complicationType, p.title, getString(if (p.paused) R.string.paused_on_tv else R.string.on_tv), "now")
    }

    private fun data(type: ComplicationType, title: String, sub: String, go: String): ComplicationData? {
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_remote)).build()
        val about = text(if (sub.isBlank()) title else "$title, $sub")
        val tap = PendingIntent.getActivity(this, go.hashCode(), Intent(this, MainActivity::class.java).putExtra(MainActivity.GO, go).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return when (type) {
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(title), about).setMonochromaticImage(icon).setTapAction(tap).apply { if (sub.isNotBlank()) setTitle(text(sub)) }.build()
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(title.take(7).trim()), about).setMonochromaticImage(icon).setTapAction(tap).build()
            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(icon, about).setTapAction(tap).build()
            else -> null
        }
    }
    private fun text(t: String) = PlainComplicationText.Builder(t).build()
}
