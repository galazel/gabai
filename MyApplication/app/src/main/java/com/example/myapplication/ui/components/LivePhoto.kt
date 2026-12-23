package com.example.myapplication.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import com.example.myapplication.ui.tr

/**
 * A photo with the moments around it. It plays once when it has loaded, and again for as long as
 * it is held; otherwise it shows [still].
 */
@Composable
fun LivePhoto(frames: List<String>, frameMs: Int, still: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pictures by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var held by remember { mutableStateOf(false) }
    var plays by remember { mutableIntStateOf(0) }       // each new value plays it once
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(frames) {
        pictures = coroutineScope {
            frames.map { url ->
                async {
                    val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(1080).build()
                    context.imageLoader.execute(request).drawable?.toBitmap()?.asImageBitmap()
                }
            }.awaitAll().filterNotNull()
        }
        plays++
    }
    LaunchedEffect(plays, held, pictures) {
        try {
            if (pictures.size > 1 && plays > 0) {
                do {
                    for (picture in pictures) {
                        shown = picture
                        delay(frameMs.toLong())
                    }
                } while (held)
            }
        } finally {
            shown = null
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .clip(MaterialTheme.shapes.small)
            .semantics {
                contentDescription = tr("Live photo from the glasses")
                onClick(label = tr("Play")) { plays++; true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    held = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        held = false
                    }
                })
            }
    ) {
        SubcomposeAsyncImage(
            model = still,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            loading = { MediaPlaceholder(tr("Loading photo…")) },
            error = { MediaPlaceholder(tr("Photo unavailable"), icon = Icons.Default.ImageNotSupported) },
            modifier = Modifier.fillMaxSize()
        )
        shown?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Row(
            Modifier
                .padding(10.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.MotionPhotosOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(tr("LIVE · hold to play"), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}
