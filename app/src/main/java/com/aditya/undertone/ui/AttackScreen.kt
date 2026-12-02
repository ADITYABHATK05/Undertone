package com.aditya.undertone.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aditya.undertone.attack.AttackType
import com.aditya.undertone.attack.RecoveryResult
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttackScreen(vm: AttackViewModel = viewModel()) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.onImagePicked(uri)
    }
    val pickPng = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.SingleMimeType("image/png")))
    }

    ScreenColumn {
        // Step 1: the stego PNG, same hero and "Change" pill placement as Reveal.
        ImageHero(
            uri = vm.imageUri,
            emptyTitle = "Choose a stego PNG",
            emptyHint = "Pick a PNG saved by the Hide tab, then attack it and try to recover the message.",
            changeLabel = "Change PNG",
            onClick = pickPng,
            maxHeight = 220.dp,
        )

        // Steps 2 and 3: which attack, and how strong.
        GlassSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SectionLabel("Attack")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AttackType.entries.forEach { type -> OptionChip(type.label, vm.attack == type) { vm.attack = type } }
                }
                HorizontalDivider(thickness = Dp.Hairline, color = Color.White.copy(alpha = 0.14f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Intensity", Modifier.weight(1f))
                    Text(
                        "${(vm.intensity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = vm.intensity,
                    onValueChange = { vm.intensity = (it * 100).roundToInt() / 100f },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.14f),
                    ),
                    modifier = Modifier.semantics { contentDescription = "Attack intensity" },
                )
                Text(
                    vm.attack.describe(vm.intensity.toDouble()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Step 4: passphrase and go.
        GlassSurface(Modifier.fillMaxWidth()) {
            PassphraseField(vm.passphrase) { vm.passphrase = it }
        }
        PrimaryActionButton(
            text = "Apply attack",
            loading = vm.status is Status.Working,
            enabled = vm.canApply,
            onClick = vm::apply,
        )

        var lastResult by remember { mutableStateOf<AttackUiResult?>(null) }
        vm.result?.let { lastResult = it }
        AnimatedVisibility(
            visible = vm.result != null,
            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), initialScale = 0.92f) +
                expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut() + shrinkVertically(),
        ) {
            lastResult?.let { ResultCard(it) }
        }
    }
}

@Composable
private fun ResultCard(r: AttackUiResult) {
    GlassSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SectionLabel("${r.attackLabel} · ${r.parameter}")
            Image(
                bitmap = r.preview,
                contentDescription = "Attacked image",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(16.dp)),
            )
            MetricRow("PSNR", psnrText(r.psnr))
            MetricRow("Size after attack", "${r.width}×${r.height} px")
            HorizontalDivider(thickness = Dp.Hairline, color = Color.White.copy(alpha = 0.14f))
            RecoveryPanel(r.recovery)
            Text(
                "Undertone uses no error correction yet, so most attacks are expected to break recovery.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun psnrText(psnr: Double?): String = when {
    psnr == null -> "n/a (image size changed)"
    psnr.isInfinite() -> "∞ dB (identical)"
    else -> String.format(Locale.US, "%.2f dB", psnr)
}

/** Success or failure in the same tones as the status toasts: gold for recovered, rose for not recoverable. */
@Composable
private fun RecoveryPanel(recovery: RecoveryResult) {
    val ok = recovery is RecoveryResult.Recovered
    val tone = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    GlassSurface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        fill = tone.copy(alpha = 0.14f),
        backdrop = null,
    ) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error, contentDescription = null, tint = tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (ok) "Recovered" else "Not recoverable",
                    style = MaterialTheme.typography.titleMedium,
                    color = tone,
                )
                when (recovery) {
                    is RecoveryResult.Recovered -> {
                        SelectionContainer {
                            Text(recovery.message, style = MaterialTheme.typography.bodyLarge)
                        }
                        Text(
                            "Detected mode: ${recovery.mode.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // The exact wording Reveal uses for the same failure.
                    is RecoveryResult.NotRecoverable -> Text(
                        recovery.cause.toRevealMessage(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
