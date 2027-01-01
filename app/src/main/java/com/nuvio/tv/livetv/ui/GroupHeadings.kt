package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.GroupCategory
import com.nuvio.tv.ui.util.uiText

/** The group list has headings: categories always, playlists when [playlists] is on and there are several. */
internal fun List<ChannelGroup>.hasHeadings(playlists: Boolean): Boolean =
    any { it.category != null } || playlists && mapNotNull { it.sourceId }.distinct().size > 1

/** Names of the headings: the playlists' own, and the categories in the app's language. */
@Composable
internal fun headingNames(playlists: Map<String, String>): Map<String, String> {
    val categories = GroupCategory.entries.associate { it.key to uiText(it.title) }
    return remember(playlists, categories) { playlists + categories }
}

/** A group's title; a category's "All" entry comes in the app's language. */
@Composable
internal fun groupTitle(group: ChannelGroup): String = if (group.isCategory) uiText(group.title) else group.title

/**
 * [order] with [id] moved past the next group that is listed with it: under the same heading, or
 * among the favorite groups. Groups in between that are listed elsewhere, or not shown, don't
 * count as a step. Null when it is already at that end.
 */
internal fun movedGroupOrder(
    groups: List<ChannelGroup>, order: List<String>, id: String, delta: Int, headings: Boolean, playlist: String?
): List<String>? {
    val group = groups.firstOrNull { it.id == id } ?: return null
    val headed = groups.hasHeadings(headings)
    val near = groups.filter {
        !it.special && it.favorite == group.favorite && (!headed || it.section == group.section) &&
            (playlist == null || it.sourceId == null || it.sourceId == playlist)
    }.map { it.id }.sortedBy(order::indexOf)
    val past = near.getOrNull(near.indexOf(id) + delta) ?: return null
    val rest = (order - id).toMutableList()
    val at = rest.indexOf(past)
    if (at < 0) return null
    rest.add(if (delta > 0) at + 1 else at, id)
    return rest
}
