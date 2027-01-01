package com.nuvio.tv.core.profile

/** What the app does about the profile when it opens. */
enum class StartupProfile {
    /** The saved profile or the list of PINs is still being read. */
    WAIT,
    /** Straight into the profile used last. */
    OPEN,
    /** The usual way: the profile page when there is a choice to make or a PIN to enter. */
    ASK;

    companion object {
        /**
         * [pins] is the list saved on this TV, null until it has been read: a profile with a PIN
         * is never opened before that is known, also without internet.
         */
        fun of(remember: Boolean, everSelected: Boolean, activeId: Int, activeReady: Boolean, pins: Map<Int, Boolean>?): StartupProfile = when {
            !activeReady || pins == null -> WAIT
            remember && everSelected && pins[activeId] != true -> OPEN
            else -> ASK
        }
    }
}
