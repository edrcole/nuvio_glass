package com.nuvio.tv.livetv.thumbs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeekThumbnailTest {
    private fun picture() = Bitmap.createBitmap(240, 134, Bitmap.Config.RGB_565).apply {
        eraseColor(Color.BLACK)
    }

    @Test
    fun whereTheSeekIsGoingComesBeforeWhatItPassed() {
        // Held forward, four pictures at a time: here, then the next two stops, then the neighbours.
        assertEquals(listOf(20, 24, 28, 21, 19, 22, 18, 23, 17), SeekThumbs.seekOrder(20, 4, 100))
        assertEquals(listOf(20, 16, 12, 19, 21, 18, 22, 17, 23), SeekThumbs.seekOrder(20, -4, 100))
        // Just opened, or at either end of the video.
        assertEquals(listOf(20, 21, 19, 22, 18, 23, 17), SeekThumbs.seekOrder(20, 0, 100))
        assertEquals(listOf(0, 1, 2, 3), SeekThumbs.seekOrder(0, -5, 100))
        assertEquals(listOf(9, 8, 7, 6), SeekThumbs.seekOrder(9, 60, 10))
    }

    @Test
    fun theOldPreviewSwitchIsCarriedOverOnlyOnce() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        SeekThumbSettings.update(context) { it.copy(enabled = false) }
        SeekThumbSettings.adoptOldPreview(context)
        assertTrue(SeekThumbSettings.values.value.enabled)
        SeekThumbSettings.update(context) { it.copy(enabled = false) }
        SeekThumbSettings.adoptOldPreview(context)
        assertFalse(SeekThumbSettings.values.value.enabled)
    }

    @Test
    fun theHiddenPlayerOnlyHelpsWhereTheFileCannotBeRead() {
        listOf(SeekThumbs.MSG_TORRENT, SeekThumbs.MSG_STREAMED, SeekThumbs.MSG_LOOPBACK, SeekThumbs.MSG_FORMAT)
            .forEach { assertTrue(com.nuvio.tv.ui.screens.player.hiddenPlayerCanHelp(it)) }
        listOf(null, SeekThumbs.MSG_MAKING, SeekThumbs.MSG_LOW_MEMORY, SeekThumbs.MSG_ONE_DECODER, SeekThumbs.MSG_PROTECTED, SeekThumbs.MSG_4K_OFF)
            .forEach { assertFalse(com.nuvio.tv.ui.screens.player.hiddenPlayerCanHelp(it)) }
    }

    @Test
    fun blackKeyframeIsReplacedByTheRetry() {
        val first = picture()
        val next = picture().apply { eraseColor(Color.YELLOW); setPixel(3, 3, Color.RED) }
        assertSame(next, first.usableThumbnail { next })
        assertTrue(first.isRecycled)
        assertFalse(next.isRecycled)
    }

    @Test
    fun darkDetailOutsideTheCentreDoesNotTriggerAnotherRead() {
        val dark = picture().apply { setPixel(0, height - 1, Color.rgb(0, 8, 0)) }
        assertSame(dark, dark.usableThumbnail { error("Unexpected retry") })
    }

    @Test
    fun anEmptyFrameOfAnyColourIsNotAPicture() {
        listOf(Color.GREEN, Color.rgb(16, 16, 16)).forEach { colour ->
            assertNull(picture().apply { eraseColor(colour) }.usableThumbnail())
        }
    }

    @Test
    fun repeatedBlackFramesAreDiscardedAfterOneRetry() {
        var retries = 0
        val second = picture()
        assertNull(picture().usableThumbnail { retries++; second })
        assertEquals(1, retries)
        assertTrue(second.isRecycled)
        assertNull(picture().usableThumbnail { null })
    }

    @Test
    fun oldBlackJpegIsRejectedEvenWhenItDecodesSuccessfully() {
        val bytes = ByteArrayOutputStream().use {
            assertTrue(picture().compress(Bitmap.CompressFormat.JPEG, 78, it))
            it.toByteArray()
        }
        val cached = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertNull(cached.usableThumbnail())
        assertTrue(cached.isRecycled)
    }
}
