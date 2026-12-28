package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.screens.cast.personLifeLine
import com.nuvio.tv.ui.screens.detail.CastMemberItem
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizeEpisodeTitle

/** Directors, writers and cast for the title being played, once each, with their roles in the app's language. */
@Composable
internal fun rememberTitleInfoPeople(uiState: PlayerUiState): List<MetaCastMember> {
    val creator = stringResource(R.string.cast_role_creator)
    val director = stringResource(R.string.cast_role_director)
    val writer = stringResource(R.string.cast_role_writer)
    return remember(uiState.castMembers, uiState.titleInfoCrew, uiState.titleInfoTmdbCast, creator, director, writer) {
        fun localized(people: List<MetaCastMember>) = people.map { person ->
            when (person.character?.lowercase(java.util.Locale.ROOT)) {
                "creator" -> person.copy(character = creator)
                "director" -> person.copy(character = director)
                "writer" -> person.copy(character = writer)
                else -> person
            }
        }
        titleInfoPeople(
            cast = localized(uiState.castMembers),
            crew = localized(uiState.titleInfoCrew),
            tmdbCast = uiState.titleInfoTmdbCast
        )
    }
}

/**
 * Down from the player controls: what is playing and who is in it. Up or Back returns to the
 * controls, OK on a person opens them. The video keeps doing what it was doing.
 */
@Composable
internal fun TitleInfoOverlay(
    visible: Boolean,
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onOpenPerson: (MetaCastMember) -> Unit,
    modifier: Modifier = Modifier
) {
    PlayerOverlayScaffold(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        captureKeys = false,
        overlayTint = Color.Black.copy(alpha = 0.45f),
        scrimFromBottom = true,
        contentPadding = PaddingValues(top = 40.dp, bottom = 28.dp)
    ) {
        var lastPerson by remember { mutableIntStateOf(0) }
        val person = uiState.titleInfoPerson
        if (person != null) {
            PersonView(person)
        } else {
            TitleView(
                uiState = uiState,
                startAt = lastPerson,
                onFocusPerson = { lastPerson = it },
                onOpenPerson = onOpenPerson,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun TitleView(
    uiState: PlayerUiState,
    startAt: Int,
    onFocusPerson: (Int) -> Unit,
    onOpenPerson: (MetaCastMember) -> Unit,
    onDismiss: () -> Unit
) {
    val people = rememberTitleInfoPeople(uiState)
    val hasPeople = people.isNotEmpty()
    val panelFocus = remember { FocusRequester() }
    val cardFocus = remember { FocusRequester() }
    val target = startAt.coerceIn(0, (people.size - 1).coerceAtLeast(0))
    // Fixed while the row is up: moving along it must not move the focus target with it.
    val entry = remember(hasPeople) { target }
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = entry)
    LaunchedEffect(hasPeople) {
        if (!hasPeople || !cardFocus.requestFocusAfterFrames()) panelFocus.requestFocusAfterFrames(frames = 0)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                when (key.keyCode) {
                    // The way out is the way in: Up goes back to the controls.
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (key.action == KeyEvent.ACTION_DOWN) onDismiss()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> true
                    else -> false
                }
            }
            .focusRequester(panelFocus)
            .focusable(enabled = !hasPeople),
        verticalArrangement = Arrangement.Bottom
    ) {
        Column(modifier = Modifier.padding(horizontal = NuvioTheme.spacing.huge)) {
            TitleOrLogo(uiState)
            val context = LocalContext.current
            val episode = listOfNotNull(
                uiState.currentSeason?.let { season ->
                    uiState.currentEpisode?.let { stringResource(R.string.season_episode_format, season, it) }
                },
                uiState.currentEpisodeTitle?.takeIf { it.isNotBlank() }?.localizeEpisodeTitle(context)
            ).joinToString("  \u2022  ")
            if (episode.isNotBlank()) {
                Text(
                    text = episode,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = NuvioTheme.spacing.md)
                )
            }
            val facts = remember(uiState.titleInfoFacts, uiState.releaseYear) {
                uiState.titleInfoFacts.orElse(TitleInfoFacts(year = uiState.releaseYear?.takeIf { it.isNotBlank() })).line()
            }
            if (facts.isNotBlank()) {
                Text(
                    text = facts,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = NuvioTheme.spacing.sm)
                )
            }
            uiState.description?.takeIf { it.isNotBlank() }?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .padding(top = NuvioTheme.spacing.md)
                )
            }
        }
        if (hasPeople) {
            Text(
                text = stringResource(R.string.pause_cast_label),
                style = MaterialTheme.typography.titleSmall,
                color = NuvioTheme.colors.TextTertiary,
                modifier = Modifier.padding(start = NuvioTheme.spacing.huge, top = 20.dp)
            )
            LazyRow(
                state = rowState,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.huge, vertical = NuvioTheme.spacing.md)
            ) {
                itemsIndexed(people) { index, person ->
                    CastMemberItem(
                        member = person,
                        modifier = if (index == entry) Modifier.focusRequester(cardFocus) else Modifier,
                        itemWidth = 124.dp,
                        cardSize = 92.dp,
                        onFocused = { onFocusPerson(index) },
                        onClick = { onOpenPerson(person) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleOrLogo(uiState: PlayerUiState) {
    val title = uiState.contentName?.takeIf { it.isNotBlank() } ?: uiState.title
    val logo = uiState.logo
    var logoFailed by remember(logo) { mutableStateOf(false) }
    if (!logo.isNullOrBlank() && !logoFailed) {
        val context = LocalContext.current
        AsyncImage(
            model = remember(context, logo) {
                ImageRequest.Builder(context).data(logo).memoryCacheKey(logo).crossfade(true).build()
            },
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            modifier = Modifier.height(72.dp).widthIn(max = 360.dp),
            onError = { logoFailed = true }
        )
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PersonView(person: TitleInfoPerson) {
    val member = person.member
    val detail = person.detail
    val credits = remember(detail) { detail?.let { titleInfoCredits(it) }.orEmpty() }
    val panelFocus = remember { FocusRequester() }
    val firstCredit = remember { FocusRequester() }
    // The panel holds the focus until the titles arrive, so Back and the media keys keep working.
    LaunchedEffect(credits.isNotEmpty()) {
        if (credits.isEmpty() || !firstCredit.requestFocusAfterFrames()) panelFocus.requestFocusAfterFrames(frames = 0)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                    event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
            }
            .focusRequester(panelFocus)
            .focusable(enabled = credits.isEmpty()),
        verticalArrangement = Arrangement.Bottom
    ) {
        Row(modifier = Modifier.padding(horizontal = NuvioTheme.spacing.huge)) {
            val photo = detail?.profilePhoto ?: member.photo
            if (!photo.isNullOrBlank()) {
                PictureBox(photo, member.name, Modifier.size(width = 136.dp, height = 204.dp))
                Spacer(modifier = Modifier.width(28.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail?.name ?: member.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                member.character?.takeIf { it.isNotBlank() }?.let { role ->
                    Text(
                        text = role,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = NuvioTheme.spacing.xs)
                    )
                }
                val life = detail?.let { personLifeLine(it) }.orEmpty()
                if (life.isNotBlank()) {
                    Text(
                        text = life,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = NuvioTheme.spacing.sm)
                    )
                }
                detail?.biography?.takeIf { it.isNotBlank() }?.let { biography ->
                    Text(
                        text = biography,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = NuvioTheme.spacing.md)
                    )
                }
                if (!person.loading && detail == null && member.tmdbId != null) {
                    Text(
                        text = stringResource(R.string.cast_error_load_details_for, member.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = NuvioTheme.spacing.md)
                    )
                }
            }
        }
        if (credits.isNotEmpty()) {
            Text(
                text = stringResource(R.string.cast_detail_filmography),
                style = MaterialTheme.typography.titleSmall,
                color = NuvioTheme.colors.TextTertiary,
                modifier = Modifier.padding(start = NuvioTheme.spacing.huge, top = 20.dp)
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.huge, vertical = NuvioTheme.spacing.md)
            ) {
                itemsIndexed(credits) { index, credit ->
                    CreditCard(
                        credit = credit,
                        modifier = if (index == 0) Modifier.focusRequester(firstCredit) else Modifier
                    )
                }
            }
        }
    }
}

/** A title the person was in. For looking only: opening it would end what is playing. */
@Composable
private fun CreditCard(credit: MetaPreview, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Column(modifier = Modifier.width(92.dp)) {
        PictureBox(
            url = credit.poster,
            description = credit.name,
            modifier = modifier
                .size(width = 92.dp, height = 138.dp)
                .onFocusChanged { focused = it.isFocused }
                .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(2.dp), shape) else Modifier)
                .focusable()
        )
        Text(
            text = credit.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (focused) Color.White else Color.White.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = NuvioTheme.spacing.sm)
        )
        Text(
            text = credit.releaseInfo.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            maxLines = 1
        )
    }
}

@Composable
private fun PictureBox(url: String?, description: String, modifier: Modifier) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(NuvioTheme.radii.md))
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        AsyncImage(
            model = remember(context, url) {
                ImageRequest.Builder(context).data(url).crossfade(true).build()
            },
            contentDescription = description,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().fillMaxWidth()
        )
    }
}
