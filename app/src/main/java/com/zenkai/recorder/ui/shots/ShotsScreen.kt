package com.zenkai.recorder.ui.shots

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.zenkai.recorder.ui.player.registerViewerAnchor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.R
import com.zenkai.recorder.media.Item
import com.zenkai.recorder.rec.CaptureService
import com.zenkai.recorder.rec.ProjectionActivity
import com.zenkai.recorder.rec.Rec
import com.zenkai.recorder.ui.Lib
import com.zenkai.recorder.ui.Thumb
import com.zenkai.recorder.ui.TopBar
import com.zenkai.recorder.ui.library.Actions
import com.zenkai.recorder.ui.library.DeleteDialog
import com.zenkai.recorder.ui.library.rememberDeleter
import com.zenkai.recorder.ui.videos.Empty

private val ShotTileShape = RoundedCornerShape(12.dp)

/** Screenshots in a grid of three, as in the original. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShotsScreen(
    onOpen: (Item) -> Unit,
    wide: Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600,
) {
    val ctx = LocalContext.current
    val shots by Lib.shots.collectAsState()
    val loaded by Lib.loaded.collectAsState()
    val picked = remember { mutableStateListOf<Uri>() }
    LaunchedEffect(shots) { picked.retainAll(shots.map { it.uri }.toSet()) }
    val choosing = picked.isNotEmpty()
    BackHandler(choosing) { picked.clear() }
    val delete = rememberDeleter { picked.clear() }
    var asking by remember { mutableStateOf<List<Item>?>(null) }

    Column(Modifier.fillMaxSize()) {
        if (choosing) {
            TopBar(stringResource(R.string.chosen, picked.size), nav = { IconButton(onClick = { picked.clear() }) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } }) {
                IconButton(onClick = { picked.clear(); picked.addAll(shots.map { it.uri }) }) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
                IconButton(onClick = { Actions.share(ctx, shots.filter { it.uri in picked }) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                IconButton(onClick = { asking = shots.filter { it.uri in picked } }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
            }
        } else TopBar(stringResource(R.string.screenshots)) {
            IconButton(onClick = {
                val s = Rec.state.value
                if (s.recording) CaptureService.send(ctx, CaptureService.ACTION_SHOT) else if (!s.busy) ProjectionActivity.start(ctx, CaptureService.MODE_SHOT)
            }) { Icon(Icons.Outlined.AddAPhoto, stringResource(R.string.screenshot)) }
        }
        val navBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        LaunchedEffect(shots, gridState) {
            androidx.compose.runtime.snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                .collect { lastIdx ->
                    if (shots.isNotEmpty()) {
                        val from = lastIdx.coerceIn(0, shots.size)
                        val to = (from + 12).coerceAtMost(shots.size)
                        if (from < to) com.zenkai.recorder.media.Thumbs.prefetch(ctx, shots.subList(from, to), this)
                    }
                }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (wide) 32.dp else navBottom + com.zenkai.recorder.ui.FloatingDockBottomClearance),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!loaded) item(key = "loading", contentType = "loading", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(top = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                }
            }
            else if (shots.isEmpty()) item(key = "empty", contentType = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Empty(Icons.Outlined.PhotoLibrary, stringResource(R.string.empty_shots), stringResource(R.string.empty_shots_hint))
            }
            items(shots, key = { it.uri.toString() }, contentType = { "shot" }) { item ->
                val on = item.uri in picked
                val hiddenForTransition = com.zenkai.recorder.ui.player.ViewerBoundsRegistry.activeUri == item.uri
                Box(
                    Modifier.animateItem(
                        fadeInSpec = androidx.compose.animation.core.tween(160),
                        placementSpec = null,
                        fadeOutSpec = androidx.compose.animation.core.tween(120),
                    ).fillMaxWidth().aspectRatio(0.6f)
                        .registerViewerAnchor(item.uri, 12.dp)
                        .graphicsLayer { alpha = if (hiddenForTransition) 0f else 1f }
                        .clip(ShotTileShape)
                        .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), ShotTileShape)
                        .combinedClickable(
                            onClick = { if (choosing) { if (on) picked.remove(item.uri) else picked.add(item.uri) } else onOpen(item) },
                            onLongClick = { if (on) picked.remove(item.uri) else picked.add(item.uri) },
                        ),
                ) {
                    Thumb(item, Modifier.fillMaxSize())
                    if (on) Box(Modifier.fillMaxSize().background(Color(0x55000000)), contentAlignment = Alignment.TopEnd) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.padding(6.dp).size(24.dp))
                    }
                }
            }
        }
    }
    asking?.let { list -> DeleteDialog(list.size, isVideo = false, onDismiss = { asking = null }) { delete(list) } }
}
