package com.nuvio.tv.youtube

import kotlinx.coroutines.flow.MutableStateFlow

/** True while Shorts fill the whole screen, so the app's side menu steps aside. */
object OneTubeFullscreen {
    val active = MutableStateFlow(false)
}
