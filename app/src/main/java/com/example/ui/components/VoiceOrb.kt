package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.model.VoiceOrbState
import com.example.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VoiceOrb(
    orbState: VoiceOrbState,
    audioRms: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orbTransition")

    // Rotation angle
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    // Pulse scale
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    VoiceOrbState.LISTENING -> 800
                    VoiceOrbState.THINKING -> 600
                    VoiceOrbState.SPEAKING -> 1200
                    VoiceOrbState.EXECUTING_TOOL -> 500
                    VoiceOrbState.IDLE -> 2400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    // Extra dynamic scale from live mic audio
    val dynamicRmsScale = remember(audioRms, orbState) {
        if (orbState == VoiceOrbState.LISTENING) {
            1f + (audioRms * 0.25f)
        } else {
            1f
        }
    }

    val stateText = when (orbState) {
        VoiceOrbState.IDLE -> "Tap to speak with Arushi"
        VoiceOrbState.LISTENING -> "Listening... (Bolिये)"
        VoiceOrbState.THINKING -> "Thinking..."
        VoiceOrbState.SPEAKING -> "Speaking..."
        VoiceOrbState.EXECUTING_TOOL -> "Executing device action..."
    }

    val statusColor = when (orbState) {
        VoiceOrbState.IDLE -> VioletPrimaryLight
        VoiceOrbState.LISTENING -> SaffronAccent
        VoiceOrbState.THINKING -> Color(0xFF38BDF8)
        VoiceOrbState.SPEAKING -> EmeraldGreen
        VoiceOrbState.EXECUTING_TOOL -> Color(0xFFF43F5E)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(vertical = 16.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(190.dp)
                .scale(pulseScale * dynamicRmsScale)
                .testTag("voice_orb_button")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 90.dp),
                    onClick = onClick
                )
        ) {
            // Background ambient canvas rings
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.minDimension / 2.3f

                // Outer animated wave ripples
                val ringCount = 3
                for (i in 1..ringCount) {
                    val ringRadius = baseRadius + (i * 12f) + (if (orbState == VoiceOrbState.LISTENING) audioRms * 20f else 0f)
                    val alpha = (0.25f / i) * if (orbState == VoiceOrbState.IDLE) 0.5f else 1.0f
                    drawCircle(
                        color = statusColor.copy(alpha = alpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = 2.5f)
                    )
                }

                // Rotating particle orbits
                val particleCount = 6
                for (p in 0 until particleCount) {
                    val angleRad = Math.toRadians((rotationAngle + (p * 60.0)))
                    val orbitRadius = baseRadius * 0.95f
                    val px = center.x + (orbitRadius * cos(angleRad)).toFloat()
                    val py = center.y + (orbitRadius * sin(angleRad)).toFloat()
                    drawCircle(
                        color = SaffronGlow.copy(alpha = 0.8f),
                        radius = 3.5f,
                        center = Offset(px, py)
                    )
                }
            }

            // Core Glowing Orb Gradient
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(130.dp)
                    .shadow(elevation = 16.dp, shape = CircleShape, spotColor = statusColor)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = when (orbState) {
                                VoiceOrbState.LISTENING -> listOf(
                                    SaffronGlow,
                                    SaffronAccent,
                                    VioletDark,
                                    DarkBackground
                                )
                                VoiceOrbState.THINKING -> listOf(
                                    Color(0xFF38BDF8),
                                    VioletPrimaryLight,
                                    VioletDark,
                                    DarkBackground
                                )
                                VoiceOrbState.SPEAKING -> listOf(
                                    EmeraldGreen,
                                    VioletPrimaryLight,
                                    VioletDark,
                                    DarkBackground
                                )
                                VoiceOrbState.EXECUTING_TOOL -> listOf(
                                    Color(0xFFFB7185),
                                    Color(0xFFE11D48),
                                    VioletDark,
                                    DarkBackground
                                )
                                VoiceOrbState.IDLE -> listOf(
                                    VioletPrimaryLight,
                                    VioletPrimary,
                                    VioletDark,
                                    DarkBackground
                                )
                            }
                        )
                    )
            ) {
                Icon(
                    imageVector = when (orbState) {
                        VoiceOrbState.LISTENING -> Icons.Default.Mic
                        VoiceOrbState.SPEAKING -> Icons.Default.VolumeUp
                        VoiceOrbState.IDLE -> Icons.Default.Mic
                        else -> Icons.Default.Mic
                    },
                    contentDescription = stateText,
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // State indicator label
        Text(
            text = stateText,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            ),
            color = statusColor
        )
    }
}
