package com.nuvio.tv.core.performance

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Launchers whose accessibility service only listens for remote keys and reads nothing on screen. */
private val KEY_ONLY_LAUNCHERS = setOf("com.spocky.projengmenu")

/** True when something is switched on, and all of it is a known launcher. Anything unknown may be a screen reader. */
internal fun onlyKnownLaunchers(packages: Collection<String>, exploresByTouch: Boolean, own: String? = null): Boolean =
    !exploresByTouch && packages.isNotEmpty() && packages.all { it in KEY_ONLY_LAUNCHERS || it == own }

/** Packages in Android's "package/service:package/service" list. */
internal fun servicePackages(list: String?): List<String> =
    list.orEmpty().split(':').map { it.substringBefore('/').trim() }.filter { it.isNotEmpty() }

private fun onlyLaunchersNow(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    if (!manager.isEnabled) return@runCatching false
    // Running services, and those switched on that are still starting.
    val running = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .map { it.resolveInfo?.serviceInfo?.packageName.orEmpty() }
    val listed = servicePackages(
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    )
    onlyKnownLaunchers(running + listed, manager.isTouchExplorationEnabled, context.packageName)
}.getOrDefault(false)

/**
 * While any accessibility service is on, the app describes its whole screen again after every change. A
 * launcher that only wants the remote's keys never reads that, so the description is left empty for it.
 * With a screen reader (or any service not known here) on, everything is described as usual.
 */
@Composable
fun LauncherQuiet(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val settings by DevicePerformance.state.collectAsState()
    var onlyLaunchers by remember { mutableStateOf(onlyLaunchersNow(context)) }
    DisposableEffect(context, lifecycle) {
        val check = { onlyLaunchers = onlyLaunchersNow(context) }
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val onState = AccessibilityManager.AccessibilityStateChangeListener { check() }
        val onTouch = AccessibilityManager.TouchExplorationStateChangeListener { check() }
        // A screen reader switched on with a remote shortcut, while the launcher's service was already on.
        val onList = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = check()
        }
        val onResume = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) check() }
        manager?.addAccessibilityStateChangeListener(onState)
        manager?.addTouchExplorationStateChangeListener(onTouch)
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, onList
        )
        lifecycle.addObserver(onResume)
        onDispose {
            manager?.removeAccessibilityStateChangeListener(onState)
            manager?.removeTouchExplorationStateChangeListener(onTouch)
            context.contentResolver.unregisterContentObserver(onList)
            lifecycle.removeObserver(onResume)
        }
    }
    val quiet = onlyLaunchers && settings.quietForLaunchers
    Box(
        modifier = Modifier.fillMaxSize().then(if (quiet) Modifier.clearAndSetSemantics { } else Modifier),
        propagateMinConstraints = true
    ) { content() }
}
