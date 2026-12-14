package com.dimowner.audiorecorder.v2.app.home

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dimowner.audiorecorder.R
import com.dimowner.audiorecorder.v2.data.model.CopyRename
import timber.log.Timber

/**
 * Asks the user which copies in the picked folder to rename to their recording's name.
 * Each suggestion shows both names with the part that differs marked, and a button to listen
 * to the copy. Sure suggestions start checked; ones where only the size matches start unchecked.
 */
@Composable
fun CopyRenameDialog(
    renames: List<CopyRename>,
    onApply: (approved: List<CopyRename>, declined: List<CopyRename>) -> Unit,
    onPostpone: () -> Unit,
) {
    var checked by remember(renames) {
        mutableStateOf(renames.filter { it.isSure }.map { it.key }.toSet())
    }
    var playingUri by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    DisposableEffect(playingUri) {
        val uri = playingUri
        val player = if (uri != null) {
            try {
                MediaPlayer().apply {
                    setDataSource(context, Uri.parse(uri))
                    setOnPreparedListener { it.start() }
                    setOnCompletionListener { playingUri = null }
                    setOnErrorListener { _, _, _ -> playingUri = null; true }
                    prepareAsync()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to play a copy in the picked folder")
                playingUri = null
                null
            }
        } else {
            null
        }
        onDispose { player?.release() }
    }

    AlertDialog(
        title = { Text(text = stringResource(id = R.string.copy_rename_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(id = R.string.copy_rename_message),
                    fontSize = 14.sp,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                    items(renames, key = { it.key }) { rename ->
                        HorizontalDivider()
                        CopyRenameRow(
                            rename = rename,
                            isChecked = rename.key in checked,
                            isPlaying = playingUri == rename.copyUri,
                            onCheckedChange = { isChecked ->
                                checked = if (isChecked) checked + rename.key else checked - rename.key
                            },
                            onPlayClick = {
                                playingUri = if (playingUri == rename.copyUri) null else rename.copyUri
                            },
                        )
                    }
                }
            }
        },
        onDismissRequest = {},
        confirmButton = {
            TextButton(onClick = {
                playingUri = null
                val (approved, declined) = renames.partition { it.key in checked }
                onApply(approved, declined)
            }) {
                Text(stringResource(id = R.string.copy_rename_apply, checked.size))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                playingUri = null
                onPostpone()
            }) {
                Text(stringResource(id = R.string.copy_rename_later))
            }
        },
    )
}

@Composable
private fun CopyRenameRow(
    rename: CopyRename,
    isChecked: Boolean,
    isPlaying: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onPlayClick: () -> Unit,
) {
    val (oldMarked, newMarked) = markDifference(
        rename.currentName, rename.newName, MaterialTheme.colorScheme.primary
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = isChecked, onCheckedChange = onCheckedChange)
        IconButton(onClick = onPlayClick) {
            Icon(
                painter = painterResource(id = if (isPlaying) R.drawable.ic_stop else R.drawable.ic_play),
                contentDescription = stringResource(id = R.string.copy_rename_listen),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            if (!rename.isSure) {
                Text(
                    text = stringResource(id = R.string.copy_rename_unsure),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(text = oldMarked, fontSize = 13.sp)
            Text(text = "→", fontSize = 13.sp)
            Text(text = newMarked, fontSize = 13.sp)
        }
    }
}

/**
 * Marks in both names the part between their common start and common end: struck through in
 * the old name, bold in the new one.
 */
internal fun markDifference(
    oldName: String,
    newName: String,
    color: Color,
): Pair<AnnotatedString, AnnotatedString> {
    val start = oldName.commonPrefixWith(newName).length
    val maxEnd = minOf(oldName.length, newName.length) - start
    val end = oldName.commonSuffixWith(newName).length.coerceAtMost(maxEnd)
    fun mark(name: String, style: SpanStyle) = buildAnnotatedString {
        append(name.substring(0, start))
        withStyle(style) { append(name.substring(start, name.length - end)) }
        append(name.substring(name.length - end))
    }
    return mark(oldName, SpanStyle(color = color, textDecoration = TextDecoration.LineThrough)) to
        mark(newName, SpanStyle(color = color, fontWeight = FontWeight.Bold))
}

@Preview(showBackground = true)
@Composable
fun CopyRenameDialogPreview() {
    CopyRenameDialog(
        renames = listOf(
            CopyRename("content://a", "2026-11-02 20.12.15.m4a", "2026-11-02 20.12.15 at home.m4a", true),
            CopyRename("content://b", "20261029-222000 park.m4a", "20261029-221500 park.m4a", false),
        ),
        onApply = { _, _ -> },
        onPostpone = {},
    )
}
