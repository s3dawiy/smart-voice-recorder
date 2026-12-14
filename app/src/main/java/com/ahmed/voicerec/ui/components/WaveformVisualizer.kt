package com.ahmed.voicerec.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ahmed.voicerec.ui.theme.ThemeEmerald
import com.ahmed.voicerec.ui.theme.ThemeRed
import com.ahmed.voicerec.ui.theme.ThemeTextMuted
import kotlin.math.sin

/**
 * طيف صوتي متطور مكوّن من 32 عموداً متحركاً يتفاعل مع سعة الصوت الملتقطة.
 * يعطي طابعاً مماثلاً لمسجل Google Pixel و Nothing OS.
 */
@Composable
fun LiveAudioVisualizer(
    isRecording: Boolean,
    isPaused: Boolean,
    audioLevel: Float, // 0f .. 1f
    modifier: Modifier = Modifier,
    barCount: Int = 30,
    maxHeight: Dp = 64.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveOscillation")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val activeColor = if (isPaused) ThemeAmberColor else ThemeEmerald
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(maxHeight),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val clampedLevel = audioLevel.coerceIn(0f, 1f)

            for (i in 0 until barCount) {
                // دالة جيبية متغيرة لكل عمود لإعطاء حركة عفوية واقعية
                val normalizedIdx = (i.toFloat() / barCount) * Math.PI.toFloat()
                val waveFactor = sin(normalizedIdx.toDouble() * 2 + phase).toFloat()
                val centerWeight = sin(normalizedIdx.toDouble()).toFloat() // تضخيم الأعمدة في المنتصف

                val targetFraction = when {
                    !isRecording -> 0.12f + (0.05f * sin((i * 0.5f + phase).toDouble())).toFloat()
                    isPaused -> 0.18f + 0.08f * centerWeight
                    else -> {
                        val dynamicPart = (clampedLevel * 0.75f * (0.4f + 0.6f * centerWeight)) +
                            (0.18f * (waveFactor * 0.5f + 0.5f) * (0.2f + clampedLevel))
                        dynamicPart.coerceIn(0.15f, 1.0f)
                    }
                }

                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .fillMaxHeight(fraction = targetFraction.coerceIn(0.08f, 1.0f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isRecording) activeColor else inactiveColor)
                )
            }
        }
    }
}

private val ThemeAmberColor = Color(0xFFF59E0B)

/**
 * شريط تتبع صوتي متدرج للمشغل (Waveform Scrubber)
 */
@Composable
fun AudioScrubberWave(
    progress: Float, // 0f .. 1f
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    barCount: Int = 40,
    height: Dp = 38.dp,
    activeColor: Color = ThemeEmerald,
    inactiveColor: Color = MaterialTheme.colorScheme.outlineVariant
) {
    // مصفوفة ارتفاعات ثابتة متناسقة تبدو كأثر صوت حقيقي
    val staticPattern = remember {
        List(barCount) { idx ->
            val angle = (idx.toFloat() / barCount) * Math.PI * 3
            val h = 0.25f + 0.5f * kotlin.math.abs(sin(angle)).toFloat() + 0.2f * sin(angle * 0.4).toFloat()
            h.coerceIn(0.2f, 0.95f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                    onSeek(ratio)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            staticPattern.forEachIndexed { idx, heightFraction ->
                val barProgress = idx.toFloat() / barCount
                val isPlayed = barProgress <= progress

                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight(fraction = heightFraction)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isPlayed) activeColor else inactiveColor)
                )
            }
        }
    }
}

