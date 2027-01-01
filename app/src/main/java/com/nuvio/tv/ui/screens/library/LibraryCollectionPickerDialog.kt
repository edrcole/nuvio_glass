@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.library

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.data.local.LibraryCollectionsStore
import com.nuvio.tv.ui.components.LiquidGlassPillButton
import com.nuvio.tv.ui.components.LocalLiquidGlassButtonsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassHazeState
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioDialogActionButton
import com.nuvio.tv.ui.components.appleLiquidGlassSurface
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
fun LibraryCollectionPickerDialog(
    profileId: Int,
    itemType: String,
    itemId: String,
    itemTitle: String,
    isInLibrary: Boolean,
    onEnsureSavedInLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val itemKey = remember(itemType, itemId) { LibraryCollectionsStore.itemKey(itemType, itemId) }
    LaunchedEffect(profileId) {
        LibraryCollectionsStore.ensureLoaded(context, profileId)
    }
    val collections by LibraryCollectionsStore.collections.collectAsState()
    var newName by remember { mutableStateOf("") }
    var inputFocused by remember { mutableStateOf(false) }
    val firstFocusRequester = remember { FocusRequester() }
    val liquidGlassEnabled = LocalLiquidGlassButtonsEnabled.current
    val hazeState = LocalLiquidGlassHazeState.current

    LaunchedEffect(Unit) {
        runCatching { firstFocusRequester.requestFocus() }
    }

    val createAndAssign: () -> Unit = {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            if (!isInLibrary) onEnsureSavedInLibrary()
            LibraryCollectionsStore.createCollection(context, profileId, trimmed, itemKey)
            newName = ""
            keyboardController?.hide()
        }
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = "Salva in una raccolta",
        subtitle = "$itemTitle • Sempre presente anche in Generale",
        width = 500.dp,
        suppressFirstKeyUp = false
    ) {
        // Create new collection row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val fieldShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .then(
                        if (liquidGlassEnabled) {
                            Modifier.appleLiquidGlassSurface(
                                shape = fieldShape,
                                hazeState = hazeState,
                                blurEnabled = hazeState != null,
                                tintAlpha = if (inputFocused) 0.44f else 0.28f,
                                isHighlighted = inputFocused
                            )
                        } else {
                            Modifier
                                .background(NuvioTheme.colors.BackgroundCard, fieldShape)
                                .border(
                                    width = if (inputFocused) 2.dp else 1.dp,
                                    color = if (inputFocused) NuvioTheme.colors.FocusRing else NuvioTheme.colors.Border,
                                    shape = fieldShape
                                )
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        keyboardController?.show()
                        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { createAndAssign() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocusRequester)
                        .onFocusChanged { inputFocused = it.isFocused },
                    decorationBox = { inner ->
                        if (newName.isEmpty()) {
                            Text(
                                text = "Nuova raccolta (es. Preferiti, Da vedere...)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                )
            }

            if (liquidGlassEnabled) {
                LiquidGlassPillButton(
                    label = "Crea",
                    icon = Icons.Default.Add,
                    onClick = createAndAssign,
                    height = 44.dp
                )
            } else {
                NuvioDialogActionButton(
                    onClick = createAndAssign,
                    modifier = Modifier.height(44.dp)
                ) {
                    Text("Crea")
                }
            }
        }

        if (collections.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                collections.forEach { col ->
                    val selected = itemKey in col.itemKeys
                    NuvioDialogActionButton(
                        onClick = {
                            if (!isInLibrary && !selected) {
                                onEnsureSavedInLibrary()
                            }
                            LibraryCollectionsStore.toggleItem(context, profileId, col.id, itemKey)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderSpecial,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${col.name} (${col.itemKeys.size})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        NuvioDialogActionButton(onClick = onDismiss) {
            Text("Chiudi")
        }
    }
}
