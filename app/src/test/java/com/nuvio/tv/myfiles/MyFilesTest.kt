package com.nuvio.tv.myfiles

import android.app.Application
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MyFilesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun read(path: String) = FileNames.guess(path).let { g -> listOf(g.title, g.year, g.season, g.episode, g.lastEpisode) }

    @Test fun `file names say what they are`() {
        assertEquals(listOf("Interstellar", 2014, null, null, null), read("Interstellar.2014.2160p.UHD.BluRay.x265.mkv"))
        assertEquals(listOf("Interstellar", 2014, null, null, null), read("Movies/Interstellar (2014)/movie.mkv"))
        assertEquals(listOf("2012", 2009, null, null, null), read("2012 (2009) 1080p.mp4"))
        assertEquals(listOf("Breaking Bad", null, 2, 3, null), read("Breaking.Bad.S02E03.720p.HDTV.mkv"))
        assertEquals(listOf("Breaking Bad", null, 2, 3, null), read("TV/Breaking Bad/Season 2/03 - Bit by a Dead Bee.mkv"))
        assertEquals(listOf("The Office", 2005, 1, 1, 2), read("The Office (2005) S01E01-E02.mkv"))
        assertEquals(listOf("Firefly", null, 1, 4, null), read("Firefly 1x04.avi"))
        assertEquals("tt0816692", FileNames.guess("Interstellar {imdb-tt0816692}.mkv").imdb)
        assertEquals("4K", FileNames.quality("a/b.2160p.mkv"))
        assertNull(FileNames.quality("a/b.mkv"))
    }

    @Test fun `camera videos are recognized and films are not taken for them`() {
        listOf("VID_20260809_141500.mp4", "IMG_0042.MOV", "PXL_20260101_101010.mp4", "20260809_141500.mp4", "GOPR0012.MP4", "DJI_0004.mp4", "GH010012.MP4", "IMG_E0042.MOV", "VID-20260809-WA0001.mp4", "C0012.MP4").forEach { assertTrue(it, FileNames.guess(it).camera) }
        listOf("movie.mkv", "Moving On (2022).mkv", "Interstellar.2014.mkv", "Wall-E (2008).mkv", "Vida (2018).mkv", "Walle.2008.mkv", "Image of Love (1990).mkv").forEach { assertFalse(it, FileNames.guess(it).camera) }
        assertEquals(Triple(2026, 8, 9), FileNames.dateIn("VID_20260809_141500.mp4"))
    }

    @Test fun `subtitles go with their video`() {
        assertTrue(FileNames.belongsTo("Film.en.srt", "Film.mkv"))
        assertFalse(FileNames.belongsTo("Film 2.srt", "Film.mkv"))
        assertEquals("en", FileNames.subtitleLanguage("Film.en.srt", "Film.mkv"))
        assertEquals("und", FileNames.subtitleLanguage("Film.srt", "Film.mkv"))
    }

    @Test fun `a player can ask for any part of a file`() {
        assertEquals(0L..99L, MyFilesServer.span(null, 100))
        assertEquals(10L..99L, MyFilesServer.span("bytes=10-", 100))
        assertEquals(10L..19L, MyFilesServer.span("bytes=10-19", 100))
        assertEquals(90L..99L, MyFilesServer.span("bytes=-10", 100))
        assertNull(MyFilesServer.span("bytes=100-", 100))
    }

    @Test fun `the link plays the file, from the middle too, and nothing without the word in it`() {
        val dir = File(app.cacheDir, "drive").apply { mkdirs() }
        val bytes = ByteArray(700_000) { (it * 31).toByte() }
        File(dir, "A #1 100%.mkv").writeBytes(bytes)
        MyFilesServer.opener = { DriveSpot(dir).open(it.substringAfter('\n')) }
        val url = MyFilesServer.urlFor("p\nA #1 100%.mkv")
        assertTrue(MyFilesServer.isOurs(url))
        assertArrayEquals(bytes, URL(url).readBytes())
        (URL(url).openConnection() as HttpURLConnection).run {
            setRequestProperty("Range", "bytes=500000-")
            assertEquals(206, responseCode)
            assertArrayEquals(bytes.copyOfRange(500_000, bytes.size), inputStream.readBytes())
        }
        val other = url.replace(Regex("/my-files/[0-9a-f]+/"), "/my-files/0000/")
        assertEquals(404, (URL(other).openConnection() as HttpURLConnection).responseCode)
    }

    private fun title(id: Int, name: String, tv: Boolean = false, s: Int? = null, e: Int? = null, last: Int? = null) = FileTitle(name, 2014, tv, "tt$id", id, null, s, e, last)

    @Test fun `what was found is kept`() {
        val store = MyFilesStore(app)
        val places = listOf(FilePlace("a", "Movies", "Family Drive", FileKind.BOTH, drive = "1A2B"), FilePlace("b", "Clips", "NAS", FileKind.HOME, share = "x", path = "c/d"))
        val files = listOf(MyFile("a", "f/x.mkv", 5, 6, listOf("x.en.srt"), title(1, "X", true, 1, 2, 3), chosen = true, looked = true), MyFile("b", "y.mp4", 7, 8, home = true, looked = true))
        store.write(places, files)
        assertEquals(places to files, store.read())
    }

    @Test fun `own copies are found by title and episode, connected ones first`() {
        val s = MyFilesState(files = listOf(
            MyFile("a", "small.mkv", 5, 0, title = title(1, "X")), MyFile("b", "big.mkv", 50, 0, title = title(1, "X")),
            MyFile("a", "e12.mkv", 5, 0, title = title(2, "Y", true, 1, 1, 2))), away = setOf("b"))
        assertEquals(listOf("small.mkv", "big.mkv"), MyFiles.copies(s, "tt1", null, null).map { it.path })
        assertEquals(1, MyFiles.copies(s, "tmdb:1", null, null).count { it.path == "small.mkv" })
        assertEquals(listOf("e12.mkv"), MyFiles.copies(s, "tt2:1:2", null, null).map { it.path })
        assertTrue(MyFiles.copies(s, "tt2:1:3", null, null).isEmpty())
        assertTrue(MyFiles.copies(s, "tt2", null, null).isEmpty())
    }

    @Test fun `a home video keeps its place, and a finished one starts over`() {
        val f = MyFile("a", "VID_20260809_141500.mp4", 5, 0, home = true)
        val id = HomeVideos.idOf(f)
        HomeVideos.save(app, id, 60_000, 600_000)
        assertEquals(60_000L to 600_000L, HomeVideos.load(app, id))
        HomeVideos.save(app, id, 595_000, 600_000)
        assertNull(HomeVideos.load(app, id))
        assertFalse(HomeVideos.onHome(app))
        assertFalse("nothing of the file is in the id", "VID" in id)
    }

    @Test fun `a folder plays on from the one chosen, by date`() {
        val list = listOf("VID_20260103_101010.mp4", "VID_20260101_101010.mp4", "VID_20260102_101010.mp4").map { MyFile("a", "trip/$it", 5, 0, home = true) }
        assertEquals(listOf("03", "01"), HomeVideos.restOfFolder(list[2], list).map { it.name.substring(10, 12) })
    }
}
