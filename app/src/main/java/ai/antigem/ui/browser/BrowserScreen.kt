package ai.antigem.ui.browser

import ai.antigem.ui.components.ChatPickerSheet
import ai.antigem.ui.components.ChatHeaderButton
import ai.antigem.ui.components.bouncyVerticalScroll
import ai.antigem.ui.components.showFilePickerUnavailable
import ai.antigem.ui.components.tryLaunchFilePicker
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import ai.antigem.theme.ChatType
import ai.antigem.ui.components.ToolHeader
import ai.antigem.ui.components.navigationPillGlass
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import ai.antigem.ui.components.hiddenWhileOffscreen
import androidx.compose.ui.graphics.toArgb

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.theme.ClaudeTerracotta
import java.net.URLEncoder
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.foundation.selection.toggleable

/**
 * Tab model representing a live web session with its own state and WebView.
 */
typealias BrowserTab = BrowserTabSession

private fun formatBrowserUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isBlank()) return ""
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("file://", ignoreCase = true) ||
        trimmed.startsWith("about:", ignoreCase = true)) {
        return trimmed
    }
    // Check if it's localhost or an IP/host with optional port
    if (trimmed.startsWith("localhost", ignoreCase = true) ||
        trimmed.startsWith("127.0.0.1") ||
        trimmed.startsWith("192.168.") ||
        trimmed.startsWith("10.0.") ||
        trimmed.matches(Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$")) ||
        (trimmed.contains(":") && trimmed.substringBefore(":").all { it.isLetterOrDigit() || it == '.' })) {
        return "http://$trimmed"
    }
    val encoded = try { URLEncoder.encode(trimmed, "UTF-8") } catch (_: Exception) { trimmed }
    return "https://www.google.com/search?q=$encoded"
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun BrowserScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sessionManager = BrowserSessionManager.instance
    val tabs = sessionManager.tabs
    val isDarkTheme = ai.antigem.theme.isAppInDarkTheme()
    var activeTabId by remember { mutableStateOf(sessionManager.activeTabId) }
    
    // Use TextFieldValue to support select-all on click / focus
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    var isAddressFocused by remember { mutableStateOf(false) }
    var shouldSelectAllOnNextValueChange by remember { mutableStateOf(false) }
    var showTabOverview by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    var showCdpEndpoint by remember { mutableStateOf(false) }
    var isControlsVisible by remember { mutableStateOf(true) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var footerHeightPx by remember { mutableFloatStateOf(0f) }
    // The bottom bar is fixed like the top bar: the page area always ends right above it, so it never covers the page
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val footerOverlapDp = with(density) { (footerHeightPx - navBarBottomPx).coerceAtLeast(0f).toDp() }

    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Initialize speed dial shortcuts, typed history, and browser settings from storage
    LaunchedEffect(Unit) {
        sessionManager.loadSettingsIfNeeded(context)
        sessionManager.loadShortcutsIfNeeded(context)
        sessionManager.loadHistoryIfNeeded(context)
    }

    val hostActivity = remember(context) {
        var c: Context? = context
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        c as? Activity
    }
    val chooserState = remember { BrowserFileChooserState() }
    val pickerContract = remember { ActivityResultContracts.StartActivityForResult() }
    val permissionContract = remember { ActivityResultContracts.RequestPermission() }

    val filePickerLauncher = rememberLauncherForActivityResult(contract = pickerContract) { result ->
        val req = chooserState.activeRequest
        chooserState.activeRequest = null
        val camFile = chooserState.pendingCameraFile
        val camUri = chooserState.pendingCameraUri
        val allowMultiple = req?.params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val (uris, usedCameraFile) = extractPickedUris(
            resultCode = result.resultCode,
            data = result.data,
            allowMultiple = allowMultiple,
            cameraFile = camFile,
            cameraUri = camUri
        )
        chooserState.clearTempCameraFile(deleteFile = !usedCameraFile)
        req?.finish(uris)
    }

    fun launchPickerIntent(
        request: BrowserSessionManager.ActiveFileChooser,
        primaryIntent: Intent,
        fallbackIntent: Intent?
    ): Boolean {
        chooserState.activeRequest = request
        val launchedPrimary = runCatching { filePickerLauncher.tryLaunchFilePicker(primaryIntent) }.getOrDefault(false)
        if (launchedPrimary) return true
        chooserState.clearTempCameraFile(deleteFile = true)
        if (fallbackIntent != null && fallbackIntent !== primaryIntent) {
            val launchedFallback = runCatching { filePickerLauncher.tryLaunchFilePicker(fallbackIntent) }.getOrDefault(false)
            if (launchedFallback) return true
        }
        val allowMultiple = request.params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val launchedPlain = runCatching {
            filePickerLauncher.tryLaunchFilePicker(buildFallbackPickerIntent(allowMultiple))
        }.getOrDefault(false)
        if (launchedPlain) return true
        chooserState.activeRequest = null
        showFilePickerUnavailable(context)
        return false
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(contract = permissionContract) { granted ->
        val req = chooserState.pendingCaptureRequest ?: return@rememberLauncherForActivityResult
        val video = chooserState.pendingCaptureVideo
        val fallback = chooserState.pendingCaptureFallbackIntent
        chooserState.clearPendingCapture()
        if (req.isFinished) return@rememberLauncherForActivityResult

        val launched = if (granted) {
            val target = createBrowserCaptureTarget(context, video)
            if (target != null) {
                chooserState.pendingCameraFile = target.first
                chooserState.pendingCameraUri = target.second
                launchPickerIntent(req, buildCameraCaptureIntent(target.second, video), fallback)
            } else {
                fallback?.let { launchPickerIntent(req, it, null) } ?: false
            }
        } else {
            fallback?.let { launchPickerIntent(req, it, null) } ?: false
        }
        if (!launched) req.finish(null)
    }

    val currentFileChooserHandler by rememberUpdatedState<(BrowserSessionManager.ActiveFileChooser) -> Boolean> { request ->
        chooserState.cancelAll()
        val params = request.params
        val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val mimeTypes = parseAcceptedMimeTypes(params)
        val acceptsAll = mimeTypes.isEmpty()
        val acceptsImage = mimeTypes.any { it.startsWith("image/") }
        val acceptsVideo = mimeTypes.any { it.startsWith("video/") }
        val contentIntent = buildContentPickerIntent(mimeTypes, allowMultiple)
        val isCapture = params?.isCaptureEnabled == true && (acceptsImage || acceptsVideo || acceptsAll)
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (isCapture) {
            val video = acceptsVideo && !acceptsImage
            if (hasCameraPerm) {
                val target = createBrowserCaptureTarget(context, video)
                if (target != null) {
                    chooserState.pendingCameraFile = target.first
                    chooserState.pendingCameraUri = target.second
                    launchPickerIntent(request, buildCameraCaptureIntent(target.second, video), contentIntent)
                } else {
                    launchPickerIntent(request, contentIntent, null)
                }
            } else {
                chooserState.pendingCaptureRequest = request
                chooserState.pendingCaptureVideo = video
                chooserState.pendingCaptureFallbackIntent = contentIntent
                val asked = runCatching {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }.isSuccess
                if (asked) {
                    true
                } else {
                    chooserState.clearPendingCapture()
                    launchPickerIntent(request, contentIntent, null)
                }
            }
        } else {
            val offerCamera = hasCameraPerm && (acceptsImage || acceptsVideo)
            val video = acceptsVideo && !acceptsImage
            val captureTarget = if (offerCamera) createBrowserCaptureTarget(context, video) else null
            val chooserTitle = params?.title?.takeIf { it.isNotBlank() }
            val intentToLaunch = if (captureTarget != null) {
                chooserState.pendingCameraFile = captureTarget.first
                chooserState.pendingCameraUri = captureTarget.second
                val camIntent = buildCameraCaptureIntent(captureTarget.second, video)
                Intent.createChooser(contentIntent, chooserTitle).apply {
                    putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(camIntent))
                }
            } else if (chooserTitle != null) {
                Intent.createChooser(contentIntent, chooserTitle)
            } else {
                contentIntent
            }
            launchPickerIntent(request, intentToLaunch, contentIntent)
        }
    }

    DisposableEffect(hostActivity) {
        if (hostActivity == null) {
            onDispose { chooserState.cancelAll() }
        } else {
            val handler: (BrowserSessionManager.ActiveFileChooser) -> Boolean = { req ->
                currentFileChooserHandler(req)
            }
            sessionManager.registerFileChooserHandler(hostActivity, handler)
            onDispose {
                sessionManager.unregisterFileChooserHandler(hostActivity, handler)
                chooserState.cancelAll()
            }
        }
    }

    // Ensure at least one tab exists when opening browser
    LaunchedEffect(isVisible) {
        if (isVisible && sessionManager.tabs.isEmpty()) {
            val newTab = sessionManager.addNewTab(url = "", title = "New Tab", activate = true)
            activeTabId = newTab.id
        }
    }

    LaunchedEffect(sessionManager.activeTabId) {
        if (sessionManager.activeTabId != null) {
            activeTabId = sessionManager.activeTabId
        }
    }

    val activeTab = tabs.find { it.id == activeTabId } ?: tabs.firstOrNull()
    val isHomePage = activeTab == null || activeTab.url.isBlank() || activeTab.url == "about:blank"

    // When on home page or tab overview or address focused, always show controls
    LaunchedEffect(isHomePage, showTabOverview, isAddressFocused) {
        if (isHomePage || showTabOverview || isAddressFocused) {
            isControlsVisible = true
        }
    }

    // Sync status bar color with header
    val view = LocalView.current
    val barBackgroundColor = MaterialTheme.colorScheme.surface
    if (!view.isInEditMode) {
        val activity = view.context as? Activity
        if (activity != null && activity !is ai.antigem.ui.bubble.FloatingChatActivity && isVisible) {
            DisposableEffect(isDarkTheme, isVisible, barBackgroundColor) {
                val window = activity.window
                val insetsController = WindowCompat.getInsetsController(window, view)
                val originalStatusBarColor = window.statusBarColor
                val originalIsLightStatusBars = insetsController.isAppearanceLightStatusBars

                window.statusBarColor = barBackgroundColor.toArgb()
                insetsController.isAppearanceLightStatusBars = !isDarkTheme

                onDispose {
                    window.statusBarColor = originalStatusBarColor
                    insetsController.isAppearanceLightStatusBars = originalIsLightStatusBars
                }
            }
        }
    }

    // Sync address input when active tab changes and address bar is not focused
    LaunchedEffect(activeTab?.url, isAddressFocused) {
        if (!isAddressFocused && activeTab != null) {
            val displayUrl = if (activeTab.url == "about:blank") "" else activeTab.url
            textFieldValue = TextFieldValue(text = displayUrl)
        }
    }

    // Manage WebViews pause/resume
    LaunchedEffect(isVisible, activeTabId, tabs.size) {
        tabs.forEach { tab ->
            val wv = tab.webView ?: return@forEach
            wv.onResume()
        }
        val anyWebView = tabs.firstNotNullOfOrNull { it.webView }
        anyWebView?.resumeTimers()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, isVisible, activeTabId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    tabs.forEach { tab ->
                        tab.webView?.onResume()
                    }
                    tabs.firstNotNullOfOrNull { it.webView }?.resumeTimers()
                }
                Lifecycle.Event.ON_STOP -> {
                    // A temporary unlock of an AI-locked tab ends when the app goes to the background
                    tabs.forEach { it.userUnlocked = false }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Back button behavior:
    // If address bar is focused -> clear focus.
    // If tab overview is shown -> dismiss overview.
    // If active tab WebView has history -> navigate back in history.
    // The window handles a root Back, including a predictive return to the caller.
    val hasHistory = activeTab?.canGoBack == true || activeTab?.webView?.canGoBack() == true
    BackHandler(enabled = isVisible && (isAddressFocused || showTabOverview || hasHistory)) {
        if (isAddressFocused) {
            isAddressFocused = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        } else if (showTabOverview) {
            showTabOverview = false
        } else if (activeTab?.webView?.canGoBack() == true) {
            activeTab.webView?.goBack()
        } else {
            onClose()
        }
    }

    fun navigateToUrl(rawUrl: String) {
        val targetUrl = formatBrowserUrl(rawUrl)
        if (targetUrl.isBlank()) return
        // Save to typed history
        sessionManager.addHistory(context, rawUrl, targetUrl)
        textFieldValue = TextFieldValue(text = targetUrl)
        isAddressFocused = false
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        isControlsVisible = true
        sessionManager.openUrl(targetUrl, tabId = activeTabId, newTab = false)
    }

    fun addNewTab(url: String = "", title: String = "New Tab") {
        activeTab?.capturePreview()
        val newTab = sessionManager.addNewTab(url = url, title = title, activate = true)
        activeTabId = newTab.id
        textFieldValue = TextFieldValue(text = url)
        showTabOverview = false
        isControlsVisible = true
    }

    fun closeTab(tabId: String) {
        sessionManager.closeTab(tabId)
        activeTabId = sessionManager.activeTabId
        if (sessionManager.tabs.isEmpty()) {
            showTabOverview = false
            onClose()
        }
    }



    val hasActivePage = activeTab != null && activeTab.url.isNotBlank() && activeTab.url != "about:blank"

    // Keep the Scaffold (and its live WebViews) composed behind TabOverviewScreen so opening
    // the tab switcher never detaches a WebView or interrupts background media playback.
    Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .hiddenWhileOffscreen(!showTabOverview),
        containerColor = barBackgroundColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = barBackgroundColor
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    val isHttps = activeTab?.url?.startsWith("https://", ignoreCase = true) == true
                    val isLocal = activeTab?.url?.contains("localhost") == true || activeTab?.url?.contains("127.0.0.1") == true
                    val pillBorderColor by animateColorAsState(
                        targetValue = if (isAddressFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        label = "pillBorder"
                    )
                    val showHostOnly = !isAddressFocused && hasActivePage

                    // Address pill: security badge, host (full URL while editing), reload / clear
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = L.browser.screen.searchOrTypeUrl
                            ) {
                                if (!isAddressFocused) {
                                    shouldSelectAllOnNextValueChange = true
                                    focusRequester.requestFocus()
                                }
                            },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(if (isAddressFocused) 1.5.dp else 0.5.dp, pillBorderColor)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val badgeTint = when {
                                isAddressFocused || !hasActivePage -> MaterialTheme.colorScheme.onSurfaceVariant
                                isHttps -> ai.antigem.theme.AppColors.success
                                isLocal -> ClaudeTerracotta
                                else -> ai.antigem.theme.AppColors.warning
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isAddressFocused || !hasActivePage) Color.Transparent
                                        else badgeTint.copy(alpha = 0.13f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        isAddressFocused || !hasActivePage -> Icons.Rounded.Search
                                        isHttps -> Icons.Rounded.Lock
                                        isLocal -> Icons.Rounded.Computer
                                        else -> Icons.Rounded.Language
                                    },
                                    contentDescription = when {
                                        !hasActivePage -> null
                                        isHttps -> L.browser.screen.secureConnection
                                        isLocal -> L.browser.screen.localServer
                                        else -> L.browser.screen.notSecure
                                    },
                                    modifier = Modifier.size(if (isAddressFocused || !hasActivePage) 19.dp else 15.dp),
                                    tint = badgeTint
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            BasicTextField(
                                value = textFieldValue,
                                onValueChange = { newVal ->
                                    if (shouldSelectAllOnNextValueChange) {
                                        shouldSelectAllOnNextValueChange = false
                                        if (newVal.text == textFieldValue.text && newVal.text.isNotEmpty()) {
                                            textFieldValue = newVal.copy(selection = TextRange(0, newVal.text.length))
                                        } else {
                                            textFieldValue = newVal
                                        }
                                    } else {
                                        textFieldValue = newVal
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { focusState ->
                                        val wasFocused = isAddressFocused
                                        isAddressFocused = focusState.isFocused
                                        if (focusState.isFocused && !wasFocused) {
                                            shouldSelectAllOnNextValueChange = true
                                            if (textFieldValue.text.isNotEmpty()) {
                                                textFieldValue = textFieldValue.copy(
                                                    selection = TextRange(0, textFieldValue.text.length)
                                                )
                                            }
                                        } else if (!focusState.isFocused) {
                                            shouldSelectAllOnNextValueChange = false
                                        }
                                    },
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                singleLine = true,
                                cursorBrush = SolidColor(ClaudeTerracotta),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = { navigateToUrl(textFieldValue.text) }
                                ),
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (textFieldValue.text.isEmpty() && !isAddressFocused) {
                                            Text(
                                                text = L.browser.screen.searchOrTypeUrl,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                fontSize = 14.5.sp,
                                                maxLines = 1
                                            )
                                        }
                                        if (showHostOnly) {
                                            // Resting state shows just the site, like a modern browser; the full URL appears on tap
                                            Text(
                                                text = browserDisplayHost(activeTab?.url.orEmpty()),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.clearAndSetSemantics { }
                                            )
                                        }
                                        Box(modifier = Modifier.graphicsLayer { alpha = if (showHostOnly) 0f else 1f }) {
                                            innerTextField()
                                        }
                                    }
                                }
                            )

                            if (isAddressFocused) {
                                if (textFieldValue.text.isNotEmpty()) {
                                    BrowserBarIconButton(
                                        icon = Icons.Rounded.Cancel,
                                        contentDescription = L.common.clear,
                                        onClick = {
                                            textFieldValue = TextFieldValue("")
                                            focusRequester.requestFocus()
                                        },
                                        size = 36.dp,
                                        iconSize = 18.dp,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                            } else if (hasActivePage) {
                                val loading = activeTab?.isLoading == true
                                BrowserBarIconButton(
                                    icon = if (loading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                    contentDescription = if (loading) L.common.stop else L.common.reload,
                                    onClick = {
                                        if (activeTab?.isLoading == true) {
                                            activeTab.stopLoading(sessionManager.getMainHandler())
                                        } else if (activeTab != null) {
                                            sessionManager.reloadTab(activeTab.id)
                                        }
                                    },
                                    size = 36.dp,
                                    iconSize = 20.dp,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                }
            }
        },
        bottomBar = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        if (coords.size.height > 0) {
                            footerHeightPx = coords.size.height.toFloat()
                        }
                    },
                color = barBackgroundColor
            ) {
                // The native WebView ends above this bar. Use the navigation pill's solid material.
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(52.dp)
                            .navigationPillGlass(CircleShape, null).padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val canGoBack = activeTab?.canGoBack == true || activeTab?.webView?.canGoBack() == true
                        val canGoForward = activeTab?.canGoForward == true || activeTab?.webView?.canGoForward() == true

                        BrowserBarIconButton(
                            icon = Icons.Rounded.ChevronLeft,
                            contentDescription = L.common.back,
                            enabled = canGoBack,
                            iconSize = 30.dp,
                            onClick = {
                                if (activeTab?.webView?.canGoBack() == true) {
                                    activeTab.webView?.goBack()
                                }
                            }
                        )

                        BrowserBarIconButton(
                            icon = Icons.Rounded.ChevronRight,
                            contentDescription = L.browser.screen.forward,
                            enabled = canGoForward,
                            iconSize = 30.dp,
                            onClick = {
                                if (activeTab?.webView?.canGoForward() == true) {
                                    activeTab.webView?.goForward()
                                }
                            }
                        )

                        BrowserBarIconButton(
                            icon = if (isHomePage) Icons.Rounded.Home else Icons.Outlined.Home,
                            contentDescription = L.common.home,
                            tint = if (isHomePage) ClaudeTerracotta else null,
                            onClick = {
                                sessionManager.openUrl("about:blank", tabId = activeTabId, newTab = false)
                                textFieldValue = TextFieldValue("")
                            }
                        )

                        // Tab switcher: rounded counter square
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = L.browser.screen.openTabSwitcher
                                ) {
                                    activeTab?.capturePreview()
                                    showTabOverview = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val tabCount = tabs.size.coerceAtLeast(1)
                            Box(
                                modifier = Modifier
                                    .size(23.dp)
                                    .border(
                                        BorderStroke(1.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)),
                                        RoundedCornerShape(7.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (tabCount > 99) ":)" else "$tabCount",
                                    fontSize = if (tabCount > 9) 10.sp else 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                    modifier = Modifier.clearAndSetSemantics {
                                        contentDescription = L.browser.screen.tabsCount(tabCount)
                                    }
                                )
                            }
                        }

                        BrowserBarIconButton(
                            icon = Icons.Outlined.Menu,
                            contentDescription = L.browser.screen.moreOptions,
                            tint = if (showMoreMenu) MaterialTheme.colorScheme.primary else null,
                            onClick = { showMoreMenu = true }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Persistent WebViews in fixed full-screen overlay architecture
            val coveredForTalkBack = ai.antigem.ui.components.LocalCoveredForTalkBack.current
            tabs.forEach { tab ->
                key(tab.id) {
                    val isActive = tab.id == activeTabId
                    val tabOnScreen = isActive && isVisible && !isHomePage && !showTabOverview
                    // While the chat viewer hosts this tab's WebView, the browser screen must not re-parent or pause it.
                    val viewerOwnsTab = ai.antigem.ui.browser.viewer.BrowserViewerController.ownsTab(tab.id)
                    SideEffect {
                        tab.isOnScreen = tabOnScreen
                    }
                    // A temporary unlock ends as soon as the user leaves this tab or the browser screen
                    LaunchedEffect(tabOnScreen) {
                        if (!tabOnScreen) tab.userUnlocked = false
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = footerOverlapDp)
                            .graphicsLayer {
                                alpha = if (isActive && !isHomePage) 1f else 0f
                                translationX = if (isActive && !isHomePage) 0f else -20000f
                            }
                            // a background tab: out of TalkBack's and the keyboard's reach (draws the same)
                            .hiddenWhileOffscreen(isActive && !isHomePage && !isAddressFocused && !showTabOverview)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val container = android.widget.FrameLayout(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                                if (!viewerOwnsTab) {
                                    val wv = sessionManager.ensureWebViewAttached(ctx, tab, isDarkTheme)
                                    (wv.parent as? ViewGroup)?.removeView(wv)
                                    wv.layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    // a plain container (no swipe-to-refresh) the tab's WebView is moved into
                                    container.addView(wv)
                                }
                                container
                            },
                            update = { container ->
                                if (viewerOwnsTab) {
                                    // The chat viewer hosts this WebView: let go of it instead of re-parenting it.
                                    val held = tab.webView
                                    if (held != null && held.parent === container) container.removeAllViews()
                                } else {
                                    val wv = sessionManager.ensureWebViewAttached(container.context, tab, isDarkTheme)
                                    if (wv.parent != container) {
                                        (wv.parent as? ViewGroup)?.removeView(wv)
                                        container.removeAllViews()
                                        container.addView(wv)
                                    }
                                    tab.webView = wv
                                // the page inside a WebView isn't in Compose's tree: hide a background tab's (or one under
                                // the page overview) from TalkBack here
                                container.importantForAccessibility =
                                    if (tabOnScreen && !isAddressFocused && !coveredForTalkBack) android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                                    else android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                wv.setBackgroundColor(android.graphics.Color.WHITE)
                                @Suppress("DEPRECATION")
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                    wv.settings.isAlgorithmicDarkeningAllowed = false
                                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                    wv.settings.forceDark = WebSettings.FORCE_DARK_OFF
                                }

                                wv.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                                    tab.scrollY = scrollY
                                }

                                if (tabOnScreen) {
                                    wv.onResume()
                                } else if (!tab.isBackgroundActive) {
                                    wv.onPause()
                                }
                                }
                            },
                            onRelease = { container ->
                                container.removeAllViews()
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Browser MCP agent: cursor, clicks and a glowing frame drawn over the page
                        ai.antigem.ui.browser.mcp.BrowserAgentOverlay(tab.id, topInset = if (tab.agentLocked) 62.dp else 10.dp)

                        if (tab.blocksUserInput) {
                            BrowserAiLockOverlay(
                                busy = tab.aiBusy,
                                onScreen = isActive && isVisible,
                                onUnlock = { tab.userUnlocked = true }
                            )
                        }

                        // Browser MCP explicit lock (browser_lock): touches blocked, draggable Unlock pill
                        if (tab.agentLocked) {
                            ai.antigem.ui.browser.mcp.BrowserAgentLockOverlay(
                                onUnlock = { ai.antigem.ui.browser.mcp.BrowserAgentLock.unlockByUser(tab) }
                            )
                        }
                        // A page alert/confirm/prompt the tab is waiting on
                        ai.antigem.ui.browser.mcp.BrowserJsDialogCard(tab)
                    }
                }
            }

            // Progress Bar (Pinned right below header)
            val animatedProgress by animateFloatAsState(
                targetValue = if (activeTab?.isLoading == true) (activeTab.progress / 100f).coerceIn(0.06f, 1f) else 0f,
                label = "progress"
            )

            if (activeTab?.isLoading == true && animatedProgress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .height(2.5.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxSize(),
                        color = ClaudeTerracotta,
                        trackColor = Color.Transparent
                    )
                }
            }

            // Speed Dial Home View
            if (isHomePage) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = footerOverlapDp)
                        .hiddenWhileOffscreen(!isAddressFocused)
                ) {
                    SpeedDialHomeView(
                        shortcuts = sessionManager.shortcuts,
                        onOpenShortcut = { shortcut ->
                            navigateToUrl(shortcut.url)
                        },
                        onAddShortcut = { title, url ->
                            sessionManager.addShortcut(context, title, url)
                        },
                        onRemoveShortcut = { id ->
                            sessionManager.removeShortcut(context, id)
                        }
                    )
                }
            }

            // Search & Typed History Dropdown Overlay (Shown on search bar focus)
            if (isAddressFocused) {
                SearchHistoryOverlay(
                    currentInput = textFieldValue.text,
                    historyItems = sessionManager.typedHistory,
                    onSelectHistory = { targetUrl ->
                        navigateToUrl(targetUrl)
                    },
                    onInsertHistory = { queryOrUrl ->
                        textFieldValue = TextFieldValue(
                            text = queryOrUrl,
                            selection = TextRange(queryOrUrl.length)
                        )
                    },
                    onRemoveHistory = { id ->
                        sessionManager.removeHistory(context, id)
                    },
                    onClearAllHistory = {
                        sessionManager.clearHistory(context)
                    },
                    onDismiss = {
                        isAddressFocused = false
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                    }
                )
            }
        }
    }

    if (showTabOverview) {
        TabOverviewScreen(
            tabs = tabs,
            activeTabId = activeTabId,
            onSelectTab = { tabId ->
                activeTabId = tabId
                sessionManager.activeTabId = tabId
                showTabOverview = false
            },
            onCloseTab = { tabId ->
                closeTab(tabId)
            },
            onNewTab = {
                addNewTab()
            },
            onDeleteAllTabs = {
                sessionManager.closeAllTabs()
                showTabOverview = false
                onClose()
            },
            onCloseOverview = {
                showTabOverview = false
            }
        )
    }
    }

    if (showMoreMenu) {
        BrowserMenuSheet(
            activeTab = activeTab,
            hasActivePage = hasActivePage,
            fileUploadEnabled = sessionManager.fileUploadEnabled,
            onDismiss = { showMoreMenu = false },
            onNewTab = { addNewTab() },
            onReload = {
                if (activeTab != null && hasActivePage) sessionManager.reloadTab(activeTab.id)
            },
            onToggleDesktop = { sessionManager.toggleDesktopMode(activeTab, context) },
            onToggleDevTools = {
                if (activeTab != null) {
                    val wv = activeTab.webView ?: sessionManager.ensureWebViewAttached(context, activeTab, isDarkTheme)
                    if (activeTab.isDevToolsEnabled) {
                        ErudaHelper.toggle(wv)
                    } else {
                        activeTab.isDevToolsEnabled = true
                        ErudaHelper.inject(wv, showImmediately = true)
                    }
                }
            },
            onToggleFileUpload = { enabled ->
                sessionManager.setFileUploadEnabled(context, enabled)
            },
            onClearTabCache = {
                activeTab?.webView?.clearCache(true)
                android.widget.Toast.makeText(context, L.browser.screen.tabCacheCleared, android.widget.Toast.LENGTH_SHORT).show()
            },
            onClearBrowsingData = { showClearDataConfirm = true },
            onAutomationEndpoint = { showCdpEndpoint = true },
            onCloseBrowser = { onClose() }
        )
    }

    if (showCdpEndpoint) {
        ai.antigem.ui.browser.mcp.CdpEndpointSheet(onDismiss = { showCdpEndpoint = false })
    }

    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.background,
            icon = {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                }
            },
            title = { Text(L.browser.screen.clearBrowsingData, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    L.browser.screen.thisDeletesAllCookiesSiteData,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDataConfirm = false
                        sessionManager.clearAllBrowsingData(context) {
                            activeTabId = sessionManager.activeTabId
                            textFieldValue = TextFieldValue("")
                            android.widget.Toast.makeText(context, L.browser.screen.browsingDataCleared, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.browser.screen.clearAll)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }
}

/** Host shown in the resting address pill ("github.com", "localhost:8080"); falls back to the raw URL. */
private fun browserDisplayHost(url: String): String {
    val uri = try { android.net.Uri.parse(url) } catch (_: Exception) { null }
    val host = uri?.host
    if (host.isNullOrBlank()) return url
    val port = uri.port
    return host.removePrefix("www.") + if (port > 0) ":$port" else ""
}

@Composable
private fun BrowserBarIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    iconSize: androidx.compose.ui.unit.Dp = 24.dp,
    tint: Color? = null
) {
    val baseTint = tint ?: MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) baseTint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(iconSize)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserMenuSheet(
    activeTab: BrowserTab?,
    hasActivePage: Boolean,
    fileUploadEnabled: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onReload: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleDevTools: () -> Unit,
    onToggleFileUpload: (Boolean) -> Unit,
    onClearTabCache: () -> Unit,
    onClearBrowsingData: () -> Unit,
    onAutomationEndpoint: () -> Unit,
    onCloseBrowser: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun closeThen(action: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            try {
                sheetState.hide()
                if (!sheetState.isVisible) {
                    onDismiss()
                    action()
                }
            } finally {
                closing = false
            }
        }
    }

    val url = activeTab?.url.orEmpty()
    val host = if (hasActivePage) browserDisplayHost(url) else L.browser.screen.startPage
    val title = if (hasActivePage) activeTab?.title?.takeIf { it.isNotBlank() } ?: host else L.browser.screen.newTab
    val endpoint by ai.antigem.ui.browser.mcp.CdpEndpoint.state.collectAsState()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    ChatPickerSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().bouncyVerticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    when {
                        !hasActivePage -> Icons.Outlined.Home
                        url.startsWith("https://", ignoreCase = true) -> Icons.Outlined.Lock
                        else -> Icons.Outlined.Language
                    },
                    null, Modifier.size(24.dp), tint = colors.onSurfaceVariant
                )
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = ChatType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (host != title) Text(host, style = ChatType.section, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ChatHeaderButton({ closeThen {} }, backdrop = null) {
                    Icon(Icons.Outlined.Close, L.common.close, Modifier.size(20.dp))
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrowserQuickAction(L.common.newTab, Icons.Outlined.Add, emphasized = true) { closeThen(onNewTab) }
                BrowserQuickAction(L.common.reload, Icons.Outlined.Refresh, enabled = hasActivePage) { closeThen(onReload) }
            }

            BrowserMenuGroup {
                if (hasActivePage) {
                    BrowserMenuRow(Icons.AutoMirrored.Rounded.AddToHomeScreen, L.common.addToHomeScreen) {
                        closeThen { ai.antigem.data.homescreen.HomeShortcuts.pinWeb(context, title, url) }
                    }
                }
                BrowserMenuRow(Icons.Outlined.DesktopWindows, L.browser.screen.desktop,
                    checked = activeTab?.isDesktopMode == true) { closeThen(onToggleDesktop) }
                BrowserMenuRow(Icons.Outlined.UploadFile, L.browser.screen.fileUploads,
                    subtitle = if (fileUploadEnabled) L.browser.screen.allowSitesToOpenTheFilePicker else L.browser.screen.fileUploadsDisabled,
                    checked = fileUploadEnabled) { onToggleFileUpload(!fileUploadEnabled) }
            }

            BrowserMenuGroup {
                BrowserMenuRow(Icons.Outlined.Code, "DevTools", checked = activeTab?.isDevToolsEnabled == true) {
                    closeThen(onToggleDevTools)
                }
                BrowserMenuRow(Icons.Outlined.Hub, L.browser.cdp.menuTitle,
                    subtitle = if (endpoint.enabled) L.browser.cdp.menuOn else L.browser.cdp.menuOff) {
                    closeThen(onAutomationEndpoint)
                }
            }

            BrowserMenuGroup {
                BrowserMenuRow(Icons.Outlined.CleaningServices, L.browser.screen.clearTabCache,
                    subtitle = L.browser.screen.reloadThisSitesFilesFresh) { closeThen(onClearTabCache) }
                BrowserMenuRow(Icons.Outlined.DeleteForever, L.browser.screen.clearBrowsingData2,
                    subtitle = L.browser.screen.cookiesLoginsHistoryAndAllTabs, danger = true) {
                    closeThen(onClearBrowsingData)
                }
            }
            TextButton(onClick = { closeThen(onCloseBrowser) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.PowerSettingsNew, null, Modifier.size(20.dp), tint = colors.onSurface)
                Spacer(Modifier.width(10.dp))
                Text(L.browser.screen.closeBrowser, style = ChatType.title, color = colors.onSurface)
            }
        }
    }
}

@Composable
private fun RowScope.BrowserQuickAction(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val foreground = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        emphasized -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    Surface(
        onClick = onClick, enabled = enabled, modifier = Modifier.weight(1f),
        color = if (emphasized) colors.primaryContainer else browserMenuFill(),
        contentColor = foreground, shape = CircleShape
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Icon(icon, null, Modifier.size(21.dp))
            Text(label, style = ChatType.title, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun browserMenuFill(): Color {
    val opacity = if (ai.antigem.theme.isAppInDarkTheme()) 0.10f else 0.05f
    return MaterialTheme.colorScheme.onSurface.copy(alpha = opacity)
        .compositeOver(ai.antigem.theme.AppColors.card.copy(alpha = 1f))
}

@Composable
private fun BrowserMenuGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(browserMenuFill())
        .padding(vertical = 4.dp), content = content)
}

@Composable
private fun BrowserMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean? = null,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val foreground = if (danger) colors.error else colors.onSurface
    val interaction = if (checked == null) Modifier.clickable(role = Role.Button, onClick = onClick)
        else Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = { onClick() })
    Row(
        Modifier.fillMaxWidth().then(interaction).heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = foreground)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = ChatType.history, color = foreground)
            if (subtitle != null) Text(subtitle, style = ChatType.subtitle, color = colors.onSurfaceVariant)
        }
        if (checked != null) Switch(checked = checked, onCheckedChange = null)
    }
}

private class BrowserFileChooserState {
    var activeRequest: BrowserSessionManager.ActiveFileChooser? = null
    var pendingCameraFile: File? = null
    var pendingCameraUri: Uri? = null

    var pendingCaptureRequest: BrowserSessionManager.ActiveFileChooser? = null
    var pendingCaptureVideo: Boolean = false
    var pendingCaptureFallbackIntent: Intent? = null

    fun clearTempCameraFile(deleteFile: Boolean) {
        if (deleteFile) {
            runCatching { pendingCameraFile?.delete() }
        }
        pendingCameraFile = null
        pendingCameraUri = null
    }

    fun clearPendingCapture() {
        pendingCaptureRequest = null
        pendingCaptureVideo = false
        pendingCaptureFallbackIntent = null
    }

    fun cancelAll() {
        val active = activeRequest
        activeRequest = null
        val pendingCapture = pendingCaptureRequest
        clearPendingCapture()
        clearTempCameraFile(deleteFile = true)
        active?.finish(null)
        if (pendingCapture != null && pendingCapture !== active) {
            pendingCapture.finish(null)
        }
    }
}

private fun parseAcceptedMimeTypes(params: WebChromeClient.FileChooserParams?): List<String> {
    val rawTokens = params?.acceptTypes.orEmpty()
        .flatMap { it.split(',') }
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
    if (rawTokens.isEmpty()) return emptyList()

    val resolved = LinkedHashSet<String>()
    val mimeMap = MimeTypeMap.getSingleton()
    for (token in rawTokens) {
        if (token == "*/*" || token == "*") return emptyList()
        if (token.startsWith(".")) {
            val ext = token.removePrefix(".")
            val mime = mimeMap.getMimeTypeFromExtension(ext) ?: return emptyList()
            resolved.add(if (mime == "image/jpg") "image/jpeg" else mime)
        } else if (token.contains('/')) {
            resolved.add(if (token == "image/jpg") "image/jpeg" else token)
        } else {
            return emptyList()
        }
    }
    return resolved.toList()
}

private fun buildContentPickerIntent(mimeTypes: List<String>, allowMultiple: Boolean): Intent {
    return Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        when {
            mimeTypes.isEmpty() -> type = "*/*"
            mimeTypes.size == 1 -> type = mimeTypes[0]
            else -> {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
            }
        }
        if (allowMultiple) {
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
    }
}

private fun buildFallbackPickerIntent(allowMultiple: Boolean): Intent =
    Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        if (allowMultiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    }

private fun createBrowserCaptureTarget(context: Context, video: Boolean): Pair<File, Uri>? = runCatching {
    val dir = File(context.cacheDir, "browser-capture").apply {
        mkdirs()
        val cutoff = System.currentTimeMillis() - 86_400_000L
        listFiles()?.forEach { old -> if (old.lastModified() < cutoff) old.delete() }
    }
    val file = File(
        dir,
        (if (video) "VID_" else "IMG_") + System.currentTimeMillis() + if (video) ".mp4" else ".jpg"
    )
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    file to uri
}.getOrNull()

private fun buildCameraCaptureIntent(uri: Uri, video: Boolean): Intent {
    val action = if (video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE
    return Intent(action).apply {
        putExtra(MediaStore.EXTRA_OUTPUT, uri)
        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("", uri)
    }
}

private fun extractPickedUris(
    resultCode: Int,
    data: Intent?,
    allowMultiple: Boolean,
    cameraFile: File?,
    cameraUri: Uri?
): Pair<Array<Uri>?, Boolean> {
    if (resultCode != Activity.RESULT_OK) {
        return null to false
    }
    val collected = ArrayList<Uri>()
    data?.clipData?.let { clip ->
        for (i in 0 until clip.itemCount) {
            clip.getItemAt(i)?.uri?.let { collected.add(it) }
        }
    }
    if (collected.isEmpty()) {
        data?.data?.let { collected.add(it) }
    }
    if (collected.isEmpty()) {
        WebChromeClient.FileChooserParams.parseResult(resultCode, data)?.let { parsed ->
            collected.addAll(parsed)
        }
    }
    if (collected.isNotEmpty()) {
        val result = if (allowMultiple) collected.toTypedArray() else arrayOf(collected[0])
        return result to false
    }
    if (cameraFile != null && cameraUri != null && cameraFile.exists() && cameraFile.length() > 0L) {
        return arrayOf(cameraUri) to true
    }
    return null to false
}

@Composable
private fun SearchHistoryOverlay(
    currentInput: String,
    historyItems: List<BrowserSessionManager.TypedHistoryItem>,
    onSelectHistory: (String) -> Unit,
    onInsertHistory: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trimmed = currentInput.trim()
    val filteredHistory = remember(trimmed, historyItems.size) {
        if (trimmed.isBlank()) {
            historyItems.take(15)
        } else {
            historyItems.filter {
                it.query.contains(trimmed, ignoreCase = true) || it.url.contains(trimmed, ignoreCase = true)
            }.take(15)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // The dim backdrop: a tap outside the card closes it. It is a sibling BEHIND the card, not its parent: a
        // clickable parent would swallow the card's texts ("Recent searches") into one screen-wide "Dismiss" item for
        // TalkBack. The card (a Surface) keeps taps from reaching it; TalkBack reaches it after the card.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(role = Role.Button) { onDismiss() }
                .semantics {
                    contentDescription = L.common.dismiss
                    traversalIndex = 1f
                }
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                // Header if typing something
                if (trimmed.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onSelectHistory(trimmed) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = ClaudeTerracotta,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = L.browser.screen.searchGoogleForTrimmed(trimmed),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = L.browser.screen.go,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = 135f } // North-East Arrow
                        )
                    }
                    HorizontalDivider(color = ai.antigem.theme.AppColors.border)
                }

                if (filteredHistory.isEmpty()) {
                    if (trimmed.isBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = L.browser.screen.noRecentSearchHistory,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (trimmed.isBlank()) L.browser.screen.recentSearches else L.browser.screen.historySuggestions,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            modifier = Modifier.semantics { heading() }
                        )
                        if (trimmed.isBlank() && historyItems.isNotEmpty()) {
                            Text(
                                text = L.browser.screen.clearAll2,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(role = Role.Button) { onClearAllHistory() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                    ) {
                        items(filteredHistory, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onSelectHistory(item.url) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp)
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.query,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.url != item.query) {
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // Copy into input button
                                IconButton(
                                    onClick = { onInsertHistory(item.query) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = L.browser.screen.insert,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = 45f } // North-West Arrow
                                    )
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                // Remove individual item
                                IconButton(
                                    onClick = { onRemoveHistory(item.id) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = L.common.delete,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keep the shortcut targets at a readable width, including in split screen. */
@Composable
private fun SpeedDialHomeView(
    shortcuts: List<BrowserSessionManager.SpeedDialShortcut>,
    onOpenShortcut: (BrowserSessionManager.SpeedDialShortcut) -> Unit,
    onAddShortcut: (String, String) -> Unit,
    onRemoveShortcut: (String) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var shortcutToDelete by remember { mutableStateOf<BrowserSessionManager.SpeedDialShortcut?>(null) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(76.dp),
            modifier = Modifier.widthIn(max = 620.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            items(shortcuts, key = { it.id }) { shortcut ->
                ShortcutItemView(
                    shortcut = shortcut,
                    onClick = { onOpenShortcut(shortcut) },
                    onLongClick = { shortcutToDelete = shortcut }
                )
            }
            item { AddShortcutItemView(onClick = { showAddDialog = true }) }
        }
    }

    // Add Shortcut Dialog
    if (showAddDialog) {
        var newTitle by remember { mutableStateOf("") }
        var newUrl by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(L.browser.screen.addShortcut, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text(L.common.name) },
                        placeholder = { Text("e.g. GitHub") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text(L.common.url) },
                        placeholder = { Text("https://github.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTitle.isNotBlank() && newUrl.isNotBlank()) {
                            onAddShortcut(newTitle.trim(), newUrl.trim())
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(L.common.add)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // Delete Shortcut Confirmation Dialog
    shortcutToDelete?.let { sc ->
        AlertDialog(
            onDismissRequest = { shortcutToDelete = null },
            title = { Text(L.browser.screen.removeShortcut) },
            text = { Text(L.browser.screen.removeTitleFromYourHomeShortcuts(sc.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveShortcut(sc.id)
                        shortcutToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.common.remove)
                }
            },
            dismissButton = {
                TextButton(onClick = { shortcutToDelete = null }) {
                    Text(L.common.cancel)
                }
            }
        )
    }
}

/**
 * Individual Speed Dial Circular Shortcut Item (with padded circle and clean typography)
 */
@Composable
private fun ShortcutItemView(
    shortcut: BrowserSessionManager.SpeedDialShortcut,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val isGoogle = shortcut.title.equals("google", ignoreCase = true)
    val isYouTube = shortcut.title.equals("youtube", ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = L.common.open) { onClick(); true }
                onLongClick(label = L.browser.screen.removeShortcut) { onLongClick(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongClick() }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            when {
                isGoogle -> {
                    Text(
                        text = "G",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4285F4),
                        fontFamily = FontFamily.SansSerif
                    )
                }
                isYouTube -> {
                    Text(
                        text = "▶",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF0000)
                    )
                }
                else -> {
                    Text(
                        text = shortcut.title.take(1).uppercase(),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = shortcut.title,
            style = ChatType.subtitle,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * "+" Button for Adding Speed Dial Shortcut
 */
@Composable
private fun AddShortcutItemView(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button) { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = L.browser.screen.addShortcut2,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = L.common.add,
            style = ChatType.subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}

/** Preview grid with per-tab swipe dismissal and undo. */
@Composable
private fun TabOverviewScreen(
    tabs: List<BrowserTabSession>,
    activeTabId: String?,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onDeleteAllTabs: () -> Unit,
    onCloseOverview: () -> Unit
) {
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var recentlyClosedTab by remember { mutableStateOf<BrowserTabSession?>(null) }
    var showUndoSnackbar by remember { mutableStateOf(false) }

    fun handleCloseTab(tabId: String) {
        val tab = tabs.find { it.id == tabId }
        if (tab != null) {
            recentlyClosedTab = tab
            showUndoSnackbar = true
        }
        onCloseTab(tabId)
    }

    LaunchedEffect(showUndoSnackbar) {
        if (showUndoSnackbar) {
            kotlinx.coroutines.delay(4000)
            showUndoSnackbar = false
            recentlyClosedTab = null
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            ToolHeader(L.browser.screen.tabsTitle(tabs.size), onBack = onCloseOverview) {
                TextButton(onClick = onCloseOverview) {
                    Text(L.common.done, style = ChatType.title)
                }
            }
        },
        bottomBar = {
            Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(54.dp)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // "Delete all" on bottom left
                    TextButton(
                        onClick = { showDeleteAllConfirm = true },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(L.browser.screen.deleteAll, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }

                    // "+" New Tab on bottom right
                    Button(
                        onClick = onNewTab,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(L.common.newTab, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom)
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == activeTabId
                    TabCardView(
                        tab = tab,
                        isSelected = isSelected,
                        onClick = { onSelectTab(tab.id) },
                        onClose = { handleCloseTab(tab.id) }
                    )
                }
            }

            // Floating Undo Banner for closed tab
            AnimatedVisibility(
                visible = showUndoSnackbar && recentlyClosedTab != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ai.antigem.theme.AppColors.inverseSurface,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, ai.antigem.theme.AppColors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = L.browser.screen.tabClosed,
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                        Text(
                            text = L.common.undo,
                            color = ClaudeTerracotta,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(role = Role.Button) {
                                    val toRestore = recentlyClosedTab
                                    if (toRestore != null) {
                                        BrowserSessionManager.instance.addNewTab(
                                            url = toRestore.url,
                                            title = toRestore.title,
                                            activate = true,
                                            desktopMode = toRestore.isDesktopMode
                                        )
                                    }
                                    showUndoSnackbar = false
                                    recentlyClosedTab = null
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            title = { Text(L.browser.screen.closeAllTabs) },
            text = { Text(L.browser.screen.areYouSureYouWantTo) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        onDeleteAllTabs()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.browser.screen.closeAll)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }
}

/**
 * Individual Tab Card in 2-Column Overview Grid (Screenshot 2)
 */
@Composable
private fun TabCardView(
    tab: BrowserTabSession,
    isSelected: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    var offsetX by remember { mutableStateOf(0f) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
            .graphicsLayer {
                translationX = offsetX
                alpha = (1f - (kotlin.math.abs(offsetX) / 280f)).coerceIn(0f, 1f)
            }
            .pointerInput(tab.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (kotlin.math.abs(offsetX) > 90f) {
                            onClose()
                        } else {
                            offsetX = 0f
                        }
                    },
                    onDragCancel = {
                        offsetX = 0f
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        offsetX += dragAmount
                    }
                )
            }
            .semantics {
                if (isSelected) stateDescription = L.browser.screen.selectedTab
                customActions = listOf(
                    CustomAccessibilityAction(L.browser.screen.closeTab) { onClose(); true }
                )
            }
            .clickable(role = Role.Button) { onClick() },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Card Header: Favicon/Icon + Title + Close Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (tab.url.startsWith("https://")) Icons.Default.Lock else Icons.Outlined.Language,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (tab.url.startsWith("https://")) ai.antigem.theme.AppColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        // "New Tab" is the stored placeholder title (compared elsewhere): shown in the app's language
                        text = (if (tab.title == "New Tab") L.common.newTab else tab.title).ifBlank { if (tab.url.isBlank()) L.common.home else tab.url },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // The browser MCP agent holds this tab (browser_lock); unlock it from the pill inside the tab
                if (tab.agentLocked) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .background(ClaudeTerracotta.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SmartToy,
                            contentDescription = L.browser.screen.lockedByAi,
                            tint = ClaudeTerracotta,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = L.browser.screen.ai,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ClaudeTerracotta,
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = L.browser.screen.closeTab,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Card Body: Live Preview Screenshot or Placeholder
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.TopCenter
            ) {
                val preview = tab.previewBitmap
                if (preview != null && !preview.isRecycled) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    ) {
                        Icon(
                            imageVector = if (tab.url.isBlank() || tab.url == "about:blank") Icons.Outlined.Home else Icons.Outlined.Language,
                            contentDescription = null,
                            tint = ClaudeTerracotta.copy(alpha = 0.5f),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (tab.url.isBlank() || tab.url == "about:blank") L.common.home else tab.url.substringAfter("://").substringBefore("/"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Diagnostic Error & Stall Overlay shown when a web page fails to load or hangs.
 */
@Composable
fun BrowserDiagnosticOverlay(
    tab: BrowserTabSession,
    isDark: Boolean,
    onReload: () -> Unit,
    onSearchGoogle: () -> Unit,
    onDismiss: () -> Unit
) {
    var showDetails by remember { mutableStateOf(false) }
    val lastErr = tab.lastError
    val isStalled = tab.isStalled
    val targetUrl = lastErr?.url ?: tab.url

    val title = when {
        isStalled -> L.browser.screen.pageLoadingStalled
        lastErr?.description?.contains("SSL", ignoreCase = true) == true -> L.browser.screen.sslSecurityWarning
        lastErr?.errorCode == -1 -> L.browser.screen.rendererProcessCrashed
        else -> L.browser.screen.unableToLoadPage
    }

    val description = when {
        isStalled -> L.browser.screen.thePageIsTakingUnusuallyLong
        !lastErr?.description.isNullOrBlank() -> lastErr?.description ?: L.browser.screen.anUnexpectedNetworkOrConnectionError
        else -> L.browser.screen.couldNotConnectToTheServer
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isDark) ai.antigem.theme.AppColors.background.copy(alpha = 0.94f)
                else ai.antigem.theme.AppColors.background.copy(alpha = 0.96f)
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = ai.antigem.theme.AppColors.card
            ),
            border = BorderStroke(1.dp, ai.antigem.theme.AppColors.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Icon
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(ClaudeTerracotta.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isStalled) Icons.Outlined.HourglassEmpty else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = ClaudeTerracotta,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ai.antigem.theme.AppColors.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Failing URL Pill
                if (targetUrl.isNotBlank() && targetUrl != "about:blank") {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ai.antigem.theme.AppColors.fill,
                        border = BorderStroke(0.8.dp, ai.antigem.theme.AppColors.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = targetUrl,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = ai.antigem.theme.AppColors.onBackground
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Error Description
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ai.antigem.theme.AppColors.textSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Expandable Telemetry / Console Logs
                val logCount = tab.consoleLogs.size
                val netCount = tab.networkErrors.size
                val recentLogs = remember(logCount, netCount) {
                    tab.consoleLogs.toList().takeLast(5)
                }
                if (recentLogs.isNotEmpty()) {
                    Surface(
                        onClick = { showDetails = !showDetails },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                stateDescription = if (showDetails) L.components.a11y.expanded else L.components.a11y.collapsed
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (showDetails) L.browser.screen.hideDiagnosticLogs else L.browser.screen.showDiagnosticLogsCount(recentLogs.size),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = ClaudeTerracotta
                            )
                            Icon(
                                imageVector = if (showDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = ClaudeTerracotta,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showDetails) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ai.antigem.theme.AppColors.fill,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                for (log in recentLogs) {
                                    val errColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    Text(
                                        text = "[${log.level}] ${log.message}",
                                        style = TextStyle(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = if (log.level == "ERROR") ai.antigem.theme.AppColors.danger else errColor
                                        ),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Action Buttons Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onReload,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ClaudeTerracotta,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(L.common.reload, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = onSearchGoogle,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(L.common.search, fontSize = 13.sp)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(L.common.dismiss, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Covers an AI-controlled Flow tab with an invisible touch blocker and a small see-through status pill near the
 * top, so the user can still watch the page. While the AI is working it only shows that; when the tab is locked
 * it offers a temporary unlock.
 */
@Composable
private fun BrowserAiLockOverlay(busy: Boolean, onScreen: Boolean, onUnlock: () -> Unit) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Only while this tab is on screen: the browser stays composed behind chat/Jarvis, and hide()/clearFocus act on
    // the whole app, so a plugin starting in the background would close the keyboard the user is typing with
    androidx.compose.runtime.LaunchedEffect(onScreen) {
        if (onScreen) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.40f),
            modifier = Modifier.padding(top = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = if (busy) 14.dp else 4.dp, top = 6.dp, bottom = 6.dp)
            ) {
                if (!busy) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (busy) L.browser.screen.aiIsWorking else L.browser.screen.controlledByAi,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                if (!busy) {
                    Spacer(modifier = Modifier.width(4.dp))
                    TextButton(
                        onClick = onUnlock,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(L.browser.screen.unlock, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ai.antigem.theme.AppColors.warning)
                    }
                }
            }
        }
    }
}
