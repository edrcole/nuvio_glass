package com.nuvio.tv.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberRawSvgPainter

/** A service's own mark, or a plain icon for one that has none. */
internal class SettingsLogo(
    @param:RawRes val svg: Int? = null,
    @param:DrawableRes val drawable: Int? = null,
    val icon: ImageVector? = null
)

/** Every service takes the same room, whatever the shape of its mark. */
@Composable
internal fun SettingsLogoImage(logo: SettingsLogo, size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.26f)
    when {
        logo.svg != null -> Image(rememberRawSvgPainter(logo.svg, size), null, modifier.size(size).clip(shape), contentScale = ContentScale.Fit)
        logo.drawable != null -> Image(painterResource(logo.drawable), null, modifier.size(size).clip(shape), contentScale = ContentScale.Fit)
        logo.icon != null -> Box(modifier.size(size).background(ink(0.1f), shape), contentAlignment = Alignment.Center) {
            Icon(logo.icon, null, Modifier.size(size * 0.62f), tint = ink(0.82f))
        }
    }
}

@Composable
internal fun SettingsLogoHeading(title: String, logo: SettingsLogo) = Row(
    Modifier.padding(start = 6.dp, bottom = 9.dp),
    horizontalArrangement = Arrangement.spacedBy(9.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    SettingsLogoImage(logo, 24.dp)
    androidx.tv.material3.Text(title, color = NuvioTheme.colors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
}
