package com.aditya.undertone.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aditya.undertone.ui.theme.GoldWarn
import com.aditya.undertone.vault.StegoMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HideScreen(vm: HideViewModel = viewModel()) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.onImagePicked(uri)
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        vm.onSaveResult(uri)
    }
    LaunchedEffect(vm.saveRequested) {
        if (vm.saveRequested) {
            vm.onSaveLaunched()
            saver.launch("undertone.png")
        }
    }
    val pickImage = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val context = LocalContext.current
    val max = vm.maxMessageBytes
    val size = vm.imageSize
    val used = vm.textBytes
    val over = max != null && used > max

    ScreenColumn {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ImageHero(
                uri = vm.imageUri,
                emptyTitle = "Choose a cover image",
                emptyHint = "Any photo works. The result is always saved as a PNG.",
                changeLabel = "Change image",
                onClick = pickImage,
            ) {
                if (max != null) {
                    CapacityPill(used, max, Modifier.align(Alignment.BottomStart).padding(HeroInset))
                }
            }
            AnimatedVisibility(
                visible = size != null && max != null,
                enter = fadeIn() + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut() + shrinkVertically(),
            ) {
                if (size != null) {
                    Text(
                        "${size.first}×${size.second} px — room for about ${max ?: 0} bytes of text in ${vm.mode.label} mode.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }

        // How to hide: the capacity line, the pill and the byte counter all follow this choice.
        GlassSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionLabel("Mode")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StegoMode.entries.forEach { m -> OptionChip(m.label, vm.mode == m) { vm.mode = m } }
                }
                Text(
                    when (vm.mode) {
                        StegoMode.ROBUST -> "Survives JPEG, noise and light blur. Holds much less text."
                        StegoMode.MAX_CAPACITY -> "Holds the most text. Any compression, resizing or edit destroys the message."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        GlassSurface(Modifier.fillMaxWidth()) {
            Column {
                MessageField(vm.text, { vm.text = it }, isError = over)
                MessageCounter(used = used, max = max, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                HorizontalDivider(thickness = Dp.Hairline, color = Color.White.copy(alpha = 0.14f))
                PassphraseField(vm.passphrase) { vm.passphrase = it }
                Text(
                    "You'll need the same passphrase to reveal the message. It can't be recovered if forgotten.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                )
            }
        }

        PrimaryActionButton(
            text = "Hide & save as PNG",
            loading = vm.status is Status.Working,
            enabled = vm.canHide,
            onClick = vm::hide,
        )
        // After a successful save: send the saved PNG as a file (not as text, not as a recompressed photo).
        AnimatedVisibility(
            visible = vm.shareFile != null,
            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut() + shrinkVertically(),
        ) {
            SecondaryActionButton(text = "Share", icon = Icons.Filled.Share) { vm.share(context) }
        }
    }
}

@Composable
private fun MessageCounter(used: Int, max: Int?, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (max == null) {
            Text(
                "$used bytes — choose an image to see capacity",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val fraction = if (max <= 0) 1f else used.toFloat() / max
            val target = when {
                fraction > 1f -> MaterialTheme.colorScheme.error
                fraction >= 0.85f -> GoldWarn
                else -> MaterialTheme.colorScheme.primary
            }
            val color by animateColorAsState(target, label = "counterColor")
            val progress by animateFloatAsState(
                fraction.coerceIn(0f, 1f),
                spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow),
                label = "counterProgress",
            )
            Text(
                "$used / $max bytes" + if (fraction > 1f) " — too long for this image" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = if (fraction > 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(22.dp),
                strokeWidth = 3.dp,
                color = color,
                trackColor = Color.White.copy(alpha = 0.14f),
            )
        }
    }
}
