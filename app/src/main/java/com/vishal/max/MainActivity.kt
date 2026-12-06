package com.vishal.max

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MaxActions.ensureTts(this)
        setContent {
            MaterialTheme {
                MaxHomeScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaxHomeScreen() {
    val context = LocalContext.current
    val listening by MaxBus.listening.collectAsState()
    val level by MaxBus.level.collectAsState()
    val status by MaxBus.status.collectAsState()

    var showSettings by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        startMaxServiceSafe(context)
    }

    fun startWithPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            startMaxServiceSafe(context)
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "max_pulse")
    val ambientPulse by pulseTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambient_pulse"
    )

    val wavePhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val animatedLevel by animateFloatAsState(
        targetValue = if (listening) level.coerceIn(0.15f, 1f) else 0.08f,
        animationSpec = tween(durationMillis = 140),
        label = "voice_level"
    )

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF01070E),
            Color(0xFF021322),
            Color(0xFF010811)
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "MAX",
                    color = Color(0xFF00E5FF),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp
                )
                Text(
                    text = if (listening) "Active • Wake: hello Max" else "Standby",
                    color = Color(0xFF8AB4C8),
                    fontSize = 12.sp
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF071E30))
                    .border(1.dp, Color(0xFF144A6E), RoundedCornerShape(14.dp))
                    .clickable { showSettings = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Settings",
                    color = Color(0xFFE0F7FA),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Center Glowing Orb + Waveform
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Canvas(modifier = Modifier.size(width = 56.dp, height = 72.dp)) {
                    val bars = 5
                    val gap = size.width / (bars + 1)
                    for (i in 1..bars) {
                        val mod = ((sin(wavePhase + i * 0.8f) + 1f) / 2f)
                        val amp = (10.dp.toPx() + (26.dp.toPx() * animatedLevel * mod))
                        val x = gap * i
                        drawLine(
                            color = Color(0xFF00E5FF).copy(alpha = 0.85f),
                            start = Offset(x, center.y - amp / 2f),
                            end = Offset(x, center.y + amp / 2f),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .clickable {
                            if (listening) {
                                stopMaxServiceSafe(context)
                            } else {
                                startWithPermissions()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxRadius = size.minDimension / 2f
                        val outerR = maxRadius * ambientPulse * (0.92f + animatedLevel * 0.1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF00E5FF).copy(alpha = 0.28f),
                                    Color(0xFF0077B6).copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = outerR
                            ),
                            radius = outerR,
                            center = center
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF0A3D62),
                                    Color(0xFF031321)
                                ),
                                center = center,
                                radius = maxRadius * 0.72f
                            ),
                            radius = maxRadius * 0.72f,
                            center = center
                        )
                        drawCircle(
                            color = Color(0xFF00E5FF),
                            radius = maxRadius * 0.72f,
                            center = center,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "M",
                            color = Color.White,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (listening) "TAP TO STOP" else "TAP TO START",
                            color = Color(0xFF80DEEA),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Canvas(modifier = Modifier.size(width = 56.dp, height = 72.dp)) {
                    val bars = 5
                    val gap = size.width / (bars + 1)
                    for (i in 1..bars) {
                        val mod = ((sin(wavePhase + i * 0.8f + 1.4f) + 1f) / 2f)
                        val amp = (10.dp.toPx() + (26.dp.toPx() * animatedLevel * mod))
                        val x = gap * i
                        drawLine(
                            color = Color(0xFF00E5FF).copy(alpha = 0.85f),
                            start = Offset(x, center.y - amp / 2f),
                            end = Offset(x, center.y + amp / 2f),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF061A2B).copy(alpha = 0.9f))
                    .border(1.dp, Color(0xFF103A58), RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = status,
                    color = Color(0xFFE0F7FA),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        if (listening) Color(0xFF00B8D4) else Color(0xFF08273E)
                    )
                    .border(2.dp, Color(0xFF00E5FF), CircleShape)
                    .clickable {
                        if (listening) {
                            stopMaxServiceSafe(context)
                        } else {
                            startWithPermissions()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (listening) "STOP" else "MIC",
                    color = if (listening) Color(0xFF010811) else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { MaxSystemServices.openOverlaySettings(context) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Floating Bubble",
                        color = Color(0xFF80DEEA),
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = { MaxSystemServices.openAccessibilitySettings(context) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Accessibility",
                        color = Color(0xFF80DEEA),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    if (showSettings) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = sheetState,
            containerColor = Color(0xFF041422),
            contentColor = Color.White
        ) {
            MaxSettingsSheet(
                onDismiss = { showSettings = false }
            )
        }
    }
}

@Composable
private fun MaxSettingsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current

    var userName by remember { mutableStateOf(MaxPrefs.get(context, MaxPrefs.USER_NAME, "Boss")) }
    var geminiKey by remember { mutableStateOf(MaxPrefs.get(context, MaxPrefs.GEMINI_KEY, "")) }
    var geminiModel by remember {
        mutableStateOf(MaxPrefs.get(context, MaxPrefs.GEMINI_MODEL, MaxPrefs.DEFAULT_GEMINI_MODEL))
    }
    var cartesiaKey by remember { mutableStateOf(MaxPrefs.get(context, MaxPrefs.CARTESIA_KEY, "")) }
    var cartesiaVoice by remember { mutableStateOf(MaxPrefs.get(context, MaxPrefs.CARTESIA_VOICE, "")) }
    var cartesiaModel by remember {
        mutableStateOf(MaxPrefs.get(context, MaxPrefs.CARTESIA_MODEL, MaxPrefs.DEFAULT_CARTESIA_MODEL))
    }
    var memory by remember { mutableStateOf(MaxPrefs.get(context, MaxPrefs.MEMORY, "")) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color(0xFF00E5FF),
        unfocusedBorderColor = Color(0xFF1A4B6E),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = Color(0xFF00E5FF),
        unfocusedLabelColor = Color(0xFF8AB4C8)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Max API & Assistant Settings",
            color = Color(0xFF00E5FF),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = userName,
            onValueChange = { userName = it },
            label = { Text("Aapka Naam") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = geminiKey,
            onValueChange = { geminiKey = it },
            label = { Text("Gemini API Key") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = geminiModel,
            onValueChange = { geminiModel = it },
            label = { Text("Gemini Model (default: gemini-2.5-flash)") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = cartesiaKey,
            onValueChange = { cartesiaKey = it },
            label = { Text("Cartesia API Key (Optional)") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = cartesiaVoice,
            onValueChange = { cartesiaVoice = it },
            label = { Text("Cartesia Voice ID (Optional)") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = cartesiaModel,
            onValueChange = { cartesiaModel = it },
            label = { Text("Cartesia Model (default: sonic-multilingual)") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = memory,
            onValueChange = { memory = it },
            label = { Text("Memory / Preferences") },
            minLines = 2,
            maxLines = 4,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                MaxPrefs.put(context, MaxPrefs.USER_NAME, userName.trim().ifEmpty { "Boss" })
                MaxPrefs.put(context, MaxPrefs.GEMINI_KEY, geminiKey.trim())
                MaxPrefs.put(
                    context,
                    MaxPrefs.GEMINI_MODEL,
                    geminiModel.trim().ifEmpty { MaxPrefs.DEFAULT_GEMINI_MODEL }
                )
                MaxPrefs.put(context, MaxPrefs.CARTESIA_KEY, cartesiaKey.trim())
                MaxPrefs.put(context, MaxPrefs.CARTESIA_VOICE, cartesiaVoice.trim())
                MaxPrefs.put(
                    context,
                    MaxPrefs.CARTESIA_MODEL,
                    cartesiaModel.trim().ifEmpty { MaxPrefs.DEFAULT_CARTESIA_MODEL }
                )
                MaxPrefs.put(context, MaxPrefs.MEMORY, memory.trim())
                MaxBus.status.value = "Settings save ho gayi hain"
                onDismiss()
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF00E5FF),
                contentColor = Color(0xFF010811)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Save Settings", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun startMaxServiceSafe(context: android.content.Context) {
    val intent = Intent(context, MaxService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
    if (Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(context)) {
        MaxBubble.show(context)
    }
}

private fun stopMaxServiceSafe(context: android.content.Context) {
    context.stopService(Intent(context, MaxService::class.java))
    MaxBubble.hide(context)
    MaxBus.listening.value = false
    MaxBus.status.value = "Max band hai"
}
