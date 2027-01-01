package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.AudioPassthroughPolicy.Group

/**
 * Which way TrueHD and DTS-HD go out on each output. The app repacks them itself first. Where that fails, the
 * device sends them as they are, and a stream that fails that way too is decoded in the app, so it keeps its sound.
 */
internal class LosslessRouteMemory {

    enum class Step { DEVICE, DECODE }

    private val failedRoutes = mutableSetOf<String>()
    private val worthSaving = mutableSetOf<String>()
    private val deviceTried = mutableSetOf<String>()
    private val decodeTried = mutableSetOf<String>()

    /** [whileOpening]: the output never opened, as opposed to one that broke off during a film. */
    @Synchronized
    fun repackingFailed(routeKey: String, group: Group, whileOpening: Boolean) {
        if (group !in LOSSLESS) return
        val route = routeEntry(routeKey, group)
        failedRoutes += route
        if (whileOpening) worthSaving += route
    }

    /** The formats the device should send itself on this output: found out just now, or saved by this app version. */
    @Synchronized
    fun deviceGroups(routeKey: String?, saved: Set<String>, appVersion: Int): Set<Group> {
        if (routeKey == null) return emptySet()
        return LOSSLESS.filterTo(mutableSetOf()) {
            routeEntry(routeKey, it) in failedRoutes || savedEntry(routeKey, it, appVersion) in saved
        }
    }

    /**
     * What to try after an error on [streamUrl], or null when this has nothing left to offer.
     * [canPassThrough]: nothing the viewer set needs decoded sound. [deviceSends]: the device was sending already.
     */
    @Synchronized
    fun nextStep(
        streamUrl: String,
        group: Group,
        canPassThrough: Boolean,
        deviceSends: Boolean,
        noDecoder: Boolean
    ): Step? {
        val key = "$streamUrl::${group.name}"
        if (group in LOSSLESS && canPassThrough && !deviceSends && deviceTried.add(key)) return Step.DEVICE
        if (noDecoder && decodeTried.add(key)) return Step.DECODE
        return null
    }

    /** The device has been sending this format steadily: the entry to save, once, or null. */
    @Synchronized
    fun confirmDevice(routeKey: String, group: Group, appVersion: Int): String? =
        savedEntry(routeKey, group, appVersion).takeIf { worthSaving.remove(routeEntry(routeKey, group)) }

    @Synchronized
    fun forget() {
        failedRoutes.clear()
        worthSaving.clear()
        deviceTried.clear()
        decodeTried.clear()
    }

    companion object {
        /** Shared by every player, as a failed output stays failed for the whole app run. */
        val shared = LosslessRouteMemory()

        val LOSSLESS = setOf(Group.TRUEHD, Group.DTS_HD)

        private fun routeEntry(routeKey: String, group: Group) = "$routeKey::${group.name}"

        // The version is part of it, so an update gives the app's own way another try.
        private fun savedEntry(routeKey: String, group: Group, appVersion: Int) =
            "${routeEntry(routeKey, group)}::$appVersion"
    }
}
