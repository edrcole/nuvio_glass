package com.nuvio.tv.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

/** An app that can be opened. [forTv]: it says it is made for a TV. [builtIn]: it came with the device. */
data class InstalledApp(val packageName: String, val name: String, val forTv: Boolean, val builtIn: Boolean)

/** The other apps on this TV. The list is read when something first asks for it and follows installs and removals. */
object InstalledApps {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _apps = MutableStateFlow<List<InstalledApp>?>(null)

    /** Null until it has been read. */
    val apps: StateFlow<List<InstalledApp>?> = _apps.asStateFlow()
    private var watching = false
    private val icons = LruCache<String, Bitmap>(80)

    @Synchronized
    fun start(context: Context) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                intent.data?.schemeSpecificPart?.let(icons::remove)
                refresh(app)
            }
        }, filter, ContextCompat.RECEIVER_EXPORTED)
        refresh(app)
    }

    private fun refresh(context: Context) {
        scope.launch { runCatching { read(context) }.onSuccess { _apps.value = it } }
    }

    private fun read(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val tv = launchable(pm, Intent.CATEGORY_LEANBACK_LAUNCHER)
        val phone = launchable(pm, Intent.CATEGORY_LAUNCHER)
        val tvPackages = tv.mapTo(HashSet()) { it.activityInfo.packageName }
        val order = Collator.getInstance()
        return (tv + phone)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                val info = it.activityInfo
                InstalledApp(
                    packageName = info.packageName,
                    name = it.loadLabel(pm).toString().trim().ifBlank { info.packageName },
                    forTv = info.packageName in tvPackages,
                    builtIn = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                )
            }
            .sortedWith { a, b -> order.compare(a.name, b.name) }
    }

    private fun launchable(pm: PackageManager, category: String): List<ResolveInfo> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

    /** Opens the app. False when it has nothing to open any more. */
    fun open(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    fun openInfo(context: Context, packageName: String): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess

    fun cachedIcon(packageName: String): Bitmap? = icons.get(packageName)

    /** A square picture made to be cut into a circle: it is filled to the edges, whatever the app ships. */
    suspend fun icon(context: Context, packageName: String): Bitmap? = icons.get(packageName) ?: withContext(Dispatchers.IO) {
        runCatching { draw(context.packageManager, packageName) }.getOrNull()?.also { icons.put(packageName, it) }
    }

    private fun draw(pm: PackageManager, packageName: String): Bitmap {
        val info = pm.getApplicationInfo(packageName, 0)
        val activity = (pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName))
            ?.component?.let { runCatching { pm.getActivityInfo(it, 0) }.getOrNull() }
        val hasIcon = info.icon != 0 || (activity?.icon ?: 0) != 0
        val banner = if (hasIcon) null else activity?.loadBanner(pm) ?: info.loadBanner(pm)
        val picture = banner ?: activity?.loadIcon(pm) ?: info.loadIcon(pm)
        val out = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (Build.VERSION.SDK_INT >= 26 && picture is AdaptiveIconDrawable) {
            // The launcher shape shows the middle 72 of 108 units; the rest is spare for movement.
            val spare = ICON_PX / 4
            listOf(picture.background, picture.foreground).forEach { layer ->
                layer?.setBounds(-spare, -spare, ICON_PX + spare, ICON_PX + spare)
                layer?.draw(canvas)
            }
            return out
        }
        val flat = flatten(picture)
        canvas.drawColor(edgeColor(flat))
        val room = ICON_PX * if (banner != null) 0.92f else 0.74f
        val scale = minOf(room / flat.width, room / flat.height)
        val w = flat.width * scale
        val h = flat.height * scale
        val left = (ICON_PX - w) / 2
        val top = (ICON_PX - h) / 2
        canvas.drawBitmap(flat, null, android.graphics.RectF(left, top, left + w, top + h),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun flatten(d: Drawable): Bitmap {
        val w = d.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(512) ?: ICON_PX
        val h = d.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(512) ?: ICON_PX
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            d.setBounds(0, 0, w, h)
            d.draw(Canvas(it))
        }
    }

    /** The color around the picture's edge, so the circle looks like part of it; dark when the edge is see-through. */
    private fun edgeColor(b: Bitmap): Int {
        val x = b.width - 1
        val y = b.height - 1
        val inset = (minOf(b.width, b.height) / 12)
        val spots = listOf(
            b.getPixel(inset, y / 2), b.getPixel(x - inset, y / 2), b.getPixel(x / 2, inset), b.getPixel(x / 2, y - inset)
        ).filter { Color.alpha(it) > 240 }
        if (spots.size < 3) return 0xFF26262B.toInt()
        return Color.rgb(
            spots.sumOf { Color.red(it) } / spots.size,
            spots.sumOf { Color.green(it) } / spots.size,
            spots.sumOf { Color.blue(it) } / spots.size
        )
    }

    private const val ICON_PX = 192
}

/** The apps on Home, in order: the viewer's own pick, or a first few that were installed by them and made for a TV. */
internal fun homeApps(installed: List<InstalledApp>, chosen: List<String>?): List<InstalledApp> {
    if (chosen == null) return installed.sortedWith(compareBy({ it.builtIn }, { !it.forTv })).take(FIRST_APPS)
    val byPackage = installed.associateBy { it.packageName }
    return chosen.mapNotNull(byPackage::get)
}

private const val FIRST_APPS = 7
