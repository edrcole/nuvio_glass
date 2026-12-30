@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Description
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.R
import com.nuvio.tv.core.cloud.PremiumizeCloudLibraryPosterUrl
import com.nuvio.tv.core.cloud.TorboxCloudLibraryPosterUrl
import com.nuvio.tv.core.cloud.cloudLibraryDisplayArtworkUrl
import com.nuvio.tv.ui.util.rememberRawSvgPainter

private const val NuvioGlassRepositoryUrl = "https://github.com/edrcole/nuvio_glass"
private const val NuvioOneRepositoryUrl = "https://github.com/zoga2o3-ops/Nuvio-One"
private const val NuvioPlusIptvRepositoryUrl = "https://github.com/homelessbrian/NuvioPlusIPTV"
private const val NuvioRepositoryUrl = "https://github.com/NuvioMedia/NuvioTV"
private const val JellyfinDoomsdayUrl = "https://github.com/tjklint/jellyfin-doomsday"
private const val AndroidLiquidGlassUrl = "https://github.com/Kyant0/AndroidLiquidGlass"
private const val BitChordUrl = "https://github.com/kushagrasinghx/BitChord"
private const val GameIconsUrl = "https://game-icons.net"
private const val BigShouldersUrl = "https://github.com/xotypeco/big_shoulders"
private const val TmdbUrl = "https://www.themoviedb.org"
private const val TraktUrl = "https://trakt.tv"
private const val SimklUrl = "https://simkl.com"
private const val PremiumizeUrl = "https://www.premiumize.me"
private const val TorboxUrl = "https://torbox.app"
private const val MdbListUrl = "https://mdblist.com"
private const val IntroDbUrl = "https://introdb.app/"
private const val SmartTubeUrl = "https://github.com/yuliskov/SmartTube"
private const val SponsorBlockUrl = "https://sponsor.ajay.app"
private const val DeArrowUrl = "https://dearrow.ajay.app"
private const val ImdbDatasetsUrl = "https://developer.imdb.com/non-commercial-datasets/"
private const val ApacheLicenseUrl = "https://www.apache.org/licenses/LICENSE-2.0"
private const val Gpl3LicenseUrl = "https://www.gnu.org/licenses/gpl-3.0.html"
private const val Gpl2LicenseUrl = "https://www.gnu.org/licenses/old-licenses/gpl-2.0.html"
private const val MitLicenseUrl = "https://opensource.org/licenses/MIT"
private const val OflLicenseUrl = "https://scripts.sil.org/OFL"
private const val CcBy3Url = "https://creativecommons.org/licenses/by/3.0/"
private const val SherpaOnnxUrl = "https://github.com/k2-fsa/sherpa-onnx"
private const val HazeLicenseUrl = "https://github.com/chrisbanes/haze/blob/1.7.2/LICENSE"
private const val LibMpvAndroidUrl = "https://github.com/abdallahmehiz/mpv-android"
private const val WireGuardUrl = "https://www.wireguard.com"
private const val OpenVpnUrl = "https://github.com/OpenVPN/openvpn"
private const val FfmpegUrl = "https://ffmpeg.org"
private const val LibVlcUrl = "https://code.videolan.org/videolan/vlc-android"
private const val LibAssUrl = "https://github.com/NuvioMedia/nuvio-libass"
private const val QuickJsKtUrl = "https://github.com/dokar3/quickjs-kt"
private const val UsenetEngineUrl = "https://github.com/NuvioMedia/nuvio-usenet-engine"

private sealed interface LicenseLogo {
    data class Drawable(@param:DrawableRes val resId: Int) : LicenseLogo
    data class Raw(@param:RawRes val resId: Int) : LicenseLogo
    data class Url(val url: String) : LicenseLogo
}

private data class LicenseAttributionItem(
    val title: String,
    val body: String,
    val url: String,
    val logo: LicenseLogo? = null,
    val offlineAssetPath: String? = null
)

@Composable
fun LicensesAttributionsScreen(
    onBackPress: () -> Unit
) {
    var activeOfflineItem by remember { mutableStateOf<LicenseAttributionItem?>(null) }

    BackHandler {
        if (activeOfflineItem != null) {
            activeOfflineItem = null
        } else {
            onBackPress()
        }
    }

    val firstFocusRequester = remember { FocusRequester() }
    LaunchedEffect(activeOfflineItem) {
        if (activeOfflineItem == null) {
            runCatching { firstFocusRequester.requestFocus() }
        }
    }

    activeOfflineItem?.let { item ->
        OfflineLicenseViewer(
            item = item,
            onClose = { activeOfflineItem = null }
        )
        return
    }

    if (LocalSettingsPane.current != null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LicensesAttributionsBrandPanel(Modifier.fillMaxWidth())
            LicensesAttributionsDetailsPanel(
                firstFocusRequester = firstFocusRequester,
                onOpenOfflineLicense = { activeOfflineItem = it },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NuvioTheme.spacing.xxxl, vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp)
    ) {
        LicensesAttributionsBrandPanel(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
        )

        LicensesAttributionsDetailsPanel(
            firstFocusRequester = firstFocusRequester,
            onOpenOfflineLicense = { activeOfflineItem = it },
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun OfflineLicenseViewer(
    item: LicenseAttributionItem,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val closeFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val licenseText = remember(item.offlineAssetPath) {
        val path = item.offlineAssetPath ?: return@remember ""
        runCatching {
            context.assets.open(path).bufferedReader().use { it.readText() }
        }.getOrElse {
            "Unable to load offline license file ($path)."
        }
    }

    LaunchedEffect(Unit) {
        runCatching { closeFocusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NuvioTheme.spacing.xxxl, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onClose,
                modifier = Modifier.focusRequester(closeFocusRequester),
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundElevated,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.action_back))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.offlineAssetPath.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextSecondary
                )
            }

            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                    }
                },
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundElevated,
                    contentColor = NuvioTheme.colors.TextPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "URL")
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .background(NuvioTheme.colors.BackgroundElevated.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Text(
                    text = licenseText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = NuvioTheme.colors.TextPrimary
                )
            }
            SettingsVerticalScrollIndicators(state = scrollState)
        }
    }
}

@Composable
private fun LicensesAttributionsBrandPanel(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.licenses_attributions_title),
            style = if (LocalSettingsPane.current != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
        Text(
            text = stringResource(R.string.licenses_attributions_subtitle),
            style = if (LocalSettingsPane.current != null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextSecondary
        )
        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
        Text(
            text = "Nuvio Glass is an unofficial, independent community fork (GNU GPL-3.0). Not affiliated with Apple Inc., Netflix Inc., Google LLC, NuvioMedia, or Nuvio One.",
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextTertiary
        )
    }
}

@Composable
private fun LicensesAttributionsDetailsPanel(
    firstFocusRequester: FocusRequester,
    onOpenOfflineLicense: (LicenseAttributionItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .background(NuvioTheme.colors.BackgroundElevated.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .padding(20.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                AttributionSection(
                    title = stringResource(R.string.licenses_attributions_section_app)
                ) {
                    derivationChainItems().forEachIndexed { index, item ->
                        AttributionDetailRow(
                            item = item,
                            onOpenOfflineLicense = onOpenOfflineLicense,
                            modifier = if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier
                        )
                    }
                }

                AttributionSection(
                    title = stringResource(R.string.licenses_attributions_section_ui)
                ) {
                    uiAndFontAttributionItems().forEach { item ->
                        AttributionDetailRow(
                            item = item,
                            onOpenOfflineLicense = onOpenOfflineLicense
                        )
                    }
                }

                AttributionSection(
                    title = stringResource(R.string.licenses_attributions_section_data)
                ) {
                    dataAttributionItems().forEach { item ->
                        AttributionDetailRow(
                            item = item,
                            onOpenOfflineLicense = onOpenOfflineLicense
                        )
                    }
                }

                AttributionSection(
                    title = stringResource(R.string.licenses_attributions_section_playback)
                ) {
                    playbackLicenseItems().forEach { item ->
                        AttributionDetailRow(
                            item = item,
                            onOpenOfflineLicense = onOpenOfflineLicense
                        )
                    }
                }

                AttributionSection(
                    title = "OFFLINE LICENSE TEXTS"
                ) {
                    offlineLicenseTextItems().forEach { item ->
                        AttributionDetailRow(
                            item = item,
                            onOpenOfflineLicense = onOpenOfflineLicense
                        )
                    }
                }
            }
            SettingsVerticalScrollIndicators(state = scrollState)
        }
    }
}

@Composable
private fun AttributionSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextSecondary,
            fontWeight = FontWeight.Bold
        )
        content()
    }
}

@Composable
private fun AttributionDetailRow(
    item: LicenseAttributionItem,
    onOpenOfflineLicense: (LicenseAttributionItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Card(
        onClick = {
            if (item.offlineAssetPath != null) {
                onOpenOfflineLicense(item)
            } else {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                }
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp),
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Background,
            focusedContainerColor = NuvioTheme.colors.Background
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(SettingsSecondaryCardRadius)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            item.logo?.let { logo ->
                AttributionLogo(logo = logo)
                Spacer(modifier = Modifier.width(14.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NuvioTheme.colors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary
                )
                Text(
                    text = if (item.offlineAssetPath != null) "${item.url}  •  Offline license available" else item.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
            Icon(
                imageVector = if (item.offlineAssetPath != null) Icons.Default.Description else Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = NuvioTheme.colors.TextTertiary,
                modifier = Modifier
                    .padding(top = NuvioTheme.spacing.xxs)
                    .size(18.dp)
            )
        }
    }
}

@Composable
private fun AttributionLogo(
    logo: LicenseLogo
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(NuvioTheme.radii.md))
            .background(Color(0xFF24272E)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = when (logo) {
                is LicenseLogo.Drawable -> painterResource(id = logo.resId)
                is LicenseLogo.Raw -> rememberRawSvgPainter(rawIconRes = logo.resId, targetSize = NuvioTheme.spacing.xxxl)
                is LicenseLogo.Url -> rememberUrlSvgPainter(url = logo.url)
            },
            contentDescription = null,
            modifier = Modifier.size(38.dp),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun rememberUrlSvgPainter(url: String): Painter {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { NuvioTheme.spacing.xxxl.roundToPx() }
    val request = remember(url, context, sizePx) {
        ImageRequest.Builder(context)
            .data(url)
            .size(sizePx)
            .crossfade(false)
            .build()
    }
    return rememberAsyncImagePainter(model = request)
}

@Composable
private fun derivationChainItems() = listOf(
    LicenseAttributionItem(
        title = "Nuvio Glass (edrcole)",
        body = "Unofficial, independent community fork adding Liquid Glass UI, Custom Pages, and TV optimizations. Licensed under GNU GPL-3.0.",
        url = NuvioGlassRepositoryUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = "Nuvio One (zoga2o3-ops & contributors)",
        body = "Upstream fork integrating OneTube, Music, VPN, and Franchise Road Maps. Licensed under GNU GPL-3.0.",
        url = NuvioOneRepositoryUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = "NuvioPlusIPTV (homelessbrian & contributors)",
        body = "Upstream fork contributing Live TV EPG, Sports hub, Calendar, DVR, and On Demand. Licensed under GNU GPL-3.0.",
        url = NuvioPlusIptvRepositoryUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_nuvio_title),
        body = stringResource(R.string.licenses_attributions_nuvio_body),
        url = NuvioRepositoryUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = "Jellyfin Doomsday (tjklint)",
        body = "Franchise Road Maps concept, pack structure, and emblem attributions. Licensed under GNU GPL-3.0.",
        url = JellyfinDoomsdayUrl,
        offlineAssetPath = "licenses/franchise_roadmaps_NOTICE.md"
    )
)

@Composable
private fun uiAndFontAttributionItems() = listOf(
    LicenseAttributionItem(
        title = "AndroidLiquidGlass / Backdrop 1.0.6 (Kyant0)",
        body = "Used for AGSL glass refraction and backdrop effects. Licensed under the Apache License, Version 2.0.",
        url = AndroidLiquidGlassUrl,
        offlineAssetPath = "licenses/Apache-2.0.txt"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_haze_title),
        body = stringResource(R.string.licenses_attributions_haze_body),
        url = HazeLicenseUrl,
        offlineAssetPath = "licenses/Apache-2.0.txt"
    ),
    LicenseAttributionItem(
        title = "Game-icons.net Emblems (Delapouite, Lorc, Skoll)",
        body = "Franchise emblem icons converted from SVG to WebP. Licensed under CC BY 3.0.",
        url = GameIconsUrl,
        offlineAssetPath = "licenses/franchise_emblems_CREDITS.md"
    ),
    LicenseAttributionItem(
        title = "Big Shoulders Display & UI Fonts",
        body = "Includes Big Shoulders Display (Xotypeco), Schibsted Grotesk, Inter, DM Sans, Sora (SIL OFL 1.1), and Open Sans (Apache-2.0).",
        url = BigShouldersUrl,
        offlineAssetPath = "licenses/OFL-1.1.txt"
    )
)

@Composable
private fun dataAttributionItems() = listOf(
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_tmdb_title),
        body = stringResource(R.string.licenses_attributions_tmdb_body),
        url = TmdbUrl,
        logo = LicenseLogo.Drawable(R.drawable.rating_tmdb)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_trakt_title),
        body = stringResource(R.string.licenses_attributions_trakt_body),
        url = TraktUrl,
        logo = LicenseLogo.Raw(R.raw.trakt_tv_favicon)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_simkl_title),
        body = stringResource(R.string.licenses_attributions_simkl_body),
        url = SimklUrl,
        logo = LicenseLogo.Raw(R.raw.simkl_tv_glyph)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_premiumize_title),
        body = stringResource(R.string.licenses_attributions_premiumize_body),
        url = PremiumizeUrl,
        logo = LicenseLogo.Url(PremiumizeCloudLibraryPosterUrl)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_torbox_title),
        body = stringResource(R.string.licenses_attributions_torbox_body),
        url = TorboxUrl,
        logo = cloudLibraryDisplayArtworkUrl(TorboxCloudLibraryPosterUrl)?.let(LicenseLogo::Url)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_mdblist_title),
        body = stringResource(R.string.licenses_attributions_mdblist_body),
        url = MdbListUrl,
        logo = LicenseLogo.Raw(R.raw.mdblist_logo)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_introdb_title),
        body = stringResource(R.string.licenses_attributions_introdb_body),
        url = IntroDbUrl,
        logo = LicenseLogo.Drawable(R.drawable.introdb_favicon)
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_smarttube_title),
        body = stringResource(R.string.licenses_attributions_smarttube_body),
        url = SmartTubeUrl,
        offlineAssetPath = "licenses/MIT.txt"
    ),
    LicenseAttributionItem(
        title = "BitChord (Kushagra Singh)",
        body = "Music catalog client and UI design inspiration. Licensed under GNU GPL-3.0.",
        url = BitChordUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_sponsorblock_title),
        body = stringResource(R.string.licenses_attributions_sponsorblock_body),
        url = SponsorBlockUrl
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_dearrow_title),
        body = stringResource(R.string.licenses_attributions_dearrow_body),
        url = DeArrowUrl
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_imdb_title),
        body = stringResource(R.string.licenses_attributions_imdb_body),
        url = ImdbDatasetsUrl
    )
)

@Composable
private fun playbackLicenseItems() = listOf(
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_seekr_title),
        body = stringResource(R.string.licenses_attributions_seekr_body),
        url = "https://github.com/AKhalil609/seekr-android-sdk"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_exoplayer_title),
        body = stringResource(R.string.licenses_attributions_exoplayer_body),
        url = ApacheLicenseUrl,
        offlineAssetPath = "licenses/Apache-2.0.txt"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_libmpv_title),
        body = stringResource(R.string.licenses_attributions_libmpv_body),
        url = LibMpvAndroidUrl,
        offlineAssetPath = "licenses/MIT.txt"
    ),
    LicenseAttributionItem(
        title = "FFmpeg, nuvio-libass, libdovi, nextlib-mediainfo, quickjs-kt & libVLC",
        body = "Native playback, subtitle, metadata, and JS runtime components retain their upstream LGPL-2.1+, GPL-3.0, ISC, MIT, and Apache-2.0 licenses.",
        url = FfmpegUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = "WireGuard & OpenVPN (2.7.9 / 3 Core)",
        body = "Playback VPN engines: WireGuard (MIT), OpenVPN 3 Core (AGPL-3.0), and OpenVPN 2 (GPL-2.0 with linking exceptions).",
        url = OpenVpnUrl,
        offlineAssetPath = "licenses/GPL-2.0.txt"
    ),
    LicenseAttributionItem(
        title = "nuvio-usenet-engine & Comskip (DVR)",
        body = "Usenet and DVR commercial-detection engines. Licensed under GNU GPL-3.0.",
        url = UsenetEngineUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = "Anime4K & AutoEq / Spinorama",
        body = "GLSL upscaling shaders (MIT) and headphone EQ presets (MIT / GPL-3.0).",
        url = LibAssUrl,
        offlineAssetPath = "licenses/anime4k_NOTICE.md"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_audio_sync_title),
        body = stringResource(R.string.licenses_attributions_audio_sync_body),
        url = SherpaOnnxUrl,
        offlineAssetPath = "licenses/audio_sync_NOTICE.md"
    ),
    LicenseAttributionItem(
        title = stringResource(R.string.licenses_attributions_equalizer_sample_title),
        body = stringResource(R.string.licenses_attributions_equalizer_sample_body),
        url = "https://mango.blender.org",
        offlineAssetPath = "licenses/CC-BY-3.0.txt"
    )
)

private fun offlineLicenseTextItems() = listOf(
    LicenseAttributionItem(
        title = "GNU General Public License v3.0 (GPL-3.0)",
        body = "Full license text for Nuvio Glass, Nuvio One, NuvioPlusIPTV, NuvioTV, and GPL-3.0 components.",
        url = Gpl3LicenseUrl,
        offlineAssetPath = "licenses/GPL-3.0.txt"
    ),
    LicenseAttributionItem(
        title = "GNU General Public License v2.0 (GPL-2.0)",
        body = "Full license text for OpenVPN 2 and GPL-2.0 components.",
        url = Gpl2LicenseUrl,
        offlineAssetPath = "licenses/GPL-2.0.txt"
    ),
    LicenseAttributionItem(
        title = "Apache License 2.0",
        body = "Full license text for AndroidLiquidGlass, Haze, Media3/ExoPlayer, and sherpa-onnx.",
        url = ApacheLicenseUrl,
        offlineAssetPath = "licenses/Apache-2.0.txt"
    ),
    LicenseAttributionItem(
        title = "MIT License",
        body = "Full license text for MediaServiceCore, WireGuard Go, Silero VAD, and Anime4K.",
        url = MitLicenseUrl,
        offlineAssetPath = "licenses/MIT.txt"
    ),
    LicenseAttributionItem(
        title = "SIL Open Font License 1.1 (OFL-1.1)",
        body = "Full license text for Big Shoulders Display, Schibsted Grotesk, and OFL fonts.",
        url = OflLicenseUrl,
        offlineAssetPath = "licenses/OFL-1.1.txt"
    ),
    LicenseAttributionItem(
        title = "Creative Commons Attribution 3.0 (CC BY 3.0)",
        body = "Full legal code for Game-icons.net emblems and Tears of Steel sample.",
        url = CcBy3Url,
        offlineAssetPath = "licenses/CC-BY-3.0.txt"
    )
)
