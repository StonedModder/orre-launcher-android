package dev.stonedmodder.colosseum.ui.main.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.ui.main.discFacts
import dev.stonedmodder.colosseum.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes the disc banner off the main thread; null until it lands, or when it cannot be read. */
@Composable
private fun rememberBanner(path: String?): Bitmap? {
    val state by produceState<Bitmap?>(initialValue = null, path) {
        value = if (path.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
        }
    }
    return state
}

@Composable
private fun BannerArt(path: String?, modifier: Modifier = Modifier) {
    val bitmap = rememberBanner(path)
    Box(
        modifier
            .fillMaxWidth()
            .height(Dimens.bannerHeight)
            .clip(RoundedCornerShape(topStart = Dimens.cardCorner, topEnd = Dimens.cardCorner))
            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), MaterialTheme.colorScheme.surfaceVariant)))
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "The disc's banner art",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Filled.Album,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center).size(56.dp)
            )
        }
    }
}

/**
 * The disc the app is holding: art, title, the facts that identify it, and the ways to change it.
 *
 * The fact block is the validation surface — game id, revision, title, size, format and file — so
 * an accepted disc is described with exactly the fields a refused one is (see
 * `RejectedDiscCard`), and a support question ("which revision?") has an answer on screen.
 *
 * [onChooseAnother] is the escape hatch for an unsupported image; [onCopyDisc] is null when the
 * Play screen's own state card owns the copy action, which it does in [dev.stonedmodder.colosseum.ui.main.PlayStage.DISC_READY].
 */
@Composable
fun DiscCard(
    disc: DiscInfo,
    onChooseAnother: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier = Modifier,
    /** The verified copy in app storage, or null when the disc has not been copied yet. */
    staged: StagedDisc? = null,
    onCopyDisc: (() -> Unit)? = null,
    onRemoveCopy: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            BannerArt(disc.bannerPath)
            Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        disc.title ?: disc.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    StatusChip(if (disc.supported) "Ready" else "Not supported", if (disc.supported) ChipTone.GOOD else ChipTone.BAD)
                }
                DiscFactsBlock(discFacts(disc))
                if (disc.checkedAt > 0L) {
                    SmallText("Checked ${formatTimestamp(disc.checkedAt)}")
                }
                // The port opens a path, not a content URI: staged or not is the difference between
                // a disc that can start and one that can only be looked at.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(
                        if (staged != null) "Copied into the app" else "Not copied",
                        if (staged != null) ChipTone.GOOD else ChipTone.NEUTRAL
                    )
                    if (staged != null) {
                        Text(
                            "${formatBytes(staged.bytes)} · ${formatTimestamp(staged.verifiedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (staged != null) {
                    SmallText(staged.path)
                } else if (disc.supported) {
                    SmallText(
                        "The native port opens the disc as a file, so the app has to copy it into its " +
                            "own storage before it can play. That copy is checked as it is made."
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onChooseAnother) { Text("Choose another file") }
                    if (staged == null && onCopyDisc != null && disc.supported) {
                        TextButton(onClick = onCopyDisc) { Text("Copy the disc") }
                    }
                    if (staged != null && onRemoveCopy != null) {
                        TextButton(onClick = onRemoveCopy) {
                            Text("Remove copy", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = onForget) {
                        Text("Forget disc", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/** Three steps from nothing to playing, matching what the app actually does. */
@Composable
fun HowItWorksStrip(modifier: Modifier = Modifier, narrow: Boolean = true) {
    Panel(modifier = modifier, tone = MaterialTheme.colorScheme.surfaceContainerHigh) {
        SectionLabel("How this works on Android")
        val steps = listOf(
            "Choose your disc" to "Pick the .iso or .gcm you made from your own disc. It is checked, not copied.",
            "Install HD textures" to "About 2 GB, downloaded once into this app. The native port reads them from that folder.",
            "Play" to "The launcher starts the native port that ships with this build."
        )
        if (narrow) {
            steps.forEachIndexed { index, step -> NumberedStep(index + 1, step.first, step.second) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                steps.forEachIndexed { index, step ->
                    Box(Modifier.weight(1f)) { NumberedStep(index + 1, step.first, step.second) }
                }
            }
        }
        SmallText("Nothing is built or patched on the phone. The port is a native library inside the app.")
    }
}

/** Failure card for a task (texture install, save restore). */
@Composable
fun TaskFailureCard(task: TaskState, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    if (task.phase != TaskPhase.FAILED) return
    MessageCard(
        icon = Icons.Filled.Error,
        title = task.title.ifBlank { "That did not finish" },
        body = task.error ?: task.detail.ifBlank { "The task stopped before it finished. The log has the last step it reached." },
        tone = ChipTone.BAD,
        modifier = modifier,
        actions = if (onRetry != null) {
            { TextButton(onClick = onRetry) { Text("Try again") } }
        } else {
            null
        }
    )
}
