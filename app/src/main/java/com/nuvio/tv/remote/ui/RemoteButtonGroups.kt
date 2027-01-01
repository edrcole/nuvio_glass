package com.nuvio.tv.remote.ui

import android.view.KeyEvent
import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.remote.RemoteButton

/** The sections the buttons are in on the Remote page. */
internal enum class RemoteButtonGroup(@param:StringRes val title: Int) {
    ARROWS(R.string.remote_group_arrows),
    BACK(R.string.remote_group_back),
    CHANNELS(R.string.remote_group_channels),
    PLAYBACK(R.string.remote_group_playback),
    COLORS(R.string.remote_group_colors),
    EXTRA(R.string.remote_group_extra)
}

internal fun groupOf(button: RemoteButton): RemoteButtonGroup = when (button.keyCode) {
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> RemoteButtonGroup.ARROWS
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> RemoteButtonGroup.BACK
    KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_LAST_CHANNEL,
    KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> RemoteButtonGroup.CHANNELS
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
    KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    KeyEvent.KEYCODE_MEDIA_RECORD, KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK, KeyEvent.KEYCODE_CAPTIONS -> RemoteButtonGroup.PLAYBACK
    KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_PROG_BLUE,
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9, in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> RemoteButtonGroup.COLORS
    else -> RemoteButtonGroup.EXTRA
}
