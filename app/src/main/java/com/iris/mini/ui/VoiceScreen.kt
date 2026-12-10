package com.iris.mini.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Animatable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.mini.R
import com.iris.mini.data.Prefs
import com.iris.mini.presence.PresenceObserver
import com.iris.mini.presence.Signals
import com.iris.mini.tools.BatteryGuide
import com.iris.mini.tools.Workspace
import com.iris.mini.voice.LocalRouter
import com.iris.mini.voice.OfflineVoice
import com.iris.mini.voice.OrbAiBridge
import com.iris.mini.voice.OrbLiveVoiceEngine
import com.iris.mini.voice.SessionBus
import com.iris.mini.voice.VoiceSessionService
import com.iris.mini.voice.WakeWordService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun VoiceScreen() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val state by SessionBus.state.collectAsStateWithLifecycle()
    val activity by SessionBus.activity.collectAsStateWithLifecycle()
    val status by SessionBus.status.collectAsStateWithLifecycle()
    val activeToolLabel by SessionBus.activeToolLabel.collectAsStateWithLifecycle()
    val speakerAmplitude by SessionBus.amplitude.collectAsStateWithLifecycle()
    val micAmplitude by SessionBus.micAmplitude.collectAsStateWithLifecycle()
    val canSendText by SessionBus.canSendText.collectAsStateWithLifecycle()
    val connectionHealth by SessionBus.connectionHealth.collectAsStateWithLifecycle()
    val lastSuccessPulseMs by SessionBus.lastSuccessPulseMs.collectAsStateWithLifecycle()
    val aiEmotionEvent by SessionBus.aiEmotion.collectAsStateWithLifecycle()
    val messages by SessionBus.messages.collectAsStateWithLifecycle()
    val pending by SessionBus.pending.collectAsStateWithLifecycle()
    val wakeWordActive by SessionBus.wakeWordActive.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var showPowers by remember { mutableStateOf(false) }
    var showAudit by remember { mutableStateOf(false) }
    var showSelfCheck by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var showPresence by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }
    var showScreenAsk by remember { mutableStateOf(false) }
    var showRoutines by remember { mutableStateOf(false) }
    var showBatteryCard by remember { mutableStateOf(BatteryGuide.showFirstRunCard(context)) }
    var activeQuickAction by remember { mutableStateOf<QuickActionType?>(null) }
    var showTranscript by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var hasCredentials by remember { mutableStateOf(prefs.hasCredentials()) }
    var hasRelayUrl by remember { mutableStateOf(prefs.serverUrl.isNotBlank()) }
    var workspaceLabel by remember { mutableStateOf(Workspace.label(context)) }
    var offlineBusy by remember { mutableStateOf(false) }
    var orbEmotion by remember { mutableStateOf(OrbEmotion.Calm) }
    var emotionStamp by remember { mutableLongStateOf(0L) }

    val reactionJobHolder = remember { arrayOfNulls<Job>(1) }
    var lastSpokenAtMs by remember { mutableLongStateOf(0L) }
    var lastSpokenEmotion by remember { mutableStateOf<OrbEmotion?>(null) }

    val offlineVoice = remember(context) { OfflineVoice(context) }
    val orbLiveVoice = remember(context) { OrbLiveVoiceEngine(context, prefs, scope) }
    val orbReaction by orbLiveVoice.reaction.collectAsStateWithLifecycle()
    val orbVoiceMuted by orbLiveVoice.muted.collectAsStateWithLifecycle()
    val orbVoiceAmplitude by orbLiveVoice.amplitude.collectAsStateWithLifecycle()
    val orbAiEmotionEvent by orbLiveVoice.aiEmotion.collectAsStateWithLifecycle()
    val presenceObserving by PresenceObserver.observing.collectAsStateWithLifecycle()

    fun startPresenceIfAllowed(): Boolean = PresenceObserver.start(context, scope) { nudgePrompt ->
        if (prefs.hasCredentials() && SessionBus.state.value == SessionBus.State.Idle && !offlineBusy) {
            orbLiveVoice.sendIdleChat(userMessage = nudgePrompt, currentOrbEmotion = orbEmotion)
        }
    }

    LaunchedEffect(Unit) {
        if (prefs.presenceEnabled && Signals.hasUsageAccess(context)) {
            startPresenceIfAllowed()
        }
    }

    DisposableEffect(offlineVoice, orbLiveVoice) {
        SessionBus.sendOrbPhoto = { jpeg, prompt ->
            orbLiveVoice.sendPhoto(jpeg = jpeg, prompt = prompt, currentOrbEmotion = orbEmotion)
        }
        onDispose {
            SessionBus.sendOrbPhoto = null
            PresenceObserver.stop()
            reactionJobHolder[0]?.cancel()
            orbLiveVoice.disconnect(clearBubble = true)
            offlineVoice.shutdown()
        }
    }

    val running = state == SessionBus.State.Live || state == SessionBus.State.Connecting
    val effectiveActivity = if (offlineBusy && !running) SessionBus.Activity.Listening else activity
    val orbInteractive = !offlineBusy &&
        effectiveActivity != SessionBus.Activity.Error &&
        effectiveActivity != SessionBus.Activity.Connecting
    val activeEmotion = if (effectiveActivity != SessionBus.Activity.Error &&
        effectiveActivity != SessionBus.Activity.Connecting
    ) {
        orbEmotion
    } else {
        OrbEmotion.Calm
    }
    val effectiveAudio = when {
        effectiveActivity == SessionBus.Activity.Speaking -> speakerAmplitude
        effectiveActivity == SessionBus.Activity.Listening -> micAmplitude
        orbVoiceAmplitude > 0.005f -> orbVoiceAmplitude
        else -> 0f
    }

    // Receive bidirectional AI emotion morphs from active full-mic Gemini Live (`express_emotion`)
    LaunchedEffect(aiEmotionEvent) {
        val ev = aiEmotionEvent ?: return@LaunchedEffect
        val parsed = OrbAiBridge.parseEmotion(ev.emotionName) ?: return@LaunchedEffect
        orbEmotion = parsed
        emotionStamp = ev.timestampMs
    }

    // Receive bidirectional AI emotion morphs from idle speaker-only Gemini Live orb engine
    LaunchedEffect(orbAiEmotionEvent) {
        val ev = orbAiEmotionEvent ?: return@LaunchedEffect
        val parsed = OrbAiBridge.parseEmotion(ev.emotionName) ?: return@LaunchedEffect
        orbEmotion = parsed
        emotionStamp = ev.timestampMs
    }

    // Stop idle orb Live socket cleanly when a full mic voice or offline session starts
    LaunchedEffect(running, offlineBusy) {
        if (running || offlineBusy) {
            reactionJobHolder[0]?.cancel()
            orbLiveVoice.disconnect(clearBubble = true)
            offlineVoice.stopSpeaking()
            orbEmotion = OrbEmotion.Calm
            SessionBus.clearAiEmotion()
        }
    }

    // Gently decay playful / AI emotions back to Calm after their natural duration
    LaunchedEffect(orbEmotion, emotionStamp) {
        if (orbEmotion != OrbEmotion.Calm && orbEmotion.durationMs > 0L) {
            delay(orbEmotion.durationMs)
            orbEmotion = OrbEmotion.Calm
            orbLiveVoice.clearReactionIfNotSpeaking()
        }
    }

    // Draw-phase ambient backdrop colors (read ONLY inside drawBehind -> zero root recompositions!)
    val ambientGlowPrimary = remember { Animatable(IrisGreen) }
    val ambientGlowSecondary = remember { Animatable(IrisGreenDeep) }
    LaunchedEffect(activeEmotion) {
        launch {
            ambientGlowPrimary.animateTo(activeEmotion.primaryColor, animationSpec = tween(320))
        }
        launch {
            ambientGlowSecondary.animateTo(
                if (activeEmotion == OrbEmotion.Calm) IrisGreenDeep else activeEmotion.secondaryColor,
                animationSpec = tween(320),
            )
        }
    }

    BackHandler(enabled = showTranscript) {
        showTranscript = false
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO]
            ?: hasPermission(context, Manifest.permission.RECORD_AUDIO)
        if (micGranted) {
            VoiceSessionService.start(context)
        } else {
            SessionBus.set(
                SessionBus.State.Error,
                "Microphone permission denied.",
                SessionBus.Activity.Error,
            )
            SessionBus.note("Microphone permission denied. Local typed commands still work.")
        }
    }

    val offlineMicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            offlineVoice.prepare()
            offlineBusy = true
            SessionBus.note("Listening offline…")
            offlineVoice.listen(
                onResult = { heard ->
                    offlineBusy = false
                    SessionBus.append(SessionBus.Role.USER, heard)
                    SessionBus.finishTurn()
                    scope.launch {
                        val answer = withContext(Dispatchers.IO) { LocalRouter.route(context, heard) }
                        if (answer != null) {
                            SessionBus.append(SessionBus.Role.AGENT, answer.text)
                            SessionBus.finishTurn()
                            if (answer.ok) SessionBus.triggerSuccessPulse()
                            offlineVoice.speak(answer.text)
                        } else {
                            SessionBus.note(LocalRouter.fallbackMessage())
                        }
                    }
                },
                onError = { msg ->
                    offlineBusy = false
                    SessionBus.note(msg)
                },
            )
        } else {
            scope.launch { snackbarHostState.showSnackbar("Microphone permission is needed for offline voice.") }
        }
    }

    val workspaceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val kept = Workspace.set(context, uri)
            workspaceLabel = Workspace.label(context)
            val note = if (kept) "Workspace set to \"$workspaceLabel\"."
            else "Android did not keep access to that folder."
            SessionBus.note(note)
            scope.launch { snackbarHostState.showSnackbar(note) }
        }
    }

    val extraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants.values.any { it }
        val note = if (granted) "Permission granted." else "Permission denied."
        SessionBus.note(note)
        scope.launch { snackbarHostState.showSnackbar(note) }
    }

    fun askOffline() {
        if (offlineBusy) {
            offlineVoice.stopListening()
            offlineBusy = false
            return
        }
        if (!hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
            offlineMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        offlineVoice.prepare()
        offlineBusy = true
        SessionBus.note("Listening offline…")
        offlineVoice.listen(
            onResult = { heard ->
                offlineBusy = false
                SessionBus.append(SessionBus.Role.USER, heard)
                SessionBus.finishTurn()
                scope.launch {
                    val answer = withContext(Dispatchers.IO) { LocalRouter.route(context, heard) }
                    if (answer != null) {
                        SessionBus.append(SessionBus.Role.AGENT, answer.text)
                        SessionBus.finishTurn()
                        if (answer.ok) SessionBus.triggerSuccessPulse()
                        offlineVoice.speak(answer.text)
                    } else {
                        SessionBus.note(LocalRouter.fallbackMessage())
                    }
                }
            },
            onError = { msg ->
                offlineBusy = false
                SessionBus.note(msg)
            },
        )
    }

    fun beginSession() {
        if (!prefs.hasCredentials()) {
            showSettings = true
            scope.launch {
                snackbarHostState.showSnackbar("Add a Gemini API key or Relay URL in Settings to start.")
            }
            return
        }
        val needed = buildList {
            if (!hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            VoiceSessionService.start(context)
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    fun handleOrbGesture(
        emotion: OrbEmotion,
        gestureDesc: String,
        bypassCooldown: Boolean = false,
    ) {
        orbEmotion = emotion
        emotionStamp = System.currentTimeMillis()

        // Coalesce multi-tap sequences (~260ms) unless this is a direct wall-shatter impact
        reactionJobHolder[0]?.cancel()
        reactionJobHolder[0] = scope.launch {
            if (!bypassCooldown) {
                delay(260L)
            }
            val now = System.currentTimeMillis()
            val sameEmotion = lastSpokenEmotion == emotion
            val cooldownMs = if (sameEmotion) 4_500L else 2_200L
            if (!bypassCooldown && now - lastSpokenAtMs < cooldownMs) return@launch

            if (running && canSendText) {
                val cueSender = SessionBus.sendOrbGestureCue ?: return@launch
                lastSpokenAtMs = now
                lastSpokenEmotion = emotion
                cueSender("[Orb touch] The user just $gestureDesc.")
                return@launch
            }

            if (offlineBusy) return@launch

            lastSpokenAtMs = now
            lastSpokenEmotion = emotion
            orbLiveVoice.reactToOrbTouch(emotion = emotion, gestureDescription = gestureDesc)
        }
    }

    val orbController = rememberOrbCrystalController(
        activity = effectiveActivity,
        audioAmplitude = effectiveAudio,
        lastSuccessPulseMs = lastSuccessPulseMs,
        emotion = activeEmotion,
        interactive = orbInteractive,
        visible = !showTranscript,
        onOrbShattered = { wallName, shatteredEmotion ->
            // Automatically reform back into the natural calm emerald crystal orb while IRIS reacts aloud
            val shapeLabel = shatteredEmotion.shape.name.lowercase()
            handleOrbGesture(
                emotion = OrbEmotion.Calm,
                gestureDesc = "grabbed and flung your glowing $shapeLabel crystal orb straight into the $wallName of their phone, shattering your crystals everywhere before they magnetically swirl back together into your natural orb",
                bypassCooldown = true,
            )
        },
    )

    fun submitTypedPrompt(rawText: String) {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return
        val liveSend = SessionBus.sendText
        if (canSendText && liveSend != null) {
            liveSend(cleaned)
        } else if (prefs.hasCredentials()) {
            // Always use Gemini Live 24kHz neural voice + all real tools when configured (never robotic Android TTS)
            SessionBus.append(SessionBus.Role.USER, cleaned)
            SessionBus.finishTurn()
            reactionJobHolder[0]?.cancel()
            orbLiveVoice.sendIdleChat(userMessage = cleaned, currentOrbEmotion = orbEmotion)
        } else {
            // No API key configured: fall back to offline LocalRouter
            SessionBus.append(SessionBus.Role.USER, cleaned)
            SessionBus.finishTurn()
            scope.launch {
                val answer = withContext(Dispatchers.IO) { LocalRouter.route(context, cleaned) }
                if (answer != null) {
                    SessionBus.append(SessionBus.Role.AGENT, answer.text)
                    SessionBus.finishTurn()
                    if (answer.ok) SessionBus.triggerSuccessPulse()
                    offlineVoice.speak(answer.text)
                } else {
                    val fallback = LocalRouter.fallbackMessage()
                    SessionBus.note(fallback)
                    snackbarHostState.showSnackbar("Add a Gemini API key in Settings to chat with IRIS.")
                }
            }
        }
    }

    fun submitDraft() {
        val cleaned = draft.trim()
        if (cleaned.isEmpty()) return
        draft = ""
        submitTypedPrompt(cleaned)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IrisBackground)
            .drawBehind {
                // Restrained ambient atmospheric light behind the orb, tinting gently in draw phase only
                val upperAlpha = if (activeEmotion == OrbEmotion.Calm) 0.08f else 0.13f
                val midAlpha = if (activeEmotion == OrbEmotion.Calm) 0.04f else 0.055f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to ambientGlowPrimary.value.copy(alpha = upperAlpha),
                        0.55f to ambientGlowSecondary.value.copy(alpha = midAlpha),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.5f, size.height * 0.34f),
                        radius = size.width * 0.82f,
                    ),
                    radius = size.width * 0.82f,
                    center = Offset(size.width * 0.5f, size.height * 0.34f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to IrisGreenDeep.copy(alpha = 0.14f),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.5f, size.height * 0.96f),
                        radius = size.width * 0.72f,
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.5f, size.height * 0.96f),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
        ) {
            IrisHeader(
                state = state,
                connectionHealth = connectionHealth,
                hasRelayUrl = hasRelayUrl,
                orbLiveActive = orbReaction is OrbReactionState.Speaking,
                orbConnecting = orbReaction is OrbReactionState.Connecting,
                presenceObserving = presenceObserving,
                onOpenSelfCheck = { showSelfCheck = true },
                onOpenSkills = { showPowers = true },
                onOpenAudit = { showAudit = true },
                onOpenSettings = { showSettings = true },
                modifier = Modifier.padding(top = 10.dp),
            )

            HomeOrbContent(
                orbController = orbController,
                activity = effectiveActivity,
                emotion = activeEmotion,
                orbInteractive = orbInteractive,
                orbReaction = orbReaction,
                orbVoiceMuted = orbVoiceMuted,
                status = if (offlineBusy && !running) "Listening offline…" else status,
                activeToolLabel = activeToolLabel,
                hasCredentials = hasCredentials,
                latestMessage = messages.lastOrNull { it.role != SessionBus.Role.SYSTEM },
                offlineBusy = offlineBusy,
                showBatteryCard = showBatteryCard,
                onOpenBatterySettings = {
                    BatteryGuide.openBatterySettings(context)
                    showBatteryCard = BatteryGuide.showFirstRunCard(context)
                },
                onDismissBatteryCard = {
                    prefs.batteryGuideDone = true
                    showBatteryCard = false
                },
                onEmotionChanged = { next ->
                    if (orbInteractive) {
                        orbEmotion = next
                        emotionStamp = System.currentTimeMillis()
                    }
                },
                onGestureTriggered = { next, desc ->
                    if (orbInteractive) {
                        handleOrbGesture(next, desc)
                    }
                },
                onToggleOrbMute = {
                    orbLiveVoice.toggleMute()
                },
                onOpenSettings = { showSettings = true },
                onAskOffline = { askOffline() },
                onOpenTranscript = { showTranscript = true },
                onSelectQuickAction = { activeQuickAction = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            VoiceInteractionRow(
                running = running,
                activity = effectiveActivity,
                audioAmplitude = effectiveAudio,
                transcriptOpen = showTranscript,
                hasMessages = messages.isNotEmpty(),
                onFocusKeyboard = {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                },
                onOpenCamera = { showCamera = true },
                onToggleVoice = {
                    if (running) {
                        VoiceSessionService.stop(context)
                    } else {
                        beginSession()
                    }
                },
                onOpenScreenAsk = { showScreenAsk = true },
                onToggleTranscript = { showTranscript = !showTranscript },
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )

            MessageComposer(
                draft = draft,
                liveReady = canSendText,
                focusRequester = focusRequester,
                onDraftChange = { draft = it },
                onFocused = {
                    if (!running && !offlineBusy && hasCredentials) {
                        orbLiveVoice.prewarm()
                    }
                },
                onSend = { submitDraft() },
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        // Full-screen touch-transparent crystal stage: unclipped so flung orbs strike real phone walls
        if (!showTranscript) {
            LivingCrystalStageCanvas(
                controller = orbController,
                activity = effectiveActivity,
                emotion = activeEmotion,
                modifier = Modifier.fillMaxSize(),
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 76.dp, start = 16.dp, end = 16.dp),
        )
    }

    // Destructive tool approval dialog (write_file / call_contact)
    pending?.let { confirmation ->
        AlertDialog(
            onDismissRequest = { SessionBus.resolveConfirmation(false) },
            containerColor = IrisSurface,
            title = {
                Text(
                    text = "Approve ${confirmation.tool}?",
                    color = IrisText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(confirmation.summary, color = IrisText, fontSize = 14.sp, lineHeight = 20.sp)
                    Text(
                        text = "Nothing happens until you tap Allow.",
                        color = IrisMuted,
                        fontSize = 11.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { SessionBus.resolveConfirmation(true) },
                    modifier = Modifier.testTag("confirm_tool_allow"),
                ) {
                    Text("Allow", color = IrisGreen, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { SessionBus.resolveConfirmation(false) },
                    modifier = Modifier.testTag("confirm_tool_deny"),
                ) {
                    Text("Deny", color = IrisError)
                }
            },
        )
    }

    if (showSettings) {
        SettingsSheet(
            prefs = prefs,
            workspaceLabel = workspaceLabel,
            onPickWorkspace = { workspaceLauncher.launch(null) },
            onClearWorkspace = {
                Workspace.clear(context)
                workspaceLabel = Workspace.label(context)
            },
            onRequestPermission = { perm -> extraPermissionLauncher.launch(arrayOf(perm)) },
            onOpenPowers = { showPowers = true },
            onOpenAuditLog = { showAudit = true },
            onOpenSelfCheck = { showSelfCheck = true },
            onOpenMemory = { showMemory = true },
            onOpenPresence = { showPresence = true },
            onDismiss = { showSettings = false },
            onSaved = { feedback ->
                hasCredentials = prefs.hasCredentials()
                hasRelayUrl = prefs.serverUrl.isNotBlank()
                workspaceLabel = Workspace.label(context)
                orbLiveVoice.onSettingsUpdated()
                showSettings = false
                scope.launch { snackbarHostState.showSnackbar(feedback) }
            },
        )
    }

    if (showPowers) {
        PowersSheet(
            onDismiss = { showPowers = false },
            onSkillOutput = { result ->
                scope.launch { snackbarHostState.showSnackbar(result.take(120)) }
            },
        )
    }

    if (showAudit) {
        AuditLogSheet(onDismiss = { showAudit = false })
    }

    if (showSelfCheck) {
        SelfCheckSheet(
            onDiagnose = { prompt ->
                submitTypedPrompt(prompt)
            },
            onDismiss = { showSelfCheck = false },
        )
    }

    if (showMemory) {
        MemorySheet(
            onFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showMemory = false },
        )
    }

    if (showPresence) {
        PresenceSheet(
            prefs = prefs,
            onTogglePresence = { wantOn ->
                if (wantOn) {
                    startPresenceIfAllowed()
                } else {
                    PresenceObserver.stop()
                    false
                }
            },
            onFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showPresence = false },
        )
    }

    if (showTranscript) {
        TranscriptSheet(
            liveMessages = messages,
            onFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showTranscript = false },
        )
    }

    if (showCamera) {
        val visionReady = (running && canSendText) || hasCredentials
        CameraSheet(
            sessionLive = visionReady,
            onPhotoReady = { jpeg, prompt ->
                val liveSender = SessionBus.sendPhoto
                val sent = if (running && canSendText && liveSender != null) {
                    liveSender(jpeg, prompt)
                } else {
                    orbLiveVoice.sendPhoto(jpeg = jpeg, prompt = prompt, currentOrbEmotion = orbEmotion)
                }
                if (sent) {
                    scope.launch { snackbarHostState.showSnackbar("Photo sent to IRIS.") }
                } else {
                    scope.launch { snackbarHostState.showSnackbar("Add a Gemini API key in Settings to ask with a photo.") }
                }
            },
            onError = { err ->
                scope.launch { snackbarHostState.showSnackbar(err) }
            },
            onDismiss = { showCamera = false },
        )
    }

    if (showScreenAsk) {
        val visionReady = (running && canSendText) || hasCredentials
        ScreenAskSheet(
            sessionLive = visionReady,
            onMessage = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showScreenAsk = false },
        )
    }

    if (showRoutines) {
        RoutinesSheet(
            onFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showRoutines = false },
        )
    }

    activeQuickAction?.let { action ->
        QuickActionSheet(
            action = action,
            onDismiss = { activeQuickAction = null },
            onOpenPowers = { showPowers = true },
            onOpenRoutines = { showRoutines = true },
            onOpenScreenAsk = { showScreenAsk = true },
            onOpenSelfCheck = { showSelfCheck = true },
            onOpenMemory = { showMemory = true },
            onOpenPresence = { showPresence = true },
            wakeWordActive = wakeWordActive,
            onToggleWakeWord = {
                if (wakeWordActive) {
                    prefs.wakeWordEnabled = false
                    WakeWordService.stop(context)
                    scope.launch { snackbarHostState.showSnackbar("Hey IRIS wake word turned off.") }
                } else if (!hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
                    extraPermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                } else {
                    prefs.wakeWordEnabled = true
                    WakeWordService.start(context)
                    scope.launch { snackbarHostState.showSnackbar("Hey IRIS wake word started.") }
                }
            },
            onToolResult = { result ->
                scope.launch { snackbarHostState.showSnackbar(result) }
            },
        )
    }
}

@Composable
private fun IrisHeader(
    state: SessionBus.State,
    connectionHealth: SessionBus.ConnectionHealth,
    hasRelayUrl: Boolean,
    orbLiveActive: Boolean,
    orbConnecting: Boolean,
    presenceObserving: Boolean,
    onOpenSelfCheck: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.brand_title),
                color = IrisText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.brand_subtitle),
                color = IrisMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.6.sp,
            )
            Spacer(Modifier.height(6.dp))
            ConnectionStatusLine(
                state = state,
                health = connectionHealth,
                hasRelayUrl = hasRelayUrl,
                orbLiveActive = orbLiveActive,
                orbConnecting = orbConnecting,
                presenceObserving = presenceObserving,
            )
        }

        Spacer(Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .testTag("header_self_check_button")
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(IrisSurface.copy(alpha = 0.72f))
                    .border(1.dp, IrisStroke, CircleShape)
                    .clickable(onClick = onOpenSelfCheck)
                    .padding(9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = IrisIcons.SelfCheck,
                    contentDescription = "Self-Check",
                    tint = IrisTurquoise,
                    modifier = Modifier.size(15.dp),
                )
            }
            HeaderPillButton(
                label = "Skills",
                onClick = onOpenSkills,
                modifier = Modifier.testTag("header_skills_button"),
            )
            HeaderPillButton(
                label = "Log",
                onClick = onOpenAudit,
                modifier = Modifier.testTag("header_audit_button"),
            )
            Row(
                modifier = Modifier
                    .testTag("settings_button")
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(IrisSurface)
                    .border(1.dp, IrisStroke, RoundedCornerShape(50))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = IrisIcons.Settings,
                    contentDescription = stringResource(R.string.action_settings),
                    tint = IrisGreen,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.action_settings),
                    color = IrisText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun HeaderPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(IrisSurface.copy(alpha = 0.72f))
            .border(1.dp, IrisStroke, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = IrisMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ConnectionStatusLine(
    state: SessionBus.State,
    health: SessionBus.ConnectionHealth,
    hasRelayUrl: Boolean,
    orbLiveActive: Boolean = false,
    orbConnecting: Boolean = false,
    presenceObserving: Boolean = false,
) {
    val (dotColor, label) = when {
        state == SessionBus.State.Live || orbLiveActive -> IrisGreen to "CONNECTED"
        state == SessionBus.State.Connecting || orbConnecting || health is SessionBus.ConnectionHealth.Testing ->
            IrisAmber to "CONNECTING"
        state == SessionBus.State.Error || health is SessionBus.ConnectionHealth.Failed ->
            IrisError to "DISCONNECTED"
        health is SessionBus.ConnectionHealth.Verified ->
            IrisGreen.copy(alpha = 0.85f) to if (hasRelayUrl) "RELAY VERIFIED" else "API VERIFIED"
        else -> IrisDisabled to "NOT TESTED"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("connection_indicator"),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = if (dotColor == IrisDisabled) IrisMuted else dotColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.1.sp,
        )
        if (presenceObserving) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = "· PRESENCE ON",
                color = IrisGreen,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.9.sp,
            )
        }
    }
}

@Composable
private fun HomeOrbContent(
    orbController: OrbCrystalController,
    activity: SessionBus.Activity,
    emotion: OrbEmotion,
    orbInteractive: Boolean,
    orbReaction: OrbReactionState,
    orbVoiceMuted: Boolean,
    status: String,
    activeToolLabel: String?,
    hasCredentials: Boolean,
    latestMessage: SessionBus.Message?,
    offlineBusy: Boolean,
    showBatteryCard: Boolean,
    onOpenBatterySettings: () -> Unit,
    onDismissBatteryCard: () -> Unit,
    onEmotionChanged: (OrbEmotion) -> Unit,
    onGestureTriggered: (OrbEmotion, String) -> Unit,
    onToggleOrbMute: () -> Unit,
    onOpenSettings: () -> Unit,
    onAskOffline: () -> Unit,
    onOpenTranscript: () -> Unit,
    onSelectQuickAction: (QuickActionType) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val compactHeight = maxHeight < 440.dp
        val orbViewportHeight = when {
            compactHeight -> (maxHeight * 0.40f).coerceIn(144.dp, 200.dp)
            else -> (maxWidth * 0.62f).coerceIn(192.dp, maxHeight * 0.48f)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (compactHeight) Modifier.verticalScroll(rememberScrollState())
                    else Modifier,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showBatteryCard) {
                Spacer(Modifier.height(6.dp))
                BatteryOnboardingCard(
                    onOpenSettings = onOpenBatterySettings,
                    onDismiss = onDismissBatteryCard,
                )
            }

            if (compactHeight) {
                Spacer(Modifier.height(6.dp))
            } else {
                Spacer(Modifier.weight(0.40f))
            }

            // Fixed-height orb touch anchor: renders seamlessly on the unclipped full-screen crystal stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(orbViewportHeight)
                    .testTag("living_orb"),
                contentAlignment = Alignment.Center,
            ) {
                OrbTouchAnchor(
                    controller = orbController,
                    activity = activity,
                    emotion = emotion,
                    interactive = orbInteractive,
                    onEmotionChanged = onEmotionChanged,
                    onGestureTriggered = onGestureTriggered,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.height(if (compactHeight) 4.dp else 8.dp))

            StateChip(activity = activity, emotion = emotion, offlineBusy = offlineBusy)

            Spacer(Modifier.height(8.dp))

            if (orbReaction !is OrbReactionState.Idle && !offlineBusy) {
                OrbReactionBubble(
                    state = orbReaction,
                    muted = orbVoiceMuted,
                    onToggleMute = onToggleOrbMute,
                    onOpenSettings = onOpenSettings,
                )
            } else {
                AssistantPromptCopy(
                    activity = activity,
                    emotion = emotion,
                    status = status,
                    activeToolLabel = activeToolLabel,
                    hasCredentials = hasCredentials,
                    offlineBusy = offlineBusy,
                )
            }

            if (latestMessage != null && orbReaction is OrbReactionState.Idle) {
                Spacer(Modifier.height(8.dp))
                LatestTurnPreview(
                    message = latestMessage,
                    onClick = onOpenTranscript,
                )
            }

            if (compactHeight) {
                Spacer(Modifier.height(10.dp))
            } else {
                Spacer(Modifier.weight(0.60f))
            }

            QuickActionStrip(
                onSelect = onSelectQuickAction,
                modifier = Modifier.padding(bottom = 6.dp),
            )

            // Honest zero-network offline voice trigger backed by OfflineVoice + LocalRouter
            Box(
                modifier = Modifier
                    .testTag("offline_voice_button")
                    .clip(RoundedCornerShape(50))
                    .background(if (offlineBusy) IrisGreenDeep.copy(alpha = 0.45f) else Color.Transparent)
                    .clickable(onClick = onAskOffline)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (offlineBusy) "Listening offline… tap to stop" else "Ask offline · no data used",
                    color = if (offlineBusy) IrisGreen else IrisMuted,
                    fontSize = 11.sp,
                    fontWeight = if (offlineBusy) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun StateChip(
    activity: SessionBus.Activity,
    emotion: OrbEmotion,
    offlineBusy: Boolean,
) {
    val (dotColor, label) = when {
        offlineBusy -> IrisTurquoise to "OFFLINE · LISTENING"
        activity == SessionBus.Activity.Idle && emotion != OrbEmotion.Calm ->
            emotion.primaryColor to emotion.chipLabel
        activity == SessionBus.Activity.Idle -> IrisGreen to "IDLE · READY"
        activity == SessionBus.Activity.Connecting -> IrisAmber to "CONNECTING"
        activity == SessionBus.Activity.Listening -> IrisGreen to "LISTENING"
        activity == SessionBus.Activity.Thinking -> IrisTurquoise to "THINKING"
        activity == SessionBus.Activity.Speaking -> IrisGreen to "SPEAKING"
        activity == SessionBus.Activity.Working -> IrisTurquoise to "WORKING"
        else -> IrisError to "ERROR"
    }

    val animatedDot by animateColorAsState(dotColor, tween(300), label = "chipDot")
    val animatedBorder by animateColorAsState(
        targetValue = if (activity == SessionBus.Activity.Idle && emotion != OrbEmotion.Calm && !offlineBusy) {
            emotion.primaryColor.copy(alpha = 0.42f)
        } else {
            IrisStroke
        },
        animationSpec = tween(350),
        label = "chipBorder",
    )

    Row(
        modifier = Modifier
            .testTag("state_chip")
            .clip(RoundedCornerShape(50))
            .background(IrisSurface)
            .border(1.dp, animatedBorder, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(animatedDot),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = IrisText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.2.sp,
        )
    }
}

@Composable
private fun AssistantPromptCopy(
    activity: SessionBus.Activity,
    emotion: OrbEmotion,
    status: String,
    activeToolLabel: String?,
    hasCredentials: Boolean,
    offlineBusy: Boolean,
) {
    val (headline, subline) = when {
        offlineBusy -> "Listening offline." to "Say time, alarm, timer, volume, media, or remember…"
        activity == SessionBus.Activity.Idle && emotion != OrbEmotion.Calm ->
            emotion.headline to emotion.subline
        activity == SessionBus.Activity.Idle -> if (hasCredentials) {
            "Ready when you are." to "Tap, pet, spin, double-tap, or fling the crystals — or press mic."
        } else {
            "Ready for offline or setup." to "Play or fling the crystal orb, try local commands, or add a key."
        }
        activity == SessionBus.Activity.Connecting -> "Connecting to IRIS." to status
        activity == SessionBus.Activity.Listening -> "I'm listening." to "Speak naturally. I'm here."
        activity == SessionBus.Activity.Thinking -> "Let me think." to "Understanding your request…"
        activity == SessionBus.Activity.Speaking -> "IRIS is speaking." to "Tap stop to interrupt or end."
        activity == SessionBus.Activity.Working -> "Working on it." to (activeToolLabel ?: "Running assistant tool…")
        else -> "Something went wrong." to status
    }

    AnimatedContent(
        targetState = headline to subline,
        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
        label = "assistantPrompt",
    ) { (main, detail) ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = main,
                color = IrisText,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = detail,
                color = IrisMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LatestTurnPreview(
    message: SessionBus.Message,
    onClick: () -> Unit,
) {
    val prefix = if (message.role == SessionBus.Role.AGENT) "IRIS" else "YOU"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(IrisSurface.copy(alpha = 0.7f))
            .border(1.dp, IrisStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = prefix,
            color = if (message.role == SessionBus.Role.AGENT) IrisGreen else IrisMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = message.text,
            color = IrisText.copy(alpha = 0.9f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BatteryOnboardingCard(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("battery_onboarding_card")
            .clip(RoundedCornerShape(14.dp))
            .background(IrisSurfaceElevated.copy(alpha = 0.85f))
            .border(1.dp, IrisAmber.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenSettings)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = BatteryGuide.ONBOARDING_COPY,
            color = IrisText,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("battery_card_dismiss"),
            ) {
                Text("Don't show again", color = IrisMuted, fontSize = 11.sp)
            }
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("battery_card_fix"),
            ) {
                Text("Fix now", color = IrisGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun VoiceInteractionRow(
    running: Boolean,
    activity: SessionBus.Activity,
    audioAmplitude: Float,
    transcriptOpen: Boolean,
    hasMessages: Boolean,
    onFocusKeyboard: () -> Unit,
    onOpenCamera: () -> Unit,
    onToggleVoice: () -> Unit,
    onOpenScreenAsk: () -> Unit,
    onToggleTranscript: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLiveAudio = activity == SessionBus.Activity.Listening || activity == SessionBus.Activity.Speaking
    val traceLevel by animateFloatAsState(
        targetValue = if (isLiveAudio) audioAmplitude.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(120),
        label = "micTrace",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(78.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 108.dp),
        ) {
            val midY = size.height * 0.5f
            val centerGap = 44.dp.toPx()
            val leftEnd = (size.width * 0.5f - centerGap).coerceAtLeast(0f)
            val rightStart = (size.width * 0.5f + centerGap).coerceAtMost(size.width)
            val traceColor = IrisGreen.copy(alpha = if (isLiveAudio) 0.34f else 0.14f)

            drawSoundTrace(
                startX = 0f,
                endX = leftEnd,
                midY = midY,
                ampPx = if (isLiveAudio) (2.dp.toPx() + traceLevel * 10.dp.toPx()) else 0f,
                color = traceColor,
            )
            drawSoundTrace(
                startX = rightStart,
                endX = size.width,
                midY = midY,
                ampPx = if (isLiveAudio) (2.dp.toPx() + traceLevel * 10.dp.toPx()) else 0f,
                color = traceColor,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .testTag("keyboard_button")
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(IrisSurface)
                        .border(1.dp, IrisStroke, CircleShape)
                        .clickable(onClick = onFocusKeyboard),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = IrisIcons.Keyboard,
                        contentDescription = stringResource(R.string.action_focus_keyboard),
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .testTag("camera_button")
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(IrisSurface)
                        .border(1.dp, IrisStroke, CircleShape)
                        .clickable(onClick = onOpenCamera),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = IrisIcons.Camera,
                        contentDescription = stringResource(R.string.action_camera_ask),
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            val micRingColor by animateColorAsState(
                targetValue = if (running) IrisError else IrisGreen,
                animationSpec = tween(250),
                label = "micRing",
            )
            val micFillColor by animateColorAsState(
                targetValue = if (running) IrisErrorSurface else IrisSurfaceElevated,
                animationSpec = tween(250),
                label = "micFill",
            )

            Box(
                modifier = Modifier
                    .size(78.dp)
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.0f to micRingColor.copy(alpha = if (running) 0.26f else 0.20f),
                                0.65f to micRingColor.copy(alpha = 0.07f),
                                1.0f to Color.Transparent,
                                center = center,
                                radius = size.minDimension * 0.58f,
                            ),
                            radius = size.minDimension * 0.58f,
                            center = center,
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .testTag("mic_button")
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(micFillColor)
                        .border(1.5.dp, micRingColor, CircleShape)
                        .clickable(onClick = onToggleVoice),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (running) IrisIcons.Stop else IrisIcons.Mic,
                        contentDescription = stringResource(
                            if (running) R.string.action_stop_listening else R.string.action_start_listening,
                        ),
                        tint = if (running) IrisError else IrisGreen,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .testTag("screen_ask_button")
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(IrisSurface)
                        .border(1.dp, IrisStroke, CircleShape)
                        .clickable(onClick = onOpenScreenAsk),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = IrisIcons.ScreenShare,
                        contentDescription = stringResource(R.string.action_screen_ask),
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .testTag("transcript_toggle_button")
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (transcriptOpen) IrisGreenDeep.copy(alpha = 0.45f) else IrisSurface)
                        .border(
                            width = 1.dp,
                            color = if (transcriptOpen) IrisGreen else IrisStroke,
                            shape = CircleShape,
                        )
                        .clickable(onClick = onToggleTranscript),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = IrisIcons.Transcript,
                        contentDescription = stringResource(R.string.action_toggle_transcript),
                        tint = if (transcriptOpen) IrisGreen else IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    if (hasMessages && !transcriptOpen) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(IrisGreen),
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSoundTrace(
    startX: Float,
    endX: Float,
    midY: Float,
    ampPx: Float,
    color: Color,
) {
    val span = endX - startX
    if (span <= 2f) return
    if (ampPx <= 0.5f) {
        drawLine(
            color = color,
            start = Offset(startX, midY),
            end = Offset(endX, midY),
            strokeWidth = 1.25.dp.toPx(),
            cap = StrokeCap.Round,
        )
        return
    }
    val path = Path()
    val steps = 20
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val x = startX + t * span
        val envelope = sin(t * PI).toFloat()
        val y = midY + sin(t * PI * 3.0).toFloat() * ampPx * envelope
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
    )
}

@Composable
private fun MessageComposer(
    draft: String,
    liveReady: Boolean,
    focusRequester: FocusRequester,
    onDraftChange: (String) -> Unit,
    onFocused: () -> Unit = {},
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val sendEnabled = draft.isNotBlank()
    val borderColor by animateColorAsState(
        targetValue = if (focused) IrisStrokeBright else IrisStroke,
        animationSpec = tween(200),
        label = "composerBorder",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(IrisSurface)
            .border(1.dp, borderColor, RoundedCornerShape(26.dp))
            .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (draft.isEmpty()) {
                Text(
                    text = if (liveReady) "Type a message…" else "Type a local command or start mic…",
                    color = IrisMuted,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        val nowFocused = it.isFocused
                        if (nowFocused && !focused) onFocused()
                        focused = nowFocused
                    }
                    .testTag("message_input"),
                textStyle = TextStyle(color = IrisText, fontSize = 14.sp, lineHeight = 20.sp),
                cursorBrush = SolidColor(IrisGreen),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (sendEnabled) onSend() }),
            )
        }

        Spacer(Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .testTag("send_button")
                .size(44.dp)
                .clip(CircleShape)
                .background(if (sendEnabled) IrisGreen else IrisSurfaceElevated)
                .clickable(enabled = sendEnabled, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = IrisIcons.SendArrow,
                contentDescription = stringResource(R.string.action_send),
                tint = if (sendEnabled) IrisBackground else IrisDisabled,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun TranscriptPane(
    messages: List<SessionBus.Message>,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier.padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Conversation",
                color = IrisText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (messages.isNotEmpty()) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("transcript_clear_button"),
                    ) {
                        Text("Clear", color = IrisMuted, fontSize = 12.sp)
                    }
                }
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("transcript_back_button"),
                ) {
                    Text("Orb View", color = IrisGreen, fontSize = 12.sp)
                }
            }
        }

        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No conversation yet.",
                        color = IrisText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Start a voice session, ask offline, or run a tool to see activity here.",
                        color = IrisMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            state = listState,
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages, key = { it.id }) { message ->
                when (message.role) {
                    SessionBus.Role.USER -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 280.dp)
                                    .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                                    .background(IrisSurfaceElevated)
                                    .border(1.dp, IrisStroke, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(text = message.text, color = IrisText, fontSize = 14.sp, lineHeight = 20.sp)
                            }
                        }
                    }

                    SessionBus.Role.AGENT -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 24.dp),
                        ) {
                            Text(
                                text = "IRIS",
                                color = IrisGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = message.text,
                                color = IrisText,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                            )
                        }
                    }

                    SessionBus.Role.SYSTEM -> {
                        Text(
                            text = message.text,
                            color = IrisMuted,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(IrisSurface.copy(alpha = 0.6f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
