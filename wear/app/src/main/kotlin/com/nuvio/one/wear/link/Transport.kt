package com.nuvio.one.wear.link

import com.nuvio.one.link.Msg

enum class Via { PHONE, WIFI }

/** Why a connection ended, or never started. */
enum class End {
    /** No phone with Nuvio One nearby. */ NO_PHONE,
    /** The phone app hasn't been connected to a TV. */ NOT_SET_UP,
    /** The TV doesn't answer. */ TV_OFF,
    /** The TV no longer lets this watch in. */ REFUSED,
    /** It worked, then stopped. */ LOST
}

interface Transport {
    val via: Via
    /** Stays until the connection ends. [open] is called once messages can be sent, then [take] for each one that arrives. */
    suspend fun run(open: () -> Unit, take: (Msg) -> Unit): End
    fun send(m: Msg)
}
