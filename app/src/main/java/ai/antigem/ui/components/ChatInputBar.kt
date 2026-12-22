package ai.antigem.ui.components

import android.Manifest
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.insert
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import android.net.Uri
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import ai.antigem.data.agent.queue.canSteerMessage
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.ModelFamily
import ai.antigem.domain.model.ModelQuota
import ai.antigem.domain.model.ThinkingPreference
import ai.antigem.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import ai.antigem.i18n.L

/**
 * Elegant 4-bar audio waveform icon matching Claude's signature voice mode button.
 */
@Composable
fun ClaudeWaveformIcon(
    modifier: Modifier = Modifier,
    color: Color = Color.Black
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val barWidth = 2.2.dp.toPx()
        val spacing = 1.8.dp.toPx()
        val heights = listOf(0.35f, 0.75f, 1.0f, 0.5f)
        val totalWidth = heights.size * barWidth + (heights.size - 1) * spacing
        val startX = (size.width - totalWidth) / 2f
        val centerY = size.height / 2f

        heights.forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction
            val x = startX + index * (barWidth + spacing)
            val top = centerY - barHeight / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Live audio waveform visualizer that dynamically draws bars reflecting
 * real-time microphone input volume amplitude.
 */
@Composable
fun LiveAudioWaveform(
    amplitudes: List<Float>,
    isPaused: Boolean,
    modifier: Modifier = Modifier,
    barColor: Color = ai.antigem.theme.AppColors.danger
) {
    Canvas(modifier = modifier) {
        val count = amplitudes.size.coerceAtLeast(1)
        val spacing = 2.dp.toPx()
        val totalSpacing = spacing * (count - 1)
        val availableWidth = size.width - totalSpacing
        val barWidth = (availableWidth / count).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val maxHeight = size.height
        val midY = maxHeight / 2f

        for (i in amplitudes.indices) {
            val amp = amplitudes[i]
            val barHeight = (maxHeight * amp).coerceAtLeast(3.dp.toPx())
            val x = i * (barWidth + spacing)
            val top = midY - (barHeight / 2f)

            drawRoundRect(
                color = if (isPaused) barColor.copy(alpha = 0.35f) else barColor,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Lets the keyboard insert images into the box (Gboard asks the box which content it takes; without this it says
 * "AntiGem doesn't support image insertion here") and lets Paste take a copied image. The files go to [onUris]; any text
 * is left for the box to insert as usual.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.pastedFilesReceiver(onUris: (List<Uri>) -> Unit): Modifier = contentReceiver(object : ReceiveContentListener {
    override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
        val uris = mutableListOf<Uri>()
        val rest = transferableContent.consume { item -> item.uri?.also { uris += it } != null }
        if (uris.isNotEmpty()) onUris(uris)
        return rest
    }
})

@Composable
fun ChatInputBar(
    selectedModel: AiModel,
    agent: ai.antigem.domain.model.AgentKind,
    quota: ModelQuota?,
    thinkingPreference: ThinkingPreference,
    /** The typed text; the keyboard edits it directly, so typing never waits on the screen redrawing. */
    textFieldState: TextFieldState,
    onOpenModelSelector: () -> Unit,
    onOpenThinkingSelector: () -> Unit,
    isStreaming: Boolean,
    isBackgroundActive: Boolean = false,
    /** Handles the send request and clears [textFieldState] when the draft is consumed. */
    onSendMessage: (String) -> Unit,
    onStopStreaming: () -> Unit,
    attachments: List<ChatAttachment> = emptyList(),
    isUploadingAttachment: Boolean = false,
    /** Files being copied to the agent's machine: attachment id → 0..1. */
    attachmentProgress: Map<String, Float> = emptyMap(),
    onRemoveAttachment: (String) -> Unit = {},
    onRetryAttachment: (String) -> Unit = {},
    onAddAttachment: (ChatAttachment) -> Unit = {},
    onAttachClick: () -> Unit = {},
    /**
     * Images or files put into the box from outside: the keyboard's clipboard or image insert (Gboard), or Paste of a
     * copied image. They become attachments; pasted text still goes into the box. Null: the box takes text only.
     */
    onPasteUris: ((List<Uri>) -> Unit)? = null,
    onTranscribeAudioFile: ((File, onDone: (String) -> Unit, onError: (String) -> Unit) -> Unit)? = null,
    isTranscribingAudio: Boolean = false,
    speechManager: ai.antigem.data.audio.SpeechTranscriber? = null,
    cascadeId: String = "",
    isOnline: Boolean = true,
    isAuth: Boolean = true,
    /** A fresh chat has an available API provider, but its current model requires sign-in. */
    needsApiModel: Boolean = false,
    /** Shown when sending is blocked because [isOnline] is false. */
    offlineMessage: String = L.components.chatInputBar.serverIsOfflineStartTheServer,
    /** The agent cannot read audio (Claude): the mic records and transcribes to text instead of attaching a file. */
    voiceNotesAsText: Boolean = false,
    /** The agent has no voice input: no dictation or voice-note buttons; Send stays in their place. */
    voiceEnabled: Boolean = true,
    /**
     * The agent's model takes audio (Antigravity): the mic records a voice note it hears. Off: only dictation (the
     * speech becomes text in the box), and an inactive Send where the mic was.
     */
    voiceNotesEnabled: Boolean = true,
    focusRequester: FocusRequester = remember { FocusRequester() },
    /** Messages sent while the agent was working, waiting to be delivered (card above the box). */
    messageQueue: ai.antigem.data.agent.queue.MessageQueueManager? = null,
    queuedMessages: List<ai.antigem.domain.model.QueuedMessage> = emptyList(),
    onSendQueuedNow: (String) -> Unit = {},
    onDeleteQueued: (String) -> Unit = {},
    /** Antigravity chats: start a live voice call with the agent (null = no call button). */
    onStartVoiceCall: (() -> Unit)? = null,
    /** A voice call is running (the call button lights up and opens it). */
    voiceCallActive: Boolean = false,
    /**
     * The text box fills the height it is given (pass a [modifier] with a weight): a big editor, with the buttons row
     * still at its bottom. Its button shows in the box's top-right corner from the third line of text on.
     */
    expanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    accessories: @Composable ColumnScope.() -> Unit = {},
    pickerVisible: Boolean = false,
    restoreEditor: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Audio recording & Speech-to-Text state
    var recordMode by remember { mutableStateOf(AudioRecordMode.VOICE_NOTE) }
    var isLiveDictating by remember { mutableStateOf(false) }
    var isDictationPaused by remember { mutableStateOf(false) }
    var baseTextBeforeDictation by remember { mutableStateOf("") }
    var originalDraft by remember { mutableStateOf<TextFieldValue?>(null) }
    var speechSession by remember { mutableIntStateOf(0) }
    var finalizedSpeech by remember { mutableStateOf("") }
    var pendingActionAfterPermission by remember { mutableStateOf<String?>(null) }

    var isRecordingAudio by remember { mutableStateOf(false) }
    var isRecordingPaused by remember { mutableStateOf(false) }
    var recordingDurationSeconds by remember { mutableIntStateOf(0) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var currentRecordingFile by remember { mutableStateOf<File?>(null) }
    var recordingJob by remember { mutableStateOf<Job?>(null) }
    val waveformAmplitudes = remember { mutableStateListOf<Float>() }

    // Stream live waveform amplitudes from AGY speech manager when active
    LaunchedEffect(isRecordingAudio, isLiveDictating, recordMode, speechManager) {
        if ((isRecordingAudio || isLiveDictating) && speechManager != null) {
            speechManager.latestAmplitude.collect { amp ->
                if (waveformAmplitudes.size >= 24) {
                    waveformAmplitudes.removeAt(0)
                }
                waveformAmplitudes.add(amp)
            }
        }
    }

    DisposableEffect(cascadeId, speechManager) {
        onDispose {
            speechSession++
            recordingJob?.cancel()
            pendingActionAfterPermission = null
            mediaRecorder?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            mediaRecorder = null
            currentRecordingFile?.delete()
            currentRecordingFile = null
            if (isRecordingAudio || isLiveDictating) speechManager?.cancelTranscriptionSession()
            isRecordingAudio = false
            isLiveDictating = false
            originalDraft = null
        }
    }

    fun startAudioRecording() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            return
        }

        // set until the recorder has started, so a failed prepare()/start() releases it
        var unstartedRecorder: MediaRecorder? = null
        try {
            val audioFile = File(context.cacheDir, "voice_note_${System.currentTimeMillis()}.m4a")
            currentRecordingFile = audioFile

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            unstartedRecorder = recorder

            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(audioFile.absolutePath)
            recorder.prepare()
            recorder.start()
            unstartedRecorder = null

            mediaRecorder = recorder
            isRecordingAudio = true
            isRecordingPaused = false
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            repeat(24) { waveformAmplitudes.add(0.08f) }

            recordingJob = coroutineScope.launch {
                var msElapsed = 0L
                while (isRecordingAudio && isActive) {
                    delay(50)
                    if (!isRecordingPaused) {
                        msElapsed += 50
                        if (msElapsed >= 1000) {
                            msElapsed -= 1000
                            recordingDurationSeconds++
                        }

                        val maxAmp = try {
                            recorder.maxAmplitude
                        } catch (_: Exception) { 0 }

                        val normalized = (maxAmp.toFloat() / 22000f).coerceIn(0f, 1f)
                        val target = (normalized * 0.92f + 0.08f).coerceIn(0.08f, 1f)

                        if (waveformAmplitudes.size >= 24) {
                            waveformAmplitudes.removeAt(0)
                        }
                        waveformAmplitudes.add(target)
                    } else {
                        if (waveformAmplitudes.size >= 24) {
                            waveformAmplitudes.removeAt(0)
                        }
                        val last = waveformAmplitudes.lastOrNull() ?: 0.08f
                        waveformAmplitudes.add((last * 0.85f).coerceAtLeast(0.08f))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("ChatInputBar", "Failed to start recording: ${e.message}")
            unstartedRecorder?.let { runCatching { it.release() } }
            Toast.makeText(context, L.components.chatInputBar.couldNotStartAudioRecording, Toast.LENGTH_SHORT).show()
        }
    }

    fun togglePauseAudioRecording() {
        if (recordMode == AudioRecordMode.TRANSCRIBE) {
            if (isRecordingPaused) speechManager?.resumeTranscriptionSession() else speechManager?.pauseTranscriptionSession()
            isRecordingPaused = !isRecordingPaused
            return
        }
        val rec = mediaRecorder ?: return
        try {
            if (isRecordingPaused) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    rec.resume()
                }
                isRecordingPaused = false
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    rec.pause()
                }
                isRecordingPaused = true
            }
        } catch (e: Exception) {
            Log.w("ChatInputBar", "Error toggling pause: ${e.message}")
        }
    }

    var startLiveDictationAction by remember { mutableStateOf<() -> Unit>({}) }
    var startAutoTranscribeAction by remember { mutableStateOf<() -> Unit>({}) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            when (pendingActionAfterPermission) {
                "LIVE_DICTATION" -> startLiveDictationAction()
                "AUTO_TRANSCRIBE" -> startAutoTranscribeAction()
                "AUDIO_RECORDING" -> startAudioRecording()
                else -> Unit
            }
        } else {
            Toast.makeText(context, L.components.chatInputBar.microphonePermissionRequiredForSpeech, Toast.LENGTH_SHORT).show()
        }
        pendingActionAfterPermission = null
    }

    fun triggerMicClick() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            startAudioRecording()
        } else {
            pendingActionAfterPermission = "AUDIO_RECORDING"
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun cancelAudioRecording() {
        speechSession++
        if (recordMode != AudioRecordMode.VOICE_NOTE) speechManager?.cancelTranscriptionSession()
        if (isLiveDictating) {
            originalDraft?.let { draft ->
                textFieldState.edit {
                    replace(0, length, draft.text)
                    selection = draft.selection
                }
            }
            isLiveDictating = false
            isDictationPaused = false
        }
        originalDraft = null
        val file = currentRecordingFile
        recordingJob?.cancel()
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        isRecordingAudio = false
        isRecordingPaused = false
        currentRecordingFile = null
        recordingDurationSeconds = 0
        waveformAmplitudes.clear()
        recordMode = AudioRecordMode.VOICE_NOTE
        file?.delete()
    }

    fun startLiveDictation() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            pendingActionAfterPermission = "LIVE_DICTATION"
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val sm = speechManager
        if (sm == null) {
            Toast.makeText(context, L.components.chatInputBar.speechServiceUnavailable, Toast.LENGTH_SHORT).show()
            return
        }

        val session = ++speechSession
        baseTextBeforeDictation = textFieldState.text.toString()
        originalDraft = TextFieldValue(baseTextBeforeDictation, textFieldState.selection)
        isLiveDictating = true
        isDictationPaused = false
        recordMode = AudioRecordMode.LIVE_DICTATION

        val selStart = textFieldState.selection.min.coerceIn(0, textFieldState.text.length)
        val selEnd = textFieldState.selection.max.coerceIn(0, textFieldState.text.length)
        val pre = textFieldState.text.substring(0, selStart)
        val post = textFieldState.text.substring(selEnd)

        sm.startTranscriptionSession(
            scope = coroutineScope,
            cascadeId = cascadeId,
            preCursorText = pre,
            postCursorText = post,
            onPartialText = partial@{ partial ->
                if (session != speechSession) return@partial
                val sep = if (baseTextBeforeDictation.isNotBlank() && !baseTextBeforeDictation.endsWith(" ")) " " else ""
                val combined = baseTextBeforeDictation + sep + partial
                textFieldState.setTextAndPlaceCursorAtEnd(combined)
            },
            onFinalText = finalResult@{ finalText ->
                if (session != speechSession) return@finalResult
                val sep = if (baseTextBeforeDictation.isNotBlank() && !baseTextBeforeDictation.endsWith(" ")) " " else ""
                val combined = baseTextBeforeDictation + sep + finalText
                textFieldState.setTextAndPlaceCursorAtEnd(combined)
                baseTextBeforeDictation = combined
            },
            onError = error@{ err ->
                if (session != speechSession) return@error
                Toast.makeText(context, L.components.chatInputBar.dictationErr(err), Toast.LENGTH_SHORT).show()
                isLiveDictating = false
                isDictationPaused = false
                recordMode = AudioRecordMode.VOICE_NOTE
            }
        )
    }
    startLiveDictationAction = { startLiveDictation() }

    fun stopLiveDictation() {
        // The field already shows every utterance (finals via onFinalText, the unfinished one via onPartialText), so
        // stop adds nothing; appending the stop text again duplicated it once the utterance had been finalized.
        speechSession++
        originalDraft = null
        speechManager?.stopTranscriptionSession()
        isLiveDictating = false
        isDictationPaused = false
        recordMode = AudioRecordMode.VOICE_NOTE
    }

    fun startAutoTranscribe() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            pendingActionAfterPermission = "AUTO_TRANSCRIBE"
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val sm = speechManager
        if (sm == null) {
            Toast.makeText(context, L.components.chatInputBar.speechServiceUnavailable, Toast.LENGTH_SHORT).show()
            return
        }

        val session = ++speechSession
        finalizedSpeech = ""
        baseTextBeforeDictation = textFieldState.text.toString()
        recordMode = AudioRecordMode.TRANSCRIBE
        isRecordingAudio = true
        isRecordingPaused = false
        recordingDurationSeconds = 0
        waveformAmplitudes.clear()
        repeat(24) { waveformAmplitudes.add(0.08f) }

        recordingJob = coroutineScope.launch {
            while (isRecordingAudio && isActive) {
                delay(1000)
                if (!isRecordingPaused) {
                    recordingDurationSeconds++
                }
            }
        }

        val selStart = textFieldState.selection.min.coerceIn(0, textFieldState.text.length)
        val selEnd = textFieldState.selection.max.coerceIn(0, textFieldState.text.length)
        val pre = textFieldState.text.substring(0, selStart)
        val post = textFieldState.text.substring(selEnd)

        sm.startTranscriptionSession(
            scope = coroutineScope,
            cascadeId = cascadeId,
            preCursorText = pre,
            postCursorText = post,
            onPartialText = { /* In auto transcribe mode, we finalize upon tapping stop */ },
            // Keep interim utterances out of the draft until the user accepts them.
            onFinalText = { text ->
                if (session == speechSession) finalizedSpeech = "$finalizedSpeech $text".trim()
            },
            onError = error@{ err ->
                if (session != speechSession) return@error
                Toast.makeText(context, L.components.chatInputBar.transcribeErr(err), Toast.LENGTH_SHORT).show()
                cancelAudioRecording()
            }
        )
    }
    startAutoTranscribeAction = { startAutoTranscribe() }

    val attachmentsBusy = isUploadingAttachment || attachmentProgress.isNotEmpty()
    val blocked = when {
        !isAuth -> L.components.chatInputBar.pleaseSignInFirstToSend
        attachmentsBusy -> L.components.chatInputBar.waitUntilTheAttachmentsAreReady
        attachments.any { it.reference && it.path.isBlank() } -> L.common.failed + " · " + L.common.retry
        isTranscribingAudio -> L.components.chatInputBar.transcribingAudioViaAgyHub
        !isOnline -> offlineMessage
        else -> null
    }
    val currentBlock by rememberUpdatedState(blocked)
    val submit by rememberUpdatedState(onSendMessage)
    fun sendDraft() {
        val reason = currentBlock
        if (reason != null) {
            Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
            return
        }
        if (isLiveDictating) stopLiveDictation()
        submit(textFieldState.text.toString().trim())
    }

    fun stopAudioRecording(andSend: Boolean) {
        val currentMode = recordMode
        val dur = recordingDurationSeconds
        recordingJob?.cancel()

        if (currentMode == AudioRecordMode.TRANSCRIBE) {
            val session = speechSession
            speechManager?.stopTranscriptionSession { tail ->
                if (session != speechSession) return@stopTranscriptionSession
                speechSession++
                val spoken = "$finalizedSpeech $tail".trim()
                if (spoken.isNotEmpty()) {
                    val draft = textFieldState.text.toString()
                    val sep = if (draft.isNotBlank() && !draft.endsWith(" ")) " " else ""
                    textFieldState.setTextAndPlaceCursorAtEnd(draft + sep + spoken)
                    if (andSend && draft == baseTextBeforeDictation) sendDraft()
                } else {
                    Toast.makeText(context, L.components.chatInputBar.noSpeechRecognized, Toast.LENGTH_SHORT).show()
                }
            }
            isRecordingAudio = false
            isRecordingPaused = false
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            recordMode = AudioRecordMode.VOICE_NOTE
            return
        }

        val file = currentRecordingFile
        val stopped = try {
            mediaRecorder?.stop()
            true
        } catch (e: Exception) {
            Log.w("ChatInputBar", "Error stopping recorder: ${e.message}")
            false
        } finally {
            runCatching { mediaRecorder?.release() }
            mediaRecorder = null
            isRecordingAudio = false
            isRecordingPaused = false
            currentRecordingFile = null
            recordingDurationSeconds = 0
            waveformAmplitudes.clear()
            recordMode = AudioRecordMode.VOICE_NOTE
        }

        if (stopped && file != null && file.exists() && file.length() > 0) {
            val att = ChatAttachment(
                id = UUID.randomUUID().toString(),
                name = "Voice Note (${formatAudioDuration(dur)})",
                path = file.absolutePath,
                isAudio = true,
                durationSeconds = dur,
                size = file.length(),
                mimeType = "audio/mp4"
            )

            onAddAttachment(att)
            if (andSend) sendDraft()
        } else {
            file?.delete()
            Toast.makeText(context, L.components.chatInputBar.recordVoiceNote + " · " + L.common.failed, Toast.LENGTH_SHORT).show()
        }
    }

    // derived, so the bar redraws only when the box turns empty / non-empty, not on every key press
    val hasText by remember(textFieldState) { derivedStateOf { textFieldState.text.isNotBlank() } }
    val canSend = hasText || attachments.isNotEmpty()
    val appQueue = messageQueue?.view?.collectAsState()?.value
    val queueEnabled = messageQueue?.settings?.collectAsState()?.value?.enabled == true
    val steerableDraft by remember(textFieldState) { derivedStateOf { canSteerMessage(textFieldState.text) } }
    val steering = messageQueue?.canSteerFromComposer?.collectAsState()?.value == true && steerableDraft
    val addingToQueue = queueEnabled && !steering && (isStreaming || isBackgroundActive || appQueue != null)
    val familyColor = if (selectedModel.family == ModelFamily.CLAUDE) ClaudeTerracotta else GeminiBlue
    val voice = isRecordingAudio || isLiveDictating || isTranscribingAudio
    val cancelPress = remember { MutableInteractionSource() }
    val cancelling by cancelPress.collectIsPressedAsState()
    val paste = remember(onPasteUris) { onPasteUris?.let { Modifier.pastedFilesReceiver(it) } ?: Modifier }
    val action = when {
        canSend && addingToQueue -> ComposerAction.Queue
        canSend -> ComposerAction.Send
        isStreaming -> ComposerAction.Stop
        !voiceEnabled || !voiceNotesEnabled || voice -> ComposerAction.Inactive
        voiceNotesAsText -> ComposerAction.Transcribe
        else -> ComposerAction.Record
    }
    LaunchedEffect(isRecordingAudio) { if (isRecordingAudio && expanded) onExpandedChange(false) }

    val overlays = LocalChatOverlays.current
    DisposableEffect(overlays) {
        onDispose { overlays?.inputHeightPx = 0 }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Share one bounded area for notices, pending decisions, files and both kinds
        // of queue. The field and its action row never scroll away with this column.
        val editorReserve = if (isLiveDictating) 192.dp else 144.dp
        val accessoryLimit = minOf(maxHeight * .60f, (maxHeight - editorReserve).coerceAtLeast(0.dp))
        val accessoryScroll = key(cascadeId) { rememberScrollState() }
        Column(Modifier.fillMaxWidth().then(if (expanded) Modifier.fillMaxHeight() else Modifier)) {
            // Keep the footer measured so opening / never moves the feed or the
            // editor. Covered controls (including the agent picker) cannot be tapped.
            val accessoriesVisible = overlays?.dismissSlash == null
            Column(
                Modifier.fillMaxWidth().heightIn(max = accessoryLimit)
                    .hiddenWhileOffscreen(accessoriesVisible)
                    .layout { measurable, constraints ->
                        val child = measurable.measure(constraints)
                        layout(child.width, child.height) {
                            if (accessoriesVisible) child.place(0, 0)
                        }
                    }
                    .verticalScroll(accessoryScroll)
            ) {
                accessories()
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    if (isTranscribingAudio) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(L.components.chatInputBar.transcribingAudioViaAgyHub, style = ChatType.subtitle,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = attachments.isNotEmpty() || isUploadingAttachment,
                        enter = fadeIn(tween(180)) + expandVertically(
                            spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), Alignment.Bottom
                        ),
                        exit = fadeOut(tween(120)) + shrinkVertically(
                            spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium), Alignment.Bottom
                        )
                    ) {
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            ComposerAttachments(attachments, isUploadingAttachment, attachmentProgress,
                                onRemoveAttachment, onRetryAttachment, selectedModel, onOpenModelSelector)
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = messageQueue != null && appQueue != null,
                        enter = queueEnter(), exit = queueExit()
                    ) {
                        if (messageQueue != null && appQueue != null) AppQueueCard(messageQueue, appQueue, queueEnabled)
                    }
                    QueuedMessagesCard(queuedMessages, onSendQueuedNow, onDeleteQueued)
                }
            }
            val gap = if (appQueue != null || queuedMessages.isNotEmpty() || attachments.isNotEmpty()) 8.dp else 14.dp
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = expanded)
                    .onSizeChanged { overlays?.inputHeightPx = it.height }
                    .padding(start = 14.dp, end = 14.dp, top = gap, bottom = 10.dp)
                    .composerPanel(voice, cancelling)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (isRecordingAudio) {
                    RecordingControls(
                        recordingDurationSeconds, waveformAmplitudes, isRecordingPaused,
                        recordMode == AudioRecordMode.TRANSCRIBE, cancelPress,
                        onPause = ::togglePauseAudioRecording, onCancel = ::cancelAudioRecording,
                        onAttach = { stopAudioRecording(andSend = false) },
                        onSend = { stopAudioRecording(andSend = true) },
                        onStopAgent = if (isStreaming) onStopStreaming else null
                    )
                } else {
                    if (isLiveDictating) {
                        Row(Modifier.fillMaxWidth().heightIn(max = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (isDictationPaused) L.components.chatInputBar.dictationPausedTapResumeToSpeak
                                else L.components.chatInputBar.listeningSpeakNow,
                                style = ChatType.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (isDictationPaused) AppColors.warning else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f).padding(start = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }
                            )
                            IconButton(onClick = {
                                if (isDictationPaused) speechManager?.resumeTranscriptionSession()
                                else speechManager?.pauseTranscriptionSession()
                                isDictationPaused = !isDictationPaused
                            }) {
                                Icon(if (isDictationPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    if (isDictationPaused) L.components.chatInputBar.resume else L.common.pause)
                            }
                            IconButton(onClick = ::cancelAudioRecording, interactionSource = cancelPress) {
                                Icon(Icons.Outlined.Close, L.components.chatInputBar.cancelRecording, tint = MaterialTheme.colorScheme.error)
                            }
                            IconButton(onClick = ::stopLiveDictation) {
                                Icon(Icons.Default.Stop, L.components.chatInputBar.stopDictation)
                            }
                        }
                    }
                    ComposerEditor(
                        state = textFieldState, hint = L.components.chatInputBar.replyToValue(agent.label()),
                        requester = focusRequester, paste = paste, expanded = expanded, onExpandedChange = onExpandedChange,
                        voice = voice, cancelling = cancelling, pickerVisible = pickerVisible, restoreEditor = restoreEditor,
                        modifier = Modifier.weight(1f, fill = expanded)
                    )
                    val sending = action == ComposerAction.Send || action == ComposerAction.Queue
                    ComposerActions(
                        name = selectedModel.displayName, quota = quota, familyColor = familyColor,
                        onModel = onOpenModelSelector, onAttach = onAttachClick,
                        onCall = onStartVoiceCall.takeUnless { isLiveDictating }, callActive = voiceCallActive,
                        onDictate = if (voiceEnabled && !isStreaming && !voice) ::startLiveDictation else null,
                        action = action,
                        blocked = if (!sending) null else blocked ?: L.chat.screen.chooseApiModel.takeIf { needsApiModel },
                        warning = sending && (isBackgroundActive || (isStreaming && !addingToQueue && !steering)),
                        separateStop = isStreaming && canSend, onStop = onStopStreaming,
                        onSuggestPlan = { text ->
                            textFieldState.edit {
                                insert(0, text)
                            }
                        },
                        onPrimary = {
                            when (action) {
                                ComposerAction.Stop -> onStopStreaming()
                                ComposerAction.Send, ComposerAction.Queue -> sendDraft()
                                ComposerAction.Record -> {
                                    recordMode = AudioRecordMode.VOICE_NOTE
                                    triggerMicClick()
                                }
                                ComposerAction.Transcribe -> startAutoTranscribe()
                                ComposerAction.Inactive -> Unit
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingControls(
    seconds: Int,
    amplitudes: List<Float>,
    paused: Boolean,
    transcribe: Boolean,
    cancelPress: MutableInteractionSource,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onAttach: () -> Unit,
    onSend: () -> Unit,
    onStopAgent: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val pulse = if (!paused && (scale?.scaleFactor ?: 1f) > 0f) {
        rememberInfiniteTransition(label = "Recording").animateFloat(
            .25f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "Recording dot"
        ).value
    } else 1f
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(9.dp).background(if (paused) AppColors.warning else colors.error.copy(alpha = pulse), CircleShape)
            .semantics {
                contentDescription = if (paused) L.components.a11y.recordingPaused else L.components.a11y.recording
                liveRegion = LiveRegionMode.Polite
            })
        Text(formatAudioDuration(seconds), fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        if (transcribe) Icon(Icons.Rounded.GraphicEq, L.components.chatInputBar.transcribe, tint = colors.primary)
        LiveAudioWaveform(amplitudes, paused, Modifier.weight(1f).height(26.dp).clip(CircleShape).clearAndSetSemantics { },
            barColor = if (paused) AppColors.warning else colors.primary)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onCancel, Modifier.weight(1f), interactionSource = cancelPress) {
            Icon(Icons.Outlined.Close, L.components.chatInputBar.cancelRecording, tint = colors.error)
        }
        IconButton(onPause, Modifier.weight(1f)) {
            Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                if (paused) L.components.chatInputBar.resume else L.common.pause)
        }
        IconButton(onAttach, Modifier.weight(1f)) {
            Icon(Icons.Default.Stop, L.components.chatInputBar.stopAttach)
        }
        if (onStopAgent != null) {
            ComposerButton(ComposerAction.Stop, null, false, Modifier.weight(1f).height(48.dp), onStopAgent)
        }
        IconButton(onSend, Modifier.weight(1f)) {
            Box(Modifier.size(32.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.ArrowUpward, L.components.chatInputBar.sendVoiceNote, Modifier.size(18.dp), tint = colors.onPrimary)
            }
        }
    }
}

enum class AudioRecordMode { VOICE_NOTE, TRANSCRIBE, LIVE_DICTATION }
