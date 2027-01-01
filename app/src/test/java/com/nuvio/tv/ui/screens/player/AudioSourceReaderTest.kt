package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class AudioSourceReaderTest {
    private fun stream(i: Int) = Stream(
        name = "[TB] Add-on 1080p", title = null, description = "The.Film.2017.1080p.BluRay.DDP5.1.ENGLISH.x264-G$i.mkv ${i % 40 + 1} GB",
        url = "https://example.com/play/$i", ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
        behaviorHints = StreamBehaviorHints(null, null, null, null, filename = "The.Film.2017.1080p.BluRay.DDP5.1.ENGLISH.x264-G$i.mkv"),
        addonName = "Add-on", addonLogo = null
    )
    private fun ask(streams: List<Stream>) =
        AudioSourceReader.Request(streams, "https://example.com/video", listOf("The.Film.2017.1080p.BluRay.x264-G1.mkv"))

    @Test fun `a list that keeps changing still ends up complete`() = runBlocking {
        val all = List(1_245, ::stream)
        val reader = AudioSourceReader()
        val asked = MutableStateFlow(ask(all.take(100)))
        val job = launch { reader.follow(asked) }
        for (n in 200..1_245 step 95) {
            asked.value = ask(all.take(n))
            kotlinx.coroutines.delay(5)
        }
        asked.value = ask(all)
        val done = withTimeout(60_000) { reader.state.first { it.read === all } }
        job.cancel()
        assertEquals(1_245, done.choices.list.size)
        assertEquals(AudioSourceChoices.of(all, "https://example.com/video", ask(all).playing).list.map { it.key }, done.choices.list.map { it.key })
    }

    @Test fun `what was read is kept when only the badges change`() = runBlocking {
        val all = List(50, ::stream)
        val reader = AudioSourceReader()
        reader.read(ask(all))
        val first = reader.state.value.choices.list.associateBy { it.key }
        val again = all.map { it.copy() }
        reader.read(ask(again))
        assertSame(again, reader.state.value.read)
        assertTrue(reader.state.value.choices.list.all { first[it.key] === it })
    }
}
