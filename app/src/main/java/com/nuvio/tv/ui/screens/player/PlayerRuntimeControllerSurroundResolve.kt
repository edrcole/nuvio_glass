package com.nuvio.tv.ui.screens.player

import android.content.Context
import android.util.Log
import androidx.media3.common.MimeTypes
import com.nuvio.tv.core.player.AudioPassthroughPolicy
import com.nuvio.tv.core.player.DeniedTranscodePlanner
import com.nuvio.tv.core.player.SurroundFormatResolver
import com.nuvio.tv.data.local.AudioOutputChannels
import com.nuvio.tv.data.local.DeniedCodecHandling
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.SurroundChannelTarget
import com.nuvio.tv.data.local.SurroundFormatMode

internal data class SurroundResolveInputs(
    val routeKey: String?,
    val isBluetooth: Boolean,
    val softwareDecodersAvailable: Boolean,
    val forceOpticalActive: Boolean,
    val effectiveDownmixEnabled: Boolean,
    val effectiveAudioOutputChannels: AudioOutputChannels,
    val livePcmProcessingActive: Boolean = false
)

internal data class SurroundResolveResult(
    val resolution: SurroundFormatResolver.Resolution,
    val targetChannels: Int?,
    val downmixEnabled: Boolean,
    val audioOutputChannels: AudioOutputChannels,
    val deniedTranscodeMimes: Set<String>,
    val eac3Target: Boolean = false,
    val limitEac3ToFiveOne: Boolean = false,
    val effectiveForceOptical: Boolean = false,
    /** Lossless formats to hand to the device as they are, not repacked by the app. */
    val systemLosslessMimes: Set<String> = emptySet()
)

internal fun resolveSurroundForRoute(
    context: Context,
    playerSettings: PlayerSettings,
    inputs: SurroundResolveInputs,
    retryEac3AtFiveOne: Boolean = false,
    eac3DisabledForRoute: Boolean = false,
    deviceLosslessGroups: Set<AudioPassthroughPolicy.Group> = emptySet()
): SurroundResolveResult {
    val currentRouteKey = inputs.routeKey
    val manualMode = playerSettings.surroundFormatMode == SurroundFormatMode.MANUAL
    val selectedChannels = when (playerSettings.surroundChannelTarget) {
        SurroundChannelTarget.AUTO -> null
        SurroundChannelTarget.CH_2_0 -> 2
        SurroundChannelTarget.CH_5_1 -> 6
        SurroundChannelTarget.CH_7_1 -> 8
    }
    val effectiveForceOptical = inputs.forceOpticalActive && !inputs.livePcmProcessingActive
    val routeIsHdmiArc = SurroundFormatResolver.routeKeyIsHdmiArc(currentRouteKey)
    val chainSnapshot = if (inputs.isBluetooth) null else AudioChainProbe.snapshot(context, currentRouteKey)
    val surroundResolution = if (chainSnapshot == null) {
        SurroundFormatResolver.Resolution.INERT
    } else {
        val learnedDeniedGroups = AudioRejectionReverifier.ledger.learnedFor(
            currentRouteKey,
            playerSettings.audioRejectionsConfirmed
        )
        SurroundFormatResolver.resolve(
            manualMode = manualMode,
            allowAc3 = playerSettings.allowAc3Passthrough,
            allowEac3 = playerSettings.allowEac3Passthrough,
            allowTrueHd = playerSettings.allowTruehdPassthrough,
            allowDts = playerSettings.allowDtsPassthrough,
            allowDtsHd = playerSettings.allowDtshdPassthrough,
            allowAacMultichannel = playerSettings.allowAacMultichannel,
            allowFlacMultichannel = playerSettings.allowFlacMultichannel,
            allowOpusMultichannel = playerSettings.allowOpusMultichannel,
            manualTranscodePreferred =
                playerSettings.deniedCodecHandling != DeniedCodecHandling.DECODE_PCM,
            manualChannelTargetChannels = selectedChannels,
            direct = chainSnapshot.direct,
            rawMaxPcmChannels = chainSnapshot.maxPcmChannels,
            routeIsBluetooth = false,
            routeIsHdmiArc = routeIsHdmiArc,
            softwareDecodersAvailable = inputs.softwareDecodersAvailable,
            forceOpticalActive = effectiveForceOptical,
            learnedDeniedGroups = learnedDeniedGroups,
            pcmProcessingWanted = inputs.effectiveDownmixEnabled || inputs.livePcmProcessingActive,
            livePcmProcessingActive = inputs.livePcmProcessingActive,
            sinkLossless = chainSnapshot.sinkLossless
        )
    }
    val surroundTargetChannels = surroundResolution.inferredChannelTarget
    val (surroundDownmixEnabled, surroundAudioOutputChannels) = resolveSurroundDownmix(
        effectiveDownmixEnabled = inputs.effectiveDownmixEnabled,
        effectiveAudioOutputChannels = inputs.effectiveAudioOutputChannels,
        manualChannelTargetChannels = selectedChannels,
        inferredChannelTarget = surroundTargetChannels
    )
    val wantsEac3 = manualMode &&
        playerSettings.deniedCodecHandling == DeniedCodecHandling.TRANSCODE_EAC3
    val eac3Target = wantsEac3 && Eac3TranscodingSupport.available && !eac3DisabledForRoute
    val transcodeEnabled = surroundResolution.transcodePreferred &&
        (!wantsEac3 || eac3Target)
    val deniedTranscodeMimes = DeniedTranscodePlanner.effectiveTranscodeMimes(
        policy = surroundResolution.policy,
        transcodeDeniedToAc3 = transcodeEnabled,
        forcePassthroughActive = effectiveForceOptical,
        outputMimeType = if (eac3Target) MimeTypes.AUDIO_E_AC3 else MimeTypes.AUDIO_AC3
    )
    return SurroundResolveResult(
        resolution = surroundResolution,
        targetChannels = surroundTargetChannels,
        downmixEnabled = surroundDownmixEnabled,
        audioOutputChannels = surroundAudioOutputChannels,
        deniedTranscodeMimes = deniedTranscodeMimes,
        eac3Target = eac3Target,
        limitEac3ToFiveOne = eac3Target && (selectedChannels == 6 || retryEac3AtFiveOne),
        effectiveForceOptical = effectiveForceOptical,
        systemLosslessMimes = buildSet {
            if (routeIsHdmiArc) addAll(arcSystemLosslessMimes(surroundResolution.policy, chainSnapshot?.direct))
            // The app's own way failed on this output before, so the device goes first.
            if (AudioPassthroughPolicy.Group.TRUEHD in deviceLosslessGroups) add(MimeTypes.AUDIO_TRUEHD)
            if (AudioPassthroughPolicy.Group.DTS_HD in deviceLosslessGroups) add(MimeTypes.AUDIO_DTS_HD)
        }
    )
}

/** Over ARC the TV forwards the sound, and it only does that reliably for formats it was given as they are. */
internal fun arcSystemLosslessMimes(
    policy: AudioPassthroughPolicy,
    direct: SurroundFormatResolver.DirectSupport?
): Set<String> = buildSet {
    if (direct?.trueHd == true && !policy.deniesPassthrough(MimeTypes.AUDIO_TRUEHD)) add(MimeTypes.AUDIO_TRUEHD)
    if (direct?.dtsHd == true && !policy.deniesPassthrough(MimeTypes.AUDIO_DTS_HD)) add(MimeTypes.AUDIO_DTS_HD)
}

/** Volume boost, night mode or the equalizer changes the sound, so it has to be decoded here instead of sent on as it is. */
internal fun PlayerRuntimeController.isLivePcmProcessingActive(): Boolean =
    !isTunnelingActiveForCurrentPlayback && (
        nightModeAudioProcessor.isNightModeEnabled() ||
            gainAudioProcessor.isGainEnabled() ||
            equalizerOutput().changesSound
        )

internal fun PlayerRuntimeController.applySurroundResolutionInPlace(reason: String): Boolean {
    if (_exoPlayer == null || isUsingMpvEngine()) return false
    val livePcmProcessingActive = isLivePcmProcessingActive()
    val pcmProcessingChanged =
        playbackSpeedAwareAudioSink?.setForcePcmForAudioProcessing(livePcmProcessingActive) == true
    val inputs = surroundResolveInputs ?: return false
    if (inputs.isBluetooth || currentAudioOutputRoute?.isBluetooth == true) return false
    val settings = currentPlayerSettingsForReport
    val routeKey = currentAudioOutputRoute?.key ?: inputs.routeKey
    val surround = resolveSurroundForRoute(
        context = context,
        playerSettings = settings,
        inputs = inputs.copy(
            routeKey = routeKey,
            livePcmProcessingActive = livePcmProcessingActive
        ),
        retryEac3AtFiveOne = eac3Retry.shouldLimitToFiveOne(currentStreamUrl, routeKey),
        eac3DisabledForRoute = eac3Retry.isEac3OpenFailedForRoute(routeKey),
        deviceLosslessGroups = losslessRoutes.deviceGroups(
            routeKey, settings.losslessDeviceRoutes, com.nuvio.tv.BuildConfig.VERSION_CODE
        )
    )
    val previousSurround = lastAppliedSurroundResolve
    val policy = surround.resolution.policy
    val policyChanged = playbackSpeedAwareAudioSink?.setPassthroughPolicy(policy) == true
    currentAudioPassthroughPolicy = policy
    ffmpegAudioRenderer?.applyDownmixSettings(
        downmixEnabled = surround.downmixEnabled,
        audioOutputChannels = surround.audioOutputChannels,
        downmixNormalizationEnabled = !settings.maintainOriginalAudioOnDownmix,
        lfeMixLevel = settings.downmixLfeLevel.level,
        forceOpticalPassthrough = surround.effectiveForceOptical,
        deniedTranscodeMimes = surround.deniedTranscodeMimes,
        eac3Target = surround.eac3Target,
        limitEac3ToFiveOne = surround.limitEac3ToFiveOne,
        refusedFormatsSink = playbackSpeedAwareAudioSink.takeIf { convertsRefusedAudio }
    )
    val changed =
        surroundResolveNeedsReselect(previousSurround, surround) ||
            policyChanged ||
            pcmProcessingChanged
    lastAppliedSurroundResolve = surround
    Log.i(
        PlayerRuntimeController.TAG,
        "SURROUND_RESOLVE_INPLACE: reason=$reason changed=$changed pcmProcessing=$livePcmProcessingActive " +
            "route=$routeKey " +
            "policy=[ac3=${policy.allowAc3} eac3=${policy.allowEac3} truehd=${policy.allowTrueHd} " +
            "dts=${policy.allowDts} dtshd=${policy.allowDtsHd} aacMc=${policy.allowAacMultichannel} " +
            "flacMc=${policy.allowFlacMultichannel} opusMc=${policy.allowOpusMultichannel} learned=${policy.learnedDeniedGroups}] " +
            "transcodePreferred=${surround.resolution.transcodePreferred} " +
            "eac3Target=${surround.eac3Target} limitEac3FiveOne=${surround.limitEac3ToFiveOne} " +
            "forceOptical=${surround.effectiveForceOptical} channelTarget=${surround.targetChannels}"
    )
    queuePlaybackRawEventLine(
        "surround_resolve_inplace reason=$reason changed=$changed pcmProcessing=$livePcmProcessingActive " +
            "ac3=${policy.allowAc3} eac3=${policy.allowEac3} truehd=${policy.allowTrueHd} " +
            "dts=${policy.allowDts} dtshd=${policy.allowDtsHd} aacMc=${policy.allowAacMultichannel} " +
            "flacMc=${policy.allowFlacMultichannel} opusMc=${policy.allowOpusMultichannel} " +
            "transcodePreferred=${surround.resolution.transcodePreferred} " +
            "eac3Target=${surround.eac3Target} limitEac3FiveOne=${surround.limitEac3ToFiveOne} " +
            "forceOptical=${surround.effectiveForceOptical} channelTarget=${surround.targetChannels}"
    )
    if (!changed) return false
    val wasPlaying = hasActivePlayIntent() && !userPausedManually
    playbackSpeedAwareAudioSink?.notifyAudioProcessingRequirementChanged()
    _exoPlayer?.let { player ->
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().build()
        if (!wasPlaying || userPausedManually) {
            player.playWhenReady = false
            player.pause()
        }
    }
    return true
}

internal fun resolveSurroundDownmix(
    effectiveDownmixEnabled: Boolean,
    effectiveAudioOutputChannels: AudioOutputChannels,
    manualChannelTargetChannels: Int?,
    inferredChannelTarget: Int?
): Pair<Boolean, AudioOutputChannels> {
    // Only auto-enable FFmpeg downmix for multichannel folding (e.g. 7.1 -> 5.1 on a 6ch route)
    // or when the user explicitly opted into downmix or a Decode Channel Target. Leaving 2ch
    // auto-inferred routes untouched keeps stereo TV loudness and balance identical to Android's mixer.
    val autoMultichannelFold = inferredChannelTarget != null && inferredChannelTarget >= 6
    val downmixEnabled = effectiveDownmixEnabled || manualChannelTargetChannels != null || autoMultichannelFold
    if (!downmixEnabled) {
        return false to effectiveAudioOutputChannels
    }
    val outputChannels = when {
        inferredChannelTarget == null -> effectiveAudioOutputChannels
        effectiveDownmixEnabled &&
            effectiveAudioOutputChannels.channelCount <= inferredChannelTarget ->
            effectiveAudioOutputChannels
        else -> surroundTargetToOutputChannels(
            inferredChannelTarget,
            effectiveAudioOutputChannels
        )
    }
    return true to outputChannels
}

internal fun surroundResolveNeedsReselect(
    previous: SurroundResolveResult?,
    next: SurroundResolveResult
): Boolean = previous != next
