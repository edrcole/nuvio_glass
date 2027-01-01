package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.BackupOrder
import com.nuvio.tv.livetv.model.BackupSection
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.screens.settings.livetvQualityHeading

/**
 * Both backup lists (Right twice, the bar's Backups button): a game's other channels and this
 * channel's own copies together, under the headings chosen in Channel Order.
 * Headings show only when there are two or more.
 */
@Composable
internal fun rememberBackupSections(
    copies: List<LiveChannel>,
    gameChannels: List<LiveChannel>,
    settings: LiveTvSettings,
    playlistNames: Map<String, String>,
    offerAsBackup: (LiveChannel) -> Boolean = { true }
): List<BackupSection> {
    val other = stringResource(R.string.livetv_backups_quality_other)
    return remember(copies, gameChannels, settings.backupGroupBy, settings.backupSourceOrder, settings.backupQualityOrder, playlistNames, other) {
        backupSections(copies, gameChannels, settings, playlistNames, other, offerAsBackup)
    }
}

/** The same ordered sections the Backup lists and the remote's backup cycle use. */
internal fun backupSections(
    copies: List<LiveChannel>,
    gameChannels: List<LiveChannel>,
    settings: LiveTvSettings,
    playlistNames: Map<String, String>,
    otherLabel: String,
    offerAsBackup: (LiveChannel) -> Boolean = { true }
): List<BackupSection> {
    val all = (gameChannels.filter(offerAsBackup) + copies).distinctBy { it.key }
    val sections = BackupOrder.organize(all, settings, playlistNames) { q -> livetvQualityHeading(q, otherLabel) }
    return if (sections.size < 2) {
        listOf(BackupSection("all", "", false, sections.firstOrNull()?.channels ?: all))
    } else {
        sections
    }
}

internal fun backupList(
    copies: List<LiveChannel>,
    gameChannels: List<LiveChannel>,
    settings: LiveTvSettings,
    playlistNames: Map<String, String>,
    otherLabel: String,
    offerAsBackup: (LiveChannel) -> Boolean = { true }
): List<LiveChannel> = backupSections(copies, gameChannels, settings, playlistNames, otherLabel, offerAsBackup)
    .flatMap { it.channels }

/** A fixed backup list for one run of quick backup-button presses. */
internal data class BackupCycleState(
    val channels: List<LiveChannel>,
    val originKey: String,
    val cursorKey: String,
    val gameId: String?
)

internal data class BackupCycleMove(
    val state: BackupCycleState,
    val target: LiveChannel,
    val index: Int,
    val total: Int
)

internal object BackupCycleLogic {
    fun start(channels: List<LiveChannel>, currentKey: String, gameId: String?): BackupCycleState? {
        if (channels.isEmpty() || channels.none { it.key != currentKey }) return null
        return BackupCycleState(channels, originKey = currentKey, cursorKey = currentKey, gameId = gameId)
    }

    fun advance(state: BackupCycleState, forward: Boolean): BackupCycleMove? {
        val size = state.channels.size
        if (size == 0) return null
        val index = state.channels.indexOfFirst { it.key == state.cursorKey }
        val nextIndex = when {
            index < 0 -> if (forward) 0 else size - 1
            else -> Math.floorMod(index + if (forward) 1 else -1, size)
        }
        val target = state.channels[nextIndex]
        if (target.key == state.cursorKey) return null
        return BackupCycleMove(state.copy(cursorKey = target.key), target, nextIndex, size)
    }

    /** While a jump waits to start, only the channel it started from or its target keeps the cycle. */
    fun continuesWhilePending(state: BackupCycleState, currentKey: String, gameId: String?): Boolean =
        state.gameId == gameId && (currentKey == state.originKey || currentKey == state.cursorKey)

    /** Once the jump has started, another channel or game ends the cycle and the next press starts fresh. */
    fun settled(state: BackupCycleState, currentKey: String, gameId: String?): BackupCycleState? = when {
        state.gameId != gameId -> null
        currentKey == state.cursorKey -> if (state.originKey == currentKey) state else state.copy(originKey = currentKey)
        else -> null
    }
}

/** Copies of the playing channel, marked "Same channel" when a game's other channels share the list. */
internal fun sameChannelKeys(copies: List<LiveChannel>, gameChannels: List<LiveChannel>, playingKey: String?): Set<String> =
    if (gameChannels.isEmpty()) emptySet() else copies.mapNotNullTo(HashSet()) { c -> c.key.takeIf { it != playingKey } }
