package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The shared player's picture shows in a window over the guide (the Channel Builder): the guide lets go of it meanwhile. */
internal object LiveVideoElsewhere {
    var on by mutableStateOf(false)
}
