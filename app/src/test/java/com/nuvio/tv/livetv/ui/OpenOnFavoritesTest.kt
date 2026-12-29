package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenOnFavoritesTest {
    private val channels = listOf("a", "b").map {
        LiveChannel(
            key = it, sourceId = "one", sourceName = "one", name = it, tvgId = null, tvgName = null, logo = null,
            groupId = "News", group = "News", number = 0, url = "http://example/$it"
        )
    }

    private fun opensOn(settings: LiveTvSettings, favorites: List<String>): String {
        val user = LiveUserState(favorites = favorites)
        return openingGroup(settings, buildUi(channels, user, settings, null, "", true))
    }

    private val on = LiveTvSettings(rememberLastGroup = false, openOnFavorites = true)

    @Test fun `opens on Favorites when chosen`() = assertEquals(ChannelGroup.FAVORITES, opensOn(on, listOf("a")))

    @Test fun `opens on the main group with no favorites, or with Favorites hidden`() {
        assertEquals(ChannelGroup.ALL, opensOn(on, emptyList()))
        assertEquals(ChannelGroup.ALL, opensOn(on.copy(showFavoritesGroup = false), listOf("a")))
    }

    @Test fun `opens on the main group when not chosen`() =
        assertEquals(ChannelGroup.ALL, opensOn(on.copy(openOnFavorites = false), listOf("a")))
}
