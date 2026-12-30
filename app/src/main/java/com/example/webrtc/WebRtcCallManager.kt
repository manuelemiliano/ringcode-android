package com.example.webrtc

import android.content.Context
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.data.model.IceServerDto
import com.example.data.model.SignalPayloadDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

data class WebRtcSessionState(
    val connectionLabel: String = "Conectando...",
    val diagnosticDetail: String = "Iniciando WebRTC...",
    val isConnected: Boolean = false,
    val isMicMuted: Boolean = false,
    val isCameraEnabled: Boolean = true,
    val isSpeakerOn: Boolean = true,
    val isRecording: Boolean = false,
    val recordingFilePath: String? = null,
    val hasRemoteVideo: Boolean = false
)

class WebRtcCallManager(private val context: Context) {

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoSource: VideoSource? = null
    private var localAudioSource: AudioSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var localAudioTrack: AudioTrack? = null
    private var remoteVideoTrack: VideoTrack? = null

    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private var streamRecorder: WebRtcStreamRecorder? = null

    private val signalLock = Any()
    private var hasRemoteDescription = false
    private var lastRemoteOfferSdp: String? = null
    private var lastLocalAnswerSdp: String? = null
    private val pendingRemoteIceCandidates = mutableListOf<IceCandidate>()

    private val _state = MutableStateFlow(WebRtcSessionState())
    val state: StateFlow<WebRtcSessionState> = _state.asStateFlow()

    val eglContext: EglBase.Context
        get() {
            ensureInitialized()
            return eglBase!!.eglBaseContext
        }

    fun isSessionActive(): Boolean = peerConnection != null

    fun updateDiagnostic(detail: String) {
        android.util.Log.d("TimbreWebRTC", "DIAG: $detail")
        _state.value = _state.value.copy(diagnosticDetail = detail)
    }

    private fun ensureInitialized() {
        if (factory != null) return
        eglBase = EglBase.create()
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase!!.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase!!.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun startSession(
        iceServers: List<IceServerDto>,
        isOfferer: Boolean,
        onLocalSdpReady: (type: String, payload: SignalPayloadDto) -> Unit,
        onIceCandidateReady: (payload: SignalPayloadDto) -> Unit
    ) {
        if (peerConnection != null) {
            endSession()
        }
        synchronized(signalLock) {
            hasRemoteDescription = false
            lastRemoteOfferSdp = null
            lastLocalAnswerSdp = null
            pendingRemoteIceCandidates.clear()
        }

        ensureInitialized()
        configureAudioRouting(speakerOn = true)

        val cleanedServers = iceServers
            .mapNotNull { dto ->
                val cleanUrls = dto.urls.map { it.trim() }.filter { it.isNotBlank() }
                if (cleanUrls.isEmpty()) null else dto.copy(urls = cleanUrls)
            }
            .ifEmpty {
                listOf(IceServerDto(urls = listOf("stun:stun.l.google.com:19302")))
            }

        val rtcIceServers = cleanedServers.map { dto ->
            PeerConnection.IceServer.builder(dto.urls).apply {
                if (!dto.username.isNullOrBlank()) setUsername(dto.username)
                if (!dto.credential.isNullOrBlank()) setPassword(dto.credential)
            }.createIceServer()
        }

        val rtcConfig = PeerConnection.RTCConfiguration(rtcIceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        peerConnection = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                android.util.Log.d(
                    "TimbreWebRTC",
                    "Local ICE candidate sdpMid=${candidate.sdpMid} mLine=${candidate.sdpMLineIndex}"
                )
                onIceCandidateReady(
                    SignalPayloadDto(
                        candidate = candidate.sdp,
                        sdpMid = candidate.sdpMid ?: "0",
                        sdpMLineIndex = candidate.sdpMLineIndex
                    )
                )
            }

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                android.util.Log.d("TimbreWebRTC", "ICE connection state=$newState")
                val (label, connected) = when (newState) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> "Conectado (1 a 1)" to true
                    PeerConnection.IceConnectionState.CHECKING -> "Negociando WebRTC..." to false
                    PeerConnection.IceConnectionState.DISCONNECTED -> "Reconectando..." to false
                    PeerConnection.IceConnectionState.FAILED -> "Error de conexión" to false
                    PeerConnection.IceConnectionState.CLOSED -> "Llamada finalizada" to false
                    else -> "Preparando..." to false
                }
                _state.value = _state.value.copy(
                    connectionLabel = label,
                    isConnected = connected,
                    diagnosticDetail = if (connected) "Video 1 a 1 conectado" else "ICE: $newState"
                )
            }

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                android.util.Log.d("TimbreWebRTC", "Remote track added kind=${track?.kind()} id=${track?.id()}")
                if (track is VideoTrack) {
                    remoteVideoTrack = track
                    remoteRenderer?.let { track.addSink(it) }
                    streamRecorder?.let { track.addSink(it) }
                    _state.value = _state.value.copy(hasRemoteVideo = true)
                }
            }

            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {
                android.util.Log.d("TimbreWebRTC", "Signaling state=$newState")
            }
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {
                android.util.Log.d("TimbreWebRTC", "ICE gathering state=$newState")
            }
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        })

        if (peerConnection == null) {
            updateDiagnostic("Error crítico: PeerConnection es null")
            return
        }

        updateDiagnostic(
            if (isOfferer) "PeerConnection listo • Creando oferta..."
            else "PeerConnection listo (UNIFIED_PLAN) • Esperando oferta..."
        )

        startLocalMedia()

        if (isOfferer) {
            createOffer(onLocalSdpReady)
        }
    }

    private fun startLocalMedia() {
        val currentFactory = factory ?: return
        runCatching {
            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            }
            localAudioSource = currentFactory.createAudioSource(audioConstraints)
            localAudioTrack = currentFactory.createAudioTrack("timbre_audio_track", localAudioSource).apply {
                setEnabled(true)
            }
            peerConnection?.addTrack(localAudioTrack, listOf("timbre_stream"))
        }.onFailure { e ->
            android.util.Log.e("TimbreWebRTC", "Audio track init failed (continuing WebRTC session)", e)
        }

        runCatching {
            val enumerator = Camera2Enumerator(context)
            val deviceName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: enumerator.deviceNames.firstOrNull()

            if (deviceName != null) {
                videoCapturer = enumerator.createCapturer(deviceName, null)
                surfaceTextureHelper = SurfaceTextureHelper.create("TimbreCaptureThread", eglBase!!.eglBaseContext)
                localVideoSource = currentFactory.createVideoSource(false)
                videoCapturer?.initialize(surfaceTextureHelper, context, localVideoSource?.capturerObserver)
                runCatching { videoCapturer?.startCapture(720, 1280, 24) }
                    .onFailure { e -> android.util.Log.e("TimbreWebRTC", "startCapture failed", e) }
                localVideoTrack = currentFactory.createVideoTrack("timbre_video_track", localVideoSource).apply {
                    setEnabled(true)
                }
                localRenderer?.let { localVideoTrack?.addSink(it) }
                peerConnection?.addTrack(localVideoTrack, listOf("timbre_stream"))
            }
        }.onFailure { e ->
            android.util.Log.e("TimbreWebRTC", "Camera/video track init failed (continuing WebRTC session)", e)
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        localRenderer = renderer
        localVideoTrack?.addSink(renderer)
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        remoteRenderer = renderer
        remoteVideoTrack?.addSink(renderer)
    }

    private fun createOffer(onLocalSdpReady: (String, SignalPayloadDto) -> Unit) {
        peerConnection?.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(sdp: SessionDescription) {
                peerConnection?.setLocalDescription(object : SimpleSdpObserver("setLocalOffer") {
                    override fun onSetSuccess() {
                        onLocalSdpReady("offer", SignalPayloadDto(type = "offer", sdp = sdp.description))
                    }
                    override fun onSetFailure(error: String?) {
                        super.onSetFailure(error)
                        updateDiagnostic("Error setLocalOffer: $error")
                    }
                }, sdp)
            }
            override fun onCreateFailure(error: String?) {
                super.onCreateFailure(error)
                updateDiagnostic("Error createOffer: $error")
            }
        }, MediaConstraints())
    }

    private fun flushPendingRemoteIceCandidates() {
        val queued = synchronized(signalLock) {
            hasRemoteDescription = true
            val copy = pendingRemoteIceCandidates.toList()
            pendingRemoteIceCandidates.clear()
            copy
        }
        if (queued.isNotEmpty()) {
            android.util.Log.d("TimbreWebRTC", "Flushing ${queued.size} queued remote ICE candidates")
            queued.forEach { peerConnection?.addIceCandidate(it) }
        }
    }

    fun handleRemoteSignal(
        type: String,
        payloadJson: String,
        onAnswerCreated: ((SignalPayloadDto) -> Unit)? = null
    ) {
        val parsed = runCatching { JSONObject(payloadJson) }.getOrNull() ?: run {
            updateDiagnostic("JSON inválido en señal $type")
            return
        }
        // Defensively unwrap nested "payload" if caller passed the outer Reverb data object
        val obj = parsed.optJSONObject("payload") ?: parsed
        val pc = peerConnection ?: run {
            updateDiagnostic("Señal $type ignorada: PeerConnection null")
            return
        }

        when (type.lowercase()) {
            "offer" -> {
                val sdpText = extractAndNormalizeSdp(obj)
                if (sdpText.isBlank()) {
                    updateDiagnostic("Oferta recibida sin SDP")
                    return
                }
                // If visitor retried the exact same offer after we already built an answer, re-emit answer
                val cachedAnswer = synchronized(signalLock) {
                    if (lastRemoteOfferSdp == sdpText) lastLocalAnswerSdp else null
                }
                if (cachedAnswer != null) {
                    updateDiagnostic("Oferta duplicada RX -> reenviando Answer")
                    onAnswerCreated?.invoke(SignalPayloadDto(type = "answer", sdp = cachedAnswer))
                    return
                }

                val lineCount = sdpText.split("\r\n").count { it.isNotBlank() }
                val headPreview = sdpText.take(36).replace("\r", "\\r").replace("\n", "\\n")
                android.util.Log.d(
                    "TimbreWebRTC",
                    "Applying normalized OFFER len=${sdpText.length} lines=$lineCount head=$headPreview"
                )
                updateDiagnostic("Oferta RX (${sdpText.length}B, ${lineCount}L) • Aplicando SDP...")
                val remoteSdp = SessionDescription(SessionDescription.Type.OFFER, sdpText)
                pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
                    override fun onSetSuccess() {
                        synchronized(signalLock) { lastRemoteOfferSdp = sdpText }
                        updateDiagnostic("SDP remoto OK • Creando Answer...")
                        flushPendingRemoteIceCandidates()
                        pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
                            override fun onCreateSuccess(answerSdp: SessionDescription) {
                                updateDiagnostic("Answer creado (${answerSdp.description.length}B) • Aplicando...")
                                pc.setLocalDescription(object : SimpleSdpObserver("setLocalAnswer") {
                                    override fun onSetSuccess() {
                                        synchronized(signalLock) { lastLocalAnswerSdp = answerSdp.description }
                                        updateDiagnostic("Answer local OK • Enviando /signal...")
                                        onAnswerCreated?.invoke(
                                            SignalPayloadDto(type = "answer", sdp = answerSdp.description)
                                        )
                                    }
                                    override fun onSetFailure(error: String?) {
                                        super.onSetFailure(error)
                                        updateDiagnostic("Error setLocalAnswer: $error")
                                    }
                                }, answerSdp)
                            }
                            override fun onCreateFailure(error: String?) {
                                super.onCreateFailure(error)
                                updateDiagnostic("Error createAnswer: $error")
                            }
                        }, MediaConstraints())
                    }
                    override fun onSetFailure(error: String?) {
                        super.onSetFailure(error)
                        updateDiagnostic("Error setRemoteOffer: $error | L=$lineCount H=$headPreview")
                    }
                }, remoteSdp)
            }
            "answer" -> {
                val sdpText = extractAndNormalizeSdp(obj)
                if (sdpText.isBlank()) {
                    updateDiagnostic("Answer recibido sin SDP")
                    return
                }
                updateDiagnostic("Answer RX (${sdpText.length}B) • Aplicando...")
                val remoteSdp = SessionDescription(SessionDescription.Type.ANSWER, sdpText)
                pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
                    override fun onSetSuccess() {
                        flushPendingRemoteIceCandidates()
                        updateDiagnostic("Answer remoto aplicado • Negociando ICE...")
                    }
                    override fun onSetFailure(error: String?) {
                        super.onSetFailure(error)
                        updateDiagnostic("Error setRemoteAnswer: $error")
                    }
                }, remoteSdp)
            }
            "ice-candidate" -> {
                val candidateSdp = if (obj.isNull("candidate")) "" else obj.optString("candidate", "")
                val sdpMid = if (obj.isNull("sdpMid")) "" else obj.optString("sdpMid", "")
                val sdpMLineIndex = obj.optInt("sdpMLineIndex", 0)
                if (candidateSdp.isNotBlank()) {
                    val ice = IceCandidate(sdpMid, sdpMLineIndex, candidateSdp)
                    val shouldAddNow = synchronized(signalLock) {
                        if (hasRemoteDescription) {
                            true
                        } else {
                            pendingRemoteIceCandidates.add(ice)
                            false
                        }
                    }
                    if (shouldAddNow) {
                        android.util.Log.d("TimbreWebRTC", "Adding remote ICE candidate sdpMid=$sdpMid mLine=$sdpMLineIndex")
                        pc.addIceCandidate(ice)
                    } else {
                        android.util.Log.d("TimbreWebRTC", "Queued remote ICE candidate until remote SDP is set")
                    }
                }
            }
        }
    }

    companion object {
        internal fun extractAndNormalizeSdp(obj: JSONObject): String {
            val rawVal = if (obj.has("sdp") && !obj.isNull("sdp")) obj.opt("sdp") else null
            var candidate = when (rawVal) {
                is JSONObject -> rawVal.optString("sdp")
                is String -> rawVal
                else -> ""
            }.trim()

            // Handle stringified JSON object inside sdp field: "{\"type\":\"offer\",\"sdp\":\"v=0...\"}"
            if (candidate.startsWith("{")) {
                val nested = runCatching { JSONObject(candidate) }.getOrNull()
                if (nested != null && nested.has("sdp")) {
                    candidate = nested.optString("sdp").trim()
                }
            }

            // Handle double-encoded JSON string: "\"v=0\\r\\n...\""
            if (candidate.startsWith("\"") && candidate.endsWith("\"") && candidate.length >= 2) {
                val unwrapped = runCatching {
                    JSONObject("{\"v\":$candidate}").optString("v")
                }.getOrNull()
                if (!unwrapped.isNullOrBlank()) {
                    candidate = unwrapped.trim()
                }
            }

            if (candidate.isBlank()) return ""

            // Unescape literal escaped newlines if double-escaped during JSON transport
            if (!candidate.contains('\n') && (candidate.contains("\\r\\n") || candidate.contains("\\n"))) {
                candidate = candidate
                    .replace("\\r\\n", "\r\n")
                    .replace("\\n", "\r\n")
                    .replace("\\r", "\r\n")
            }

            // Unescape PHP json_encode forward slashes if double-escaped
            if (candidate.contains("\\/")) {
                candidate = candidate.replace("\\/", "/")
            }

            // Enforce strict RFC 4566 CRLF line endings with no blank intermediate lines
            val lines = candidate
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .split('\n')
                .map { it.trimEnd() }
                .filter { it.isNotBlank() }

            if (lines.isEmpty()) return ""
            return lines.joinToString(separator = "\r\n", postfix = "\r\n")
        }
    }

    fun toggleMute(): Boolean {
        val nextMuted = !_state.value.isMicMuted
        localAudioTrack?.setEnabled(!nextMuted)
        _state.value = _state.value.copy(isMicMuted = nextMuted)
        return nextMuted
    }

    fun toggleCamera(): Boolean {
        val nextEnabled = !_state.value.isCameraEnabled
        localVideoTrack?.setEnabled(nextEnabled)
        _state.value = _state.value.copy(isCameraEnabled = nextEnabled)
        return nextEnabled
    }

    fun flipCamera() {
        videoCapturer?.switchCamera(null)
    }

    fun toggleSpeaker(): Boolean {
        val next = !_state.value.isSpeakerOn
        configureAudioRouting(next)
        _state.value = _state.value.copy(isSpeakerOn = next)
        return next
    }

    private fun configureAudioRouting(speakerOn: Boolean) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = speakerOn
        }
    }

    // RF-11: Direct WebRTC stream capture into internal Android storage
    fun startLocalStreamRecording(callUuid: String): Result<File> {
        if (_state.value.isRecording) {
            return Result.failure(IllegalStateException("La grabación ya está activa."))
        }
        val safeId = callUuid.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val baseDir = File(context.filesDir, "recordings").apply { mkdirs() }
        val outputFile = File(baseDir, "llamada_${safeId}_${System.currentTimeMillis()}.mp4")
        if (!outputFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator)) {
            return Result.failure(SecurityException("Ruta de grabación inválida."))
        }

        val recorder = WebRtcStreamRecorder(outputFile)
        val started = recorder.start()
        if (!started) {
            return Result.failure(IllegalStateException("No se pudo iniciar el codificador de video local."))
        }
        streamRecorder = recorder
        val targetTrack = remoteVideoTrack ?: localVideoTrack
        targetTrack?.addSink(recorder)
        _state.value = _state.value.copy(
            isRecording = true,
            recordingFilePath = outputFile.absolutePath
        )
        return Result.success(outputFile)
    }

    fun stopLocalStreamRecording(): File? {
        val recorder = streamRecorder ?: return null
        remoteVideoTrack?.removeSink(recorder)
        localVideoTrack?.removeSink(recorder)
        val savedFile = recorder.stop()
        streamRecorder = null
        _state.value = _state.value.copy(isRecording = false)
        return savedFile
    }

    fun endSession() {
        synchronized(signalLock) {
            hasRemoteDescription = false
            lastRemoteOfferSdp = null
            lastLocalAnswerSdp = null
            pendingRemoteIceCandidates.clear()
        }
        stopLocalStreamRecording()
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { localVideoSource?.dispose() }
        localVideoSource = null
        runCatching { localAudioSource?.dispose() }
        localAudioSource = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        remoteVideoTrack = null
        localRenderer = null
        remoteRenderer = null
        _state.value = WebRtcSessionState()
    }
}

private open class SimpleSdpObserver(private val tag: String = "SDP") : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) {
        android.util.Log.e("TimbreWebRTC", "$tag onCreateFailure: $error")
    }
    override fun onSetFailure(error: String?) {
        android.util.Log.e("TimbreWebRTC", "$tag onSetFailure: $error")
    }
}

/**
 * Captures raw WebRTC I420 frames directly from a VideoTrack via VideoSink
 * and encodes them to H.264 MP4 inside Android app internal storage (RF-11).
 */
private class WebRtcStreamRecorder(private val outputFile: File) : VideoSink {
    private val isRunning = AtomicBoolean(false)
    private val muxerLock = Any()

    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var muxer: MediaMuxer? = null

    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    @Volatile private var isVideoConfigured = false
    @Volatile private var isAudioConfigured = false
    @Volatile private var audioEnabled = false
    @Volatile private var muxerStarted = false

    private var audioRecord: android.media.AudioRecord? = null
    private var audioThread: Thread? = null

    private var startTimeNs = 0L
    private var firstFrameReceived = false
    private var lastVideoPtsUs = -1L
    private var lastAudioPtsUs = -1L

    private class PendingBuffer(val trackType: Int, val info: MediaCodec.BufferInfo, val data: ByteBuffer)
    private val pendingBuffers = mutableListOf<PendingBuffer>()

    fun start(): Boolean {
        return runCatching {
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            isRunning.set(true)
            true
        }.getOrElse { e ->
            android.util.Log.e("TimbreWebRTC", "MediaMuxer init failed", e)
            false
        }
    }

    private fun initVideoCodec(frame: VideoFrame): Boolean {
        return try {
            val w = frame.buffer.width
            val h = frame.buffer.height
            if (w <= 0 || h <= 0) return false
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 24)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val rotation = ((frame.rotation % 360) + 360) % 360
            if (rotation == 0 || rotation == 90 || rotation == 180 || rotation == 270) {
                synchronized(muxerLock) {
                    if (!muxerStarted) {
                        muxer?.setOrientationHint(rotation)
                    }
                }
            }
            true
        } catch (t: Throwable) {
            android.util.Log.e("TimbreWebRTC", "initVideoCodec failed", t)
            runCatching { videoCodec?.release() }
            videoCodec = null
            false
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun initAudioCodec() {
        try {
            val sampleRate = 44100
            val channelConfig = android.media.AudioFormat.CHANNEL_IN_MONO
            val audioFormat = android.media.AudioFormat.ENCODING_PCM_16BIT
            val minBufSize = android.media.AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
            if (minBufSize <= 0) {
                audioEnabled = false
                isAudioConfigured = true
                return
            }

            val record = android.media.AudioRecord(
                android.media.MediaRecorder.AudioSource.MIC,
                sampleRate, channelConfig, audioFormat, minBufSize * 4
            )
            if (record.state != android.media.AudioRecord.STATE_INITIALIZED) {
                runCatching { record.release() }
                audioEnabled = false
                isAudioConfigured = true
                return
            }

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(minBufSize, 16384))
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            audioRecord = record
            audioCodec = codec
            audioEnabled = true
            record.startRecording()

            audioThread = Thread({
                val buffer = ByteArray(minBufSize)
                try {
                    while (isRunning.get()) {
                        val activeRecord = audioRecord ?: break
                        val read = activeRecord.read(buffer, 0, buffer.size)
                        if (read > 0 && isRunning.get()) {
                            val activeAudio = audioCodec ?: break
                            var offset = 0
                            while (offset < read && isRunning.get()) {
                                val idx = runCatching { activeAudio.dequeueInputBuffer(10000) }.getOrDefault(-1)
                                if (idx < 0) break
                                val inputBuf = activeAudio.getInputBuffer(idx)
                                if (inputBuf == null) {
                                    runCatching { activeAudio.queueInputBuffer(idx, 0, 0, 0L, 0) }
                                    break
                                }
                                inputBuf.clear()
                                val toWrite = minOf(read - offset, inputBuf.remaining())
                                if (toWrite <= 0) {
                                    runCatching { activeAudio.queueInputBuffer(idx, 0, 0, 0L, 0) }
                                    break
                                }
                                inputBuf.put(buffer, offset, toWrite)
                                val ptsUs = if (startTimeNs == 0L) 0L else maxOf(0L, (System.nanoTime() - startTimeNs) / 1000L)
                                activeAudio.queueInputBuffer(idx, 0, toWrite, ptsUs, 0)
                                offset += toWrite
                            }
                            drainCodec(activeAudio, isVideo = false)
                        }
                    }
                } catch (t: Throwable) {
                    android.util.Log.e("TimbreWebRTC", "Audio recording loop error", t)
                }
            }, "TimbreAudioRec").apply { start() }
        } catch (t: Throwable) {
            android.util.Log.e("TimbreWebRTC", "initAudioCodec failed; continuing video-only", t)
            runCatching { audioRecord?.stop() }
            runCatching { audioRecord?.release() }
            audioRecord = null
            runCatching { audioCodec?.stop() }
            runCatching { audioCodec?.release() }
            audioCodec = null
            audioEnabled = false
            isAudioConfigured = true
        }
    }

    @Synchronized
    override fun onFrame(frame: VideoFrame) {
        if (!isRunning.get()) return
        if (!firstFrameReceived) {
            firstFrameReceived = true
            startTimeNs = System.nanoTime()
            if (!initVideoCodec(frame)) {
                isRunning.set(false)
                return
            }
            initAudioCodec()
        }

        val activeCodec = videoCodec ?: return
        val i420 = runCatching { frame.buffer.toI420() }.getOrNull() ?: return
        try {
            val inputIndex = activeCodec.dequeueInputBuffer(0)
            if (inputIndex >= 0) {
                val w = i420.width
                val h = i420.height
                val ptsUs = maxOf(0L, (System.nanoTime() - startTimeNs) / 1000L)
                val inputImage = runCatching { activeCodec.getInputImage(inputIndex) }.getOrNull()
                if (inputImage != null && inputImage.planes.size >= 3) {
                    copyPlaneToImage(i420.dataY, i420.strideY, w, h, inputImage.planes[0])
                    copyPlaneToImage(i420.dataU, i420.strideU, (w + 1) / 2, (h + 1) / 2, inputImage.planes[1])
                    copyPlaneToImage(i420.dataV, i420.strideV, (w + 1) / 2, (h + 1) / 2, inputImage.planes[2])
                    val bufSize = activeCodec.getInputBuffer(inputIndex)?.capacity() ?: (w * h * 3 / 2)
                    activeCodec.queueInputBuffer(inputIndex, 0, bufSize, ptsUs, 0)
                } else {
                    val inputBuffer = activeCodec.getInputBuffer(inputIndex)
                    if (inputBuffer != null) {
                        inputBuffer.clear()
                        val ySize = w * h
                        val uvSize = ySize / 4
                        val bytesNeeded = ySize + uvSize * 2
                        if (inputBuffer.capacity() >= bytesNeeded) {
                            copyPlane(i420.dataY, i420.strideY, w, h, w, h, inputBuffer)
                            copyPlane(i420.dataU, i420.strideU, w / 2, h / 2, w / 2, h / 2, inputBuffer)
                            copyPlane(i420.dataV, i420.strideV, w / 2, h / 2, w / 2, h / 2, inputBuffer)
                            activeCodec.queueInputBuffer(inputIndex, 0, bytesNeeded, ptsUs, 0)
                        }
                    }
                }
            }
            drainCodec(activeCodec, isVideo = true)
        } catch (t: Throwable) {
            android.util.Log.e("TimbreWebRTC", "onFrame encoding error", t)
        } finally {
            i420.release()
        }
    }

    private fun copyPlaneToImage(
        src: ByteBuffer,
        srcStride: Int,
        width: Int,
        height: Int,
        dstPlane: android.media.Image.Plane
    ) {
        val dst = dstPlane.buffer
        val dstRowStride = dstPlane.rowStride
        val dstPixelStride = dstPlane.pixelStride
        val srcLimit = src.limit()
        val dstLimit = dst.limit()
        for (row in 0 until height) {
            val srcRowOffset = row * srcStride
            val dstRowOffset = row * dstRowStride
            for (col in 0 until width) {
                val sIdx = srcRowOffset + col
                val dIdx = dstRowOffset + col * dstPixelStride
                if (dIdx < dstLimit) {
                    dst.put(dIdx, if (sIdx < srcLimit) src.get(sIdx) else 0)
                }
            }
        }
    }

    private fun copyPlane(
        src: ByteBuffer,
        srcStride: Int,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        dst: ByteBuffer
    ) {
        for (row in 0 until dstH) {
            val sy = (row * srcH) / dstH
            val rowOffset = sy * srcStride
            for (col in 0 until dstW) {
                val sx = (col * srcW) / dstW
                val idx = rowOffset + sx
                dst.put(if (idx < src.limit()) src.get(idx) else 0)
            }
        }
    }

    private fun writeSampleSafe(trackIdx: Int, isVideo: Boolean, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (trackIdx < 0 || info.size <= 0) return
        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) return
        val adjustedPts = if (isVideo) {
            val next = maxOf(info.presentationTimeUs, lastVideoPtsUs + 1L)
            lastVideoPtsUs = next
            next
        } else {
            val next = maxOf(info.presentationTimeUs, lastAudioPtsUs + 1L)
            lastAudioPtsUs = next
            next
        }
        info.presentationTimeUs = adjustedPts
        runCatching {
            muxer?.writeSampleData(trackIdx, data, info)
        }.onFailure { e ->
            android.util.Log.e("TimbreWebRTC", "writeSampleData failed track=$trackIdx", e)
        }
    }

    private fun tryStartMuxerLocked() {
        if (muxerStarted) return
        if (!isVideoConfigured || videoTrackIndex < 0) return
        if (!isAudioConfigured && audioEnabled) return
        try {
            muxer?.start()
            muxerStarted = true
            pendingBuffers.forEach { pb ->
                val isVid = pb.trackType == 1
                val trackIdx = if (isVid) videoTrackIndex else audioTrackIndex
                writeSampleSafe(trackIdx, isVid, pb.data, pb.info)
            }
            pendingBuffers.clear()
        } catch (t: Throwable) {
            android.util.Log.e("TimbreWebRTC", "MediaMuxer start failed", t)
            pendingBuffers.clear()
            isRunning.set(false)
        }
    }

    private fun drainCodec(codec: MediaCodec, isVideo: Boolean) {
        val info = MediaCodec.BufferInfo()
        while (isRunning.get()) {
            val outIndex = runCatching { codec.dequeueOutputBuffer(info, 0) }.getOrDefault(-1)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted) {
                            runCatching {
                                if (isVideo) {
                                    videoTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                                    isVideoConfigured = true
                                } else if (audioEnabled) {
                                    audioTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                                    isAudioConfigured = true
                                }
                            }.onFailure { e ->
                                android.util.Log.e("TimbreWebRTC", "addTrack failed isVideo=$isVideo", e)
                                if (!isVideo) {
                                    audioEnabled = false
                                    isAudioConfigured = true
                                }
                            }
                            tryStartMuxerLocked()
                        } else if (!isVideo) {
                            audioEnabled = false
                            isAudioConfigured = true
                        }
                    }
                }
                outIndex >= 0 -> {
                    val outBuf = runCatching { codec.getOutputBuffer(outIndex) }.getOrNull()
                    synchronized(muxerLock) {
                        if (!muxerStarted) {
                            if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val copy = ByteBuffer.allocate(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                copy.put(outBuf)
                                copy.flip()
                                val infoCopy = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
                                pendingBuffers.add(PendingBuffer(if (isVideo) 1 else 2, infoCopy, copy))
                            }
                            if (pendingBuffers.size > 150 && isVideoConfigured && videoTrackIndex >= 0 && !isAudioConfigured) {
                                audioEnabled = false
                                isAudioConfigured = true
                                tryStartMuxerLocked()
                            }
                        } else {
                            if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val trackIdx = if (isVideo) videoTrackIndex else audioTrackIndex
                                writeSampleSafe(trackIdx, isVideo, outBuf, info)
                            }
                        }
                    }
                    runCatching { codec.releaseOutputBuffer(outIndex, false) }
                }
                else -> break
            }
        }
    }

    @Synchronized
    fun stop(): File? {
        if (!isRunning.getAndSet(false)) return null
        runCatching { audioThread?.join(800) }
        audioThread = null
        synchronized(muxerLock) {
            release()
        }
        return if (outputFile.exists() && outputFile.length() > 0L) outputFile else null
    }

    private fun release() {
        pendingBuffers.clear()
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null

        runCatching { audioCodec?.stop() }
        runCatching { audioCodec?.release() }
        audioCodec = null

        if (muxerStarted) {
            runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }
        muxer = null
        muxerStarted = false
    }
}
