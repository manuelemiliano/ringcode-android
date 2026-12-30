package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.components.StatusPill
import com.example.ui.components.formatCallDuration
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.viewmodel.ActiveCallContext
import com.example.ui.viewmodel.CallRole
import com.example.webrtc.WebRtcCallManager
import com.example.webrtc.WebRtcSessionState
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@Composable
fun ActiveCallScreen(
    callContext: ActiveCallContext,
    webRtcState: WebRtcSessionState,
    webRtcManager: WebRtcCallManager,
    onToggleMute: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleRecording: () -> Unit,
    onEndCall: () -> Unit
) {
    // Prevent accidental back press during active call
    BackHandler { onEndCall() }

    val context = LocalContext.current
    val remoteRenderer = remember {
        SurfaceViewRenderer(context).apply {
            init(webRtcManager.eglContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setMirror(false)
        }
    }
    val localRenderer = remember {
        SurfaceViewRenderer(context).apply {
            init(webRtcManager.eglContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setMirror(true)
            setZOrderMediaOverlay(true)
        }
    }

    DisposableEffect(callContext.callUuid) {
        webRtcManager.attachRemoteRenderer(remoteRenderer)
        webRtcManager.attachLocalRenderer(localRenderer)
        onDispose {
            runCatching { remoteRenderer.release() }
            runCatching { localRenderer.release() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060A14))
    ) {
        // Full-screen remote WebRTC stream
        AndroidView(
            factory = { remoteRenderer },
            modifier = Modifier.fillMaxSize()
        )

        if (!webRtcState.hasRemoteVideo) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = callContext.doorbellName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = webRtcState.connectionLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF94A3B8)
                )
                if (!webRtcState.isConnected && webRtcState.diagnosticDetail.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = Color(0x991E293B)
                    ) {
                        Text(
                            text = webRtcState.diagnosticDetail,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFF5EEAD4),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Top HUD: Call identity, timer, recording pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = Color(0xB30F172A)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = callContext.doorbellName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatCallDuration(callContext.elapsedSeconds),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFF5EEAD4)
                        )
                        Text(
                            text = "• ${webRtcState.connectionLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
            }

            if (webRtcState.isRecording) {
                StatusPill(
                    text = "REC LOCAL",
                    containerColor = CrimsonAlert,
                    contentColor = Color.White,
                    leadingDotColor = Color.White
                )
            }
        }

        // Floating PiP Local Camera Preview
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF1E293B),
            tonalElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 126.dp)
                .width(114.dp)
                .height(162.dp)
        ) {
            AndroidView(
                factory = { localRenderer },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
            )
        }

        // Bottom Call Controls Bar
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xD90F172A),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlCircle(
                    icon = if (webRtcState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (webRtcState.isMicMuted) "Activar micrófono" else "Silenciar micrófono",
                    active = !webRtcState.isMicMuted,
                    onClick = onToggleMute,
                    tag = "call_mute_button"
                )
                CallControlCircle(
                    icon = if (webRtcState.isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    contentDescription = if (webRtcState.isCameraEnabled) "Apagar cámara" else "Encender cámara",
                    active = webRtcState.isCameraEnabled,
                    onClick = onToggleCamera,
                    tag = "call_camera_button"
                )
                CallControlCircle(
                    icon = Icons.Rounded.Cameraswitch,
                    contentDescription = "Cambiar cámara",
                    active = true,
                    onClick = onFlipCamera,
                    tag = "call_flip_camera_button"
                )
                CallControlCircle(
                    icon = if (webRtcState.isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                    contentDescription = "Altavoz",
                    active = webRtcState.isSpeakerOn,
                    onClick = onToggleSpeaker,
                    tag = "call_speaker_button"
                )
                if (callContext.role == CallRole.RESIDENT) {
                    CallControlCircle(
                        icon = if (webRtcState.isRecording) Icons.Rounded.StopCircle else Icons.Rounded.FiberManualRecord,
                        contentDescription = if (webRtcState.isRecording) "Detener grabación local" else "Grabar videollamada localmente",
                        active = !webRtcState.isRecording,
                        overrideBg = if (webRtcState.isRecording) CrimsonAlert else Color(0xFF334155),
                        onClick = onToggleRecording,
                        tag = "call_record_button"
                    )
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = CircleShape,
                    color = CrimsonAlert
                ) {
                    IconButton(
                        onClick = onEndCall,
                        modifier = Modifier.testTag("call_end_button")
                    ) {
                        Icon(
                            Icons.Rounded.CallEnd,
                            contentDescription = "Finalizar llamada",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlCircle(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String,
    overrideBg: Color? = null
) {
    val bg = overrideBg ?: if (active) Color(0xFF334155) else SignalEmerald.copy(alpha = 0.28f)
    Surface(shape = CircleShape, color = bg) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
