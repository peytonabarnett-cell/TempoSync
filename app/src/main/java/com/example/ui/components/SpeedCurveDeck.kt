package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.SpeedCurve
import com.example.model.SpeedDot
import com.example.model.StudioUiState
import com.example.ui.theme.DeckInputBg
import com.example.ui.theme.ElevatedDeck
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SpeedAmber
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackACyan
import com.example.ui.theme.TrackBCoral
import java.util.Locale
import kotlin.math.abs

@Composable
fun SpeedCurveDeck(
    state: StudioUiState,
    onUpdateSpeedDot: (SpeedDot, Float) -> Unit,
    onNudgeSpeedDot: (SpeedDot, Float) -> Unit,
    onResetCurve: () -> Unit,
    onToggleKeepPitch: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val curve = state.speedCurve
    var activeDot by remember { mutableStateOf<SpeedDot?>(null) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = GraphiteSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "TRACK B · 3-DOT SPEED CURVE",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Drag Start / Middle / End dots or type 0.01x precision",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                IconButton(
                    onClick = onResetCurve,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reset_speed_curve_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = "Reset speed curve to 1.00x",
                        tint = TextSecondary
                    )
                }
            }

            // Interactive 3-Dot Speed Graph Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DeckInputBg)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            ) {
                val trackBDur = state.trackB.durationMs.coerceAtLeast(1L)
                val playProgress = ((state.currentPositionMs - state.nudgeOffsetMs).toFloat() / trackBDur.toFloat())
                    .coerceIn(0f, 1f)

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                        .pointerInput(curve) {
                            detectTapGestures { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val nearestDot = findNearestDot(offset.x, w)
                                val newSpeed = yToSpeed(offset.y, h)
                                activeDot = nearestDot
                                onUpdateSpeedDot(nearestDot, newSpeed)
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activeDot = findNearestDot(offset.x, size.width.toFloat().coerceAtLeast(1f))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val dot = activeDot ?: return@detectDragGestures
                                    val newSpeed = yToSpeed(
                                        change.position.y,
                                        size.height.toFloat().coerceAtLeast(1f)
                                    )
                                    onUpdateSpeedDot(dot, newSpeed)
                                },
                                onDragEnd = { activeDot = null },
                                onDragCancel = { activeDot = null }
                            )
                        }
                        .testTag("speed_curve_graph_canvas")
                ) {
                    val w = size.width
                    val h = size.height

                    // Grid lines at 0.50x, 0.75x, 1.00x, 1.25x, 1.50x
                    val gridSpeeds = listOf(1.50f, 1.25f, 1.00f, 0.75f, 0.50f)
                    gridSpeeds.forEach { spd ->
                        val y = speedToY(spd, h)
                        val isUnity = abs(spd - 1.00f) < 0.001f
                        drawLine(
                            color = if (isUnity) TrackACyan.copy(alpha = 0.45f) else HairlineBorder.copy(alpha = 0.6f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (isUnity) 1.5f else 1f,
                            pathEffect = if (isUnity) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null
                        )
                    }

                    val pStart = Offset(0f, speedToY(curve.start, h))
                    val pMiddle = Offset(w * 0.5f, speedToY(curve.middle, h))
                    val pEnd = Offset(w, speedToY(curve.end, h))

                    // Area fill under the 3-dot curve
                    val areaPath = Path().apply {
                        moveTo(pStart.x, h)
                        lineTo(pStart.x, pStart.y)
                        lineTo(pMiddle.x, pMiddle.y)
                        lineTo(pEnd.x, pEnd.y)
                        lineTo(pEnd.x, h)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                TrackBCoral.copy(alpha = 0.30f),
                                TrackBCoral.copy(alpha = 0.02f)
                            )
                        )
                    )

                    // Curve Stroke
                    val curvePath = Path().apply {
                        moveTo(pStart.x, pStart.y)
                        lineTo(pMiddle.x, pMiddle.y)
                        lineTo(pEnd.x, pEnd.y)
                    }
                    drawPath(
                        path = curvePath,
                        brush = Brush.horizontalGradient(listOf(TrackBCoral, SpeedAmber, TrackBCoral)),
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Live Playhead Position on Speed Curve
                    if (state.trackB.isLoaded) {
                        val px = playProgress * w
                        val py = speedToY(curve.speedAtProgress(playProgress), h)
                        drawLine(
                            color = Color.White.copy(alpha = 0.4f),
                            start = Offset(px, 0f),
                            end = Offset(px, h),
                            strokeWidth = 1.5f
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 4.dp.toPx(),
                            center = Offset(px, py)
                        )
                    }

                    // 3 Interactive Dots: Start, Middle, End
                    listOf(
                        Triple(SpeedDot.START, pStart, TrackBCoral),
                        Triple(SpeedDot.MIDDLE, pMiddle, SpeedAmber),
                        Triple(SpeedDot.END, pEnd, TrackBCoral)
                    ).forEach { (dot, center, dotColor) ->
                        val isActive = activeDot == dot
                        drawCircle(
                            color = dotColor.copy(alpha = if (isActive) 0.4f else 0.22f),
                            radius = if (isActive) 16.dp.toPx() else 12.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = ObsidianBg,
                            radius = 8.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = dotColor,
                            radius = 6.dp.toPx(),
                            center = center
                        )
                    }
                }

                // Speed Scale Reference Labels
                Text(
                    text = "1.50x",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
                Text(
                    text = "1.00x",
                    style = MaterialTheme.typography.labelSmall,
                    color = TrackACyan.copy(alpha = 0.8f),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 6.dp)
                )
                Text(
                    text = "0.50x",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }

            // 3 Exact Decimal Input Boxes (0.01x Precision)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedDotDecimalInput(
                    label = "START",
                    value = curve.start,
                    accentColor = TrackBCoral,
                    onValueCommit = { onUpdateSpeedDot(SpeedDot.START, it) },
                    onStep = { onNudgeSpeedDot(SpeedDot.START, it) },
                    testTagPrefix = "speed_dot_start",
                    modifier = Modifier.weight(1f)
                )
                SpeedDotDecimalInput(
                    label = "MIDDLE",
                    value = curve.middle,
                    accentColor = SpeedAmber,
                    onValueCommit = { onUpdateSpeedDot(SpeedDot.MIDDLE, it) },
                    onStep = { onNudgeSpeedDot(SpeedDot.MIDDLE, it) },
                    testTagPrefix = "speed_dot_middle",
                    modifier = Modifier.weight(1f)
                )
                SpeedDotDecimalInput(
                    label = "END",
                    value = curve.end,
                    accentColor = TrackBCoral,
                    onValueCommit = { onUpdateSpeedDot(SpeedDot.END, it) },
                    onStep = { onNudgeSpeedDot(SpeedDot.END, it) },
                    testTagPrefix = "speed_dot_end",
                    modifier = Modifier.weight(1f)
                )
            }

            // Keep Pitch Toggle Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElevatedDeck)
                    .border(
                        1.dp,
                        if (state.keepPitch) SuccessEmerald.copy(alpha = 0.45f) else HairlineBorder,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onToggleKeepPitch(!state.keepPitch) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (state.keepPitch) SuccessEmerald.copy(alpha = 0.16f)
                                else DeckInputBg
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = "Pitch preservation status",
                            tint = if (state.keepPitch) SuccessEmerald else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Keep Pitch",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (state.keepPitch) {
                                "Vocals & guitars stay in tune during tempo changes"
                            } else {
                                "Varispeed mode: pitch shifts with playback speed"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                Switch(
                    checked = state.keepPitch,
                    onCheckedChange = onToggleKeepPitch,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = SuccessEmerald,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = DeckInputBg
                    ),
                    modifier = Modifier.testTag("keep_pitch_switch")
                )
            }
        }
    }
}

@Composable
private fun SpeedDotDecimalInput(
    label: String,
    value: Float,
    accentColor: Color,
    onValueCommit: (Float) -> Unit,
    onStep: (Float) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var textValue by remember { mutableStateOf(String.format(Locale.US, "%.2f", value)) }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(value, isFocused) {
        if (!isFocused) {
            textValue = String.format(Locale.US, "%.2f", value)
        }
    }

    fun commitText() {
        val parsed = textValue.replace("x", "", ignoreCase = true).trim().toFloatOrNull()
        if (parsed != null) {
            onValueCommit(parsed)
            textValue = String.format(Locale.US, "%.2f", SpeedCurve.quantizeSpeed(parsed))
        } else {
            textValue = String.format(Locale.US, "%.2f", value)
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ElevatedDeck)
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(DeckInputBg)
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            BasicTextField(
                value = textValue,
                onValueChange = { raw ->
                    if (raw.length <= 5 && raw.all { it.isDigit() || it == '.' }) {
                        textValue = raw
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(accentColor),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        commitText()
                        focusManager.clearFocus()
                    }
                ),
                modifier = Modifier
                    .width(46.dp)
                    .onFocusChanged { focusState ->
                        isFocused = focusState.isFocused
                        if (!focusState.isFocused) {
                            commitText()
                        }
                    }
                    .testTag("${testTagPrefix}_input")
            )
            Text(
                text = "x",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }

        // 0.01x micro-steppers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = DeckInputBg,
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clickable { onStep(-SpeedCurve.STEP) }
                    .testTag("${testTagPrefix}_minus")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = "Decrease $label speed by 0.01x",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = DeckInputBg,
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clickable { onStep(SpeedCurve.STEP) }
                    .testTag("${testTagPrefix}_plus")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Increase $label speed by 0.01x",
                        tint = TextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

private fun speedToY(speed: Float, height: Float): Float {
    val norm = ((speed - SpeedCurve.MIN_SPEED) / (SpeedCurve.MAX_SPEED - SpeedCurve.MIN_SPEED))
        .coerceIn(0f, 1f)
    return height * (1f - norm)
}

private fun yToSpeed(y: Float, height: Float): Float {
    val norm = (1f - (y / height)).coerceIn(0f, 1f)
    val raw = SpeedCurve.MIN_SPEED + norm * (SpeedCurve.MAX_SPEED - SpeedCurve.MIN_SPEED)
    return SpeedCurve.quantizeSpeed(raw)
}

private fun findNearestDot(x: Float, width: Float): SpeedDot {
    val normX = (x / width).coerceIn(0f, 1f)
    return when {
        normX < 0.25f -> SpeedDot.START
        normX > 0.75f -> SpeedDot.END
        else -> SpeedDot.MIDDLE
    }
}
