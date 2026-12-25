package com.nshd.geminifreellm.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nshd.geminifreellm.ChatViewModel
import com.nshd.geminifreellm.R
import com.nshd.geminifreellm.BuildConfig
import com.nshd.geminifreellm.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.drawWithContent


/** Routes explicit phone actions first; all other recognized speech remains normal chat dictation. */
internal fun handleVoiceTranscript(
    context: android.content.Context,
    transcript: String,
    onDraft: (String) -> Unit,
    onNotice: (String?) -> Unit
) {
    if (!executeVoiceAppLaunch(context, transcript) { onNotice(it) }) {
        onDraft(transcript.trim())
    }
}

/** Parses explicit, direct app-launch phrases; other speech remains ordinary chat dictation. */
internal enum class VoiceSystemAction { GENERAL_SETTINGS, WIFI_SETTINGS, BLUETOOTH_SETTINGS }

/** Recognizes only explicit settings-navigation requests; it never toggles radios silently. */
internal fun parseVoiceSystemAction(transcript: String): VoiceSystemAction? {
    val normalized = transcript.trim().lowercase()
        .replace(Regex("[.!?]+$"), "")
        .replace(Regex("\\s+"), " ")
    return when (normalized) {
        "open settings", "open phone settings", "launch settings", "start settings" -> VoiceSystemAction.GENERAL_SETTINGS
        "open wi-fi settings", "open wifi settings", "open wi fi settings", "open wi-fi", "open wifi" -> VoiceSystemAction.WIFI_SETTINGS
        "open bluetooth settings", "open bluetooth" -> VoiceSystemAction.BLUETOOTH_SETTINGS
        else -> null
    }
}

internal fun parseVoiceAppLaunchCommand(transcript: String): String? {
    val match = Regex("^(?:please\\s+)?(?:open|launch|start|switch to)\\s+(.+?)[.!?]*$", RegexOption.IGNORE_CASE)
        .matchEntire(transcript.trim()) ?: return null
    return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
}

/** Executes only an explicit app-launch request, using Android's launcher-visible apps. */
private fun executeVoiceAppLaunch(context: android.content.Context, transcript: String, onNotice: (String) -> Unit): Boolean {
    val systemAction = parseVoiceSystemAction(transcript)
    if (systemAction != null) {
        val action = when (systemAction) {
            VoiceSystemAction.GENERAL_SETTINGS -> android.provider.Settings.ACTION_SETTINGS
            VoiceSystemAction.WIFI_SETTINGS -> android.provider.Settings.ACTION_WIFI_SETTINGS
            VoiceSystemAction.BLUETOOTH_SETTINGS -> android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
        }
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            onNotice("This Android version doesn't provide that settings screen.")
            true
        } catch (_: SecurityException) {
            onNotice("Android blocked opening that settings screen.")
            true
        }
    }
    val requestedApp = parseVoiceAppLaunchCommand(transcript) ?: return false
    val packageManager = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val matchingApp = packageManager.queryIntentActivities(launcherIntent, 0).firstOrNull { resolve ->
        resolve.loadLabel(packageManager).toString().trim().equals(requestedApp, ignoreCase = true)
    }
    if (matchingApp == null) {
        onNotice("I couldn't find an installed app named \"$requestedApp\". Try the app's exact launcher name.")
        return true
    }
    val launchIntent = packageManager.getLaunchIntentForPackage(matchingApp.activityInfo.packageName)
    if (launchIntent == null) {
        onNotice("Android did not provide a launch action for $requestedApp.")
        return true
    }
    return try {
        context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        onNotice("I couldn't open $requestedApp.")
        true
    } catch (_: SecurityException) {
        onNotice("Android blocked opening $requestedApp.")
        true
    }
}

/** Silver lighting gradient for button/navigation borders: bright top-left
 *  highlight shading to dark, like a machined metal edge. */
private fun silverBorderBrush(): Brush = Brush.linearGradient(listOf(
    Color(0xFFF7F9FC), Color(0xFF9AA3B5), Color(0xFF3E4454),
    Color(0xFFC3CAD8), Color(0xFF6E7688)
))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeLlmApp(vm: ChatViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var settings by rememberSaveable { mutableStateOf(false) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var settingsProvider by rememberSaveable { mutableStateOf<String?>(null) }
    val mode = runCatching { ThemeMode.valueOf(state.settings.theme) }.getOrDefault(ThemeMode.LIGHT)
    GeminiTheme(mode, state.settings.reducedMotion) {
        when {
            state.loading -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading your chats" })
            }
            state.storageBlocked -> Surface(Modifier.fillMaxSize()) {
                Column(Modifier.systemBarsPadding().padding(Design.page), verticalArrangement = Arrangement.Center) {
                    Text("Could not open local data", style = MaterialTheme.typography.titleLarge)
                    Text(state.notice.orEmpty(), Modifier.padding(top = Design.medium))
                }
            }
            diagnostics -> DiagnosticsScreen(vm.diagnostics, onAsk = { vm.diagnose(it); diagnostics = false; settings = false }, onBack = { diagnostics = false })
            settings -> SettingsScreen(state.settings, vm::testConnection, vm::saveSettings, { settings = false },
                initialProvider = settingsProvider?.let(Provider::valueOf) ?: state.settings.selected, onDiagnostics = { diagnostics = true },
                onExportBackup = vm::exportBackup, onImportBackup = vm::importBackup)
            else -> ChatWorkspace(state, vm, onSettings = { settingsProvider = null; settings = true },
                onProviderSettings = { settingsProvider = it.name; settings = true })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatWorkspace(state: ChatViewModel.State, vm: ChatViewModel, onSettings: () -> Unit, onProviderSettings: (Provider) -> Unit) {
    val chat = state.active ?: return
    var canvas by rememberSaveable { mutableStateOf(false) }
    var pendingCanvas by remember { mutableStateOf<CanvasDocument?>(null) }
    var media by rememberSaveable { mutableStateOf(false) }
    var jarvis by rememberSaveable { mutableStateOf(false) }
    if (canvas) { CanvasScreen(chat.canvas, vm::saveCanvas, vm::askAboutCanvas, { canvas = false }); return }
    if (media) { MediaScreen(state.settings, { media = false }); return }
    if (jarvis) {
        JarvisScreen(state.settings, vm, onBack = { jarvis = false }, onSettings = { jarvis = false; onSettings() }, onChat = { jarvis = false })
        return
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var models by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val busy = state.generatingId == chat.id
    val auroraChat = state.settings.chatStyle == ChatStyle.AURORA.name
    val chatScrollStates = rememberSaveableStateHolder()
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::attach) }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { transcript ->
            handleVoiceTranscript(context, transcript, vm::draft, vm::notice)
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let { snackbar.showSnackbar(it); vm.notice(null) }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        HistoryDrawer(state, vm, onClose = { scope.launch { drawer.close() } }, onSettings = {
            scope.launch { drawer.close() }; onSettings()
        }, onCanvas = { scope.launch { drawer.close() }; canvas = true },
            onMedia = { scope.launch { drawer.close() }; media = true },
            onShare = { scope.launch { drawer.close() }; export = true })
    }) {
        Box(Modifier.fillMaxSize()) {
            // Content scrolls under the floating bars; top/bottom edge fades
            // melt it into the canvas while scrolling.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (chat.messages.isEmpty()) WelcomeState(onPrompt = vm::draft, onSettings = onSettings,
                    needsConnection = state.settings.active.apiKey.isBlank(), modifier = Modifier.widthIn(max = Design.readingWidth).fillMaxSize())
                else chatScrollStates.SaveableStateProvider(chat.id) { ConversationMessages(chat, busy, vm, onSettings, state.settings) { code, language ->
                    val document = CanvasDocument("Untitled", language, code)
                    if (chat.canvas.code.isNotBlank() && chat.canvas.code != code) pendingCanvas = document
                    else { vm.saveCanvas(document); canvas = true }
                } }
            }
            val canvasColor = MaterialTheme.colorScheme.background
            Box(Modifier.fillMaxWidth().height(110.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(canvasColor, canvasColor.copy(alpha = 0.85f), Color.Transparent))))
            Box(Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, canvasColor.copy(alpha = 0.88f), canvasColor))))
            // Floating top navigation: no solid background, silver-rimmed controls.
            Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { scope.launch { drawer.open() } }, shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, silverBorderBrush()), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Menu, "Open chat history", Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(onClick = { models = true }, shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, silverBorderBrush()),
                    modifier = Modifier.widthIn(max = 230.dp)) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("FreeLLM AI", style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Icon(Icons.Outlined.KeyboardArrowDown, "Choose AI model", Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (state.settings.autoRouting) "Auto · all providers" else state.settings.active.model.ifBlank { "Choose a model" },
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(onClick = onSettings, shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, silverBorderBrush()), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Settings, "Settings", Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            // Floating composer: no bar background behind it.
            Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).imePadding().navigationBarsPadding(),
                contentAlignment = Alignment.Center) {
                Composer(chat, busy, state.settings.reducedMotion, state.preparing, vm::draft, { if (state.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.send() }, vm::stop,
                    skills = state.settings.agent.invokableSkills(),
                    onAttach = { attachmentPicker.launch(arrayOf("image/*", "text/*", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/json")) },
                    onVoice = {
                        try { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message")) }
                        catch (_: android.content.ActivityNotFoundException) { vm.notice("Speech input is not installed. You can use your keyboard's microphone.") }
                    }, onRemove = vm::removeAttachment, aurora = auroraChat)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp))
        }
    }
    pendingCanvas?.let { document -> AlertDialog(onDismissRequest = { pendingCanvas = null }, title = { Text("Replace this chat's canvas?") },
        text = { Text("Opening this code will replace the current canvas. Export existing work first if you want to keep both.") },
        confirmButton = { TextButton(onClick = { vm.saveCanvas(document); pendingCanvas = null; canvas = true }) { Text("Replace") } },
        dismissButton = { TextButton(onClick = { pendingCanvas = null }) { Text("Cancel") } }) }
    if (models) ModelPicker(state, vm, onDismiss = { models = false }, onManage = { models = false; onProviderSettings(it) })
    if (export) AlertDialog(onDismissRequest = { export = false }, title = { Text("Share this conversation?") },
        text = { Text("This includes messages and extracted document text. API keys and image files are excluded.") },
        confirmButton = { TextButton(onClick = {
            export = false
            val text = buildString {
                append("# ${chat.title}\n\n")
                chat.messages.forEach { message ->
                    append("${message.role.name.lowercase()}: ${message.text}\n\n")
                    message.attachments.forEach { append("[${it.name}]\n${it.text}\n\n") }
                }
            }
            if (text.length > 150_000) vm.notice("This chat is too large to share as text. Copy individual messages instead.")
            else try { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share conversation")) }
            catch (_: android.content.ActivityNotFoundException) { vm.notice("No app is available to share text.") }
        }) { Text("Share") } }, dismissButton = { TextButton(onClick = { export = false }) { Text("Cancel") } })
}

@Composable
private fun HistoryDrawer(state: ChatViewModel.State, vm: ChatViewModel, onClose: () -> Unit, onSettings: () -> Unit,
                          onCanvas: () -> Unit, onMedia: () -> Unit, onShare: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var archived by rememberSaveable { mutableStateOf(false) }
    var rename by remember { mutableStateOf<Conversation?>(null) }
    var delete by remember { mutableStateOf<Conversation?>(null) }
    val filtered by produceState(emptyList<Conversation>(), state.chats, query, archived) {
        if (query.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            state.chats.filter { it.archived == archived && (query.isBlank() || it.title.contains(query, true) || it.messages.any { m -> m.text.contains(query, true) }) }
                .sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt })
        }
    }
    ModalDrawerSheet(modifier = Modifier.widthIn(max = 340.dp).imePadding(), drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(Design.page), verticalAlignment = Alignment.CenterVertically) {
            Text("FreeLLM AI", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            var actionsMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { actionsMenu = true }) { Icon(Icons.Outlined.MoreVert, "Chat actions") }
                DropdownMenu(actionsMenu, { actionsMenu = false }) {
                    DropdownMenuItem(text = { Text("Coding canvas") }, onClick = { actionsMenu = false; onCanvas() },
                        leadingIcon = { Icon(Icons.Outlined.Code, null) })
                    DropdownMenuItem(text = { Text("Create image or video") }, onClick = { actionsMenu = false; onMedia() },
                        leadingIcon = { Icon(Icons.Outlined.Palette, null) })
                    DropdownMenuItem(text = { Text("Share conversation") },
                        enabled = state.active?.messages?.isNotEmpty() == true,
                        onClick = { actionsMenu = false; onShare() },
                        leadingIcon = { Icon(Icons.Outlined.Share, null) })
                }
            }
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close history") }
        }
        FilledTonalButton(onClick = { vm.newChat(); onClose() }, modifier = Modifier.fillMaxWidth().padding(horizontal = Design.page)) {
            Icon(Icons.Outlined.Edit, null); Spacer(Modifier.width(Design.small)); Text("New chat")
        }
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth().padding(Design.page), singleLine = true,
            placeholder = { Text("Search your chats") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = Design.card,
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } })
        Row(Modifier.padding(horizontal = Design.page), horizontalArrangement = Arrangement.spacedBy(Design.small)) {
            FilterChip(selected = !archived, onClick = { archived = false }, label = { Text("Chats") })
            FilterChip(selected = archived, onClick = { archived = true }, label = { Text("Archived") })
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Design.medium), verticalArrangement = Arrangement.spacedBy(Design.tiny)) {
            if (filtered.isEmpty()) item {
                Text(if (query.isNotBlank()) "No matching chats" else if (archived) "Archived chats appear here" else "Your conversations will appear here",
                    Modifier.padding(Design.medium), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val pinned = filtered.filter { it.pinned }
            val recent = filtered.filterNot { it.pinned }
            if (pinned.isNotEmpty()) item { Text("Pinned", Modifier.padding(Design.medium).semantics { heading() }, style = MaterialTheme.typography.labelLarge) }
            items(pinned, key = { it.id }) { chat -> HistoryRow(chat, state.activeId, { vm.select(chat.id); onClose() }, { vm.pin(chat.id) }, { vm.archive(chat.id) }, { rename = chat }, { delete = chat }) }
            if (recent.isNotEmpty()) item { Text(if (archived) "Archived" else "Recent", Modifier.padding(Design.medium).semantics { heading() }, style = MaterialTheme.typography.labelLarge) }
            items(recent, key = { it.id }) { chat -> HistoryRow(chat, state.activeId, { vm.select(chat.id); onClose() }, { vm.pin(chat.id) }, { vm.archive(chat.id) }, { rename = chat }, { delete = chat }) }
        }
        ListItem(headlineContent = { Text("Settings") }, supportingContent = { Text("Providers, appearance & privacy") },
            leadingContent = { Icon(Icons.Outlined.Settings, null) }, modifier = Modifier.clickable(onClick = onSettings),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow))
        Text("FreeLLM AI · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            modifier = Modifier.padding(horizontal = Design.page, vertical = Design.small),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Hoisted above the conditional: remember() inside ?.let is unsupported.
    // Keyed by the rename target so switching chats still resets the field.
    var renameTitle by remember(rename?.id) { mutableStateOf(rename?.title ?: "") }
    rename?.let { chat ->
        AlertDialog(onDismissRequest = { rename = null }, title = { Text("Rename chat") }, text = {
            OutlinedTextField(renameTitle, { renameTitle = it.take(100) }, label = { Text("Chat title") }, singleLine = true)
        }, confirmButton = { TextButton(onClick = { vm.rename(chat.id, renameTitle); rename = null }, enabled = renameTitle.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton(onClick = { rename = null }) { Text("Cancel") } })
    }
    delete?.let { chat ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Delete chat?") }, text = { Text("“${chat.title}” will be permanently removed from this device.") },
            confirmButton = { TextButton(onClick = { vm.delete(chat.id); delete = null }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Cancel") } })
    }
}

@Composable
private fun HistoryRow(chat: Conversation, active: String, select: () -> Unit, pin: () -> Unit, archive: () -> Unit, rename: () -> Unit, delete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Surface(onClick = select, shape = Design.card, color = if (chat.id == active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().semantics { selected = chat.id == active }) {
        Row(Modifier.padding(start = Design.medium), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (chat.pinned) Icons.Outlined.PushPin else Icons.Outlined.ChatBubbleOutline, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(horizontal = Design.medium, vertical = Design.small)) {
                Text(chat.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(if (chat.draft.isNotBlank()) "Draft · ${chat.draft}" else chat.messages.lastOrNull { it.role != ChatMessage.Role.ERROR }?.text.orEmpty().ifBlank { "New conversation" },
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreHoriz, "Actions for ${chat.title}") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(if (chat.pinned) "Unpin" else "Pin") }, onClick = { menu = false; pin() })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; rename() })
                    DropdownMenuItem(text = { Text(if (chat.archived) "Unarchive" else "Archive") }, onClick = { menu = false; archive() })
                    DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; delete() })
                }
            }
        }
    }
}

@Composable
private fun WelcomeState(onPrompt: (String) -> Unit, onSettings: () -> Unit, needsConnection: Boolean, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(76.dp))
        // Owner-supplied liquid-chrome orb at reference size (~80% of screen
        // width). Grading: silver ambient glow into the canvas, double metallic
        // rim (sweep-gradient outer + hairline inner), top sheen, bottom melt.
        Box(Modifier.size(348.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(
                Color(0xFFC7CEDD).copy(alpha = 0.16f),
                Color(0xFF8E97AC).copy(alpha = 0.07f),
                Color.Transparent
            ))))
            Box(Modifier.size(325.dp).clip(CircleShape)) {
                Image(painterResource(R.drawable.orb_hero), "FreeLLM orb",
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 1.32f; scaleY = 1.32f; translationY = -14f
                    }, contentScale = ContentScale.Crop)
                // Top-left light sheen for reflective depth.
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                    start = Offset(0f, 0f), end = Offset(420f, 520f))))
                // Bottom melt into the canvas, like the reference.
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0.68f to Color.Transparent,
                    1f to MaterialTheme.colorScheme.background.copy(alpha = 0.92f))))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("What can I help with?", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Your ideas. Your choice of AI.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        val suggestions = listOf(
            Triple(Icons.Outlined.EditNote, "Write or edit", "Help me write a clear, thoughtful message about "),
            Triple(Icons.Outlined.Lightbulb, "Explore an idea", "Help me brainstorm ideas for "),
            Triple(Icons.AutoMirrored.Outlined.Article, "Make it simple", "Explain this in simple terms: "),
            Triple(Icons.Outlined.Code, "Build something", "Help me debug this code: ")
        )
        // One orchestrated entrance for the suggestion cards; static when motion is reduced.
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        val staggerMs = if (motionEnabled()) 70 else 0
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            suggestions.chunked(2).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { colIndex, (icon, label, prompt) ->
                        val index = rowIndex * 2 + colIndex
                        AnimatedVisibility(visible = entered, modifier = Modifier.weight(1f),
                            enter = fadeIn(tween(280, delayMillis = index * staggerMs)) +
                                slideInVertically(tween(280, delayMillis = index * staggerMs)) { it / 5 },
                            exit = fadeOut()) {
                            SuggestionCard(icon, label) {
                                onPrompt(if (label == "Build something") randomBuildPrompt() else prompt)
                            }
                        }
                    }
                }
            }
        }
        if (needsConnection) {
            Spacer(Modifier.height(Design.medium))
            TextButton(onClick = onSettings) { Text("Connect your AI provider") }
        }
        Spacer(Modifier.height(Design.large))
    }
}

/** Compact 2×2 suggestion tile: icon badge top-left, label bottom-left, ↗ bottom-right. */
@Composable
private fun SuggestionCard(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(onClick = onClick, interactionSource = interaction, shape = RoundedCornerShape(16.dp),
        color = if (pressed) MaterialTheme.colorScheme.surfaceContainerHighest
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, silverBorderBrush()),
        modifier = Modifier.fillMaxWidth().height(88.dp)
            .graphicsLayer { val s = if (pressed) 0.98f else 1f; scaleX = s; scaleY = s }) {
        Box(Modifier.padding(14.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.size(28.dp).align(Alignment.TopStart)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(label, Modifier.align(Alignment.BottomStart).padding(end = 24.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.NorthEast, null, Modifier.size(18.dp).align(Alignment.BottomEnd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


/** Pool of detailed "master prompts" for the "Build something" suggestion chip — a different one fills the composer on every tap. */
private val buildMasterPrompts = listOf(
    """Act as a senior mobile product designer and Android engineer. Design a complete concept for a habit-tracking app that plays like an RPG: the user creates a hero avatar, daily habits become quests with XP, streaks unlock gear and titles, and missed days trigger "boss battles" (recovery challenges instead of guilt). Cover: 1) one-line pitch, 2) the core daily loop, 3) XP/progression curve with 3 quest archetypes and concrete examples, 4) streak-recovery mechanics, 5) a dark-fantasy-meets-clean-minimal UI direction, 6) anti-churn mechanics, 7) an MVP feature list a solo dev could ship in Kotlin + Jetpack Compose in 6 weeks.""".trimIndent(),
    """Act as a senior product strategist and full-stack engineer. Design an AI study planner for university students: it takes a syllabus + exam date and auto-generates a spaced-repetition schedule, adapts when the student falls behind, and quizzes them with generated questions. Cover: 1) one-line pitch, 2) onboarding flow (how it learns the syllabus), 3) the scheduling algorithm in plain steps, 4) the "fall behind" recovery UX, 5) quiz generation approach, 6) UI direction (calm, focused, exam-season aesthetic), 7) data model sketch, 8) MVP scope for a solo dev.""".trimIndent(),
    """Act as a fintech product designer and engineer. Design a personal finance dashboard for a 22-year-old student with irregular income: automatic spend categorization from SMS/bank exports, a "safe to spend" daily number, and gentle nudges instead of shame. Cover: 1) one-line pitch, 2) data ingestion approach (manual import, no bank APIs), 3) the "safe to spend" calculation, 4) 3 behavioral nudges backed by real psychology, 5) dashboard layout and visual language, 6) privacy architecture (everything local-first), 7) MVP feature list.""".trimIndent(),
    """Act as a senior UX designer and engineer. Design a minimalist journaling app with mood analytics: one-tap daily check-ins, freeform entries, and automatic insights ("your mood dips every Sunday evening"). Cover: 1) one-line pitch, 2) the 30-second daily entry flow, 3) what gets tracked vs. deliberately NOT tracked, 4) the insights engine (simple, explainable, no black boxes), 5) visual design (warm, paper-like, calm), 6) streak mechanics that don't punish, 7) export/backup story, 8) MVP scope.""".trimIndent(),
    """Act as a product designer and engineer. Design a local-first recipe manager + weekly meal planner: save recipes from links, auto-generate a weekly plan from what's in the fridge, and produce one smart grocery list. Cover: 1) one-line pitch, 2) recipe import flow (link paste → clean parse), 3) the "cook from your fridge" matching logic, 4) weekly planner UX, 5) grocery list deduplication and aisle grouping, 6) visual direction (warm, food-magazine feel), 7) offline-first data architecture, 8) MVP scope.""".trimIndent(),
    """Act as a game designer and Android engineer. Design a Pomodoro focus timer disguised as a game: each focus session grows a virtual creature/plant, distractions "attack" it, and friends can co-focus in shared rooms. Cover: 1) one-line pitch, 2) the core session loop, 3) the creature growth/evolution system, 4) distraction mechanics (gentle, not punishing), 5) social co-focus rooms, 6) art direction (cozy pixel-art meets modern minimal), 7) notification/Do-Not-Disturb integration strategy, 8) MVP scope for a solo dev.""".trimIndent(),
    """Act as a senior web designer and creative developer. Design a portfolio website concept for a multi-skilled builder (developer + designer + student): a single-page site that feels like a premium product launch, not a resume. Cover: 1) the narrative arc of the page (section by section), 2) a distinctive visual identity (typography, color, motion), 3) 3 interactive moments that make visitors remember it, 4) project case-study template, 5) performance budget and tech approach (static, fast, free hosting), 6) what NOT to include.""".trimIndent(),
    """Act as a learning-science expert and app engineer. Design a language-learning flashcard app built on real spaced repetition (SM-2/FSRS): smart card scheduling, sentence mining from anything the user reads, and pronunciation practice. Cover: 1) one-line pitch, 2) how FSRS scheduling works in plain language, 3) the "sentence mine" flow (text → cards in 3 taps), 4) daily review session UX that stays under 15 minutes, 5) motivation without streak-anxiety, 6) visual direction, 7) offline-first sync design, 8) MVP scope.""".trimIndent(),
    """Act as a fitness coach and app engineer. Design a workout planner for beginners training at home with minimal equipment: adaptive plans that adjust to soreness feedback, video-free exercise guidance using animated diagrams, and progress photos with privacy. Cover: 1) one-line pitch, 2) the adaptive plan engine (how feedback changes next week's plan), 3) exercise instruction UX without videos, 4) rest-day and deload logic, 5) progress tracking that isn't just weight, 6) visual direction (energetic but not gym-bro), 7) MVP scope.""".trimIndent(),
    """Act as a senior product designer and engineer. Design an offline-first personal knowledge base ("second brain") for a student: quick capture from anywhere, automatic linking between notes, and a weekly review ritual. Cover: 1) one-line pitch, 2) the 5-second capture flow, 3) how auto-linking works without being creepy, 4) the weekly review UX, 5) folder-vs-graph organization philosophy, 6) visual design (calm, paper-like, fast), 7) local-first sync architecture, 8) MVP scope for a solo dev."""
)

/** Picks a different master prompt every tap — "Build something" never repeats itself back-to-back. */
private var lastBuildPromptIndex = -1
private fun randomBuildPrompt(): String {
    if (buildMasterPrompts.size < 2) return buildMasterPrompts.first()
    var i: Int
    do { i = buildMasterPrompts.indices.random() } while (i == lastBuildPromptIndex)
    lastBuildPromptIndex = i
    return buildMasterPrompts[i]
}

/** Pool of detailed "master prompts" for the "Build something" suggestion chip — a different one fills the composer on every tap. */
private val buildMasterPrompts = listOf(
    """Act as a senior mobile product designer and Android engineer. Design a complete concept for a habit-tracking app that plays like an RPG: the user creates a hero avatar, daily habits become quests with XP, streaks unlock gear and titles, and missed days trigger "boss battles" (recovery challenges instead of guilt). Cover: 1) one-line pitch, 2) the core daily loop, 3) XP/progression curve with 3 quest archetypes and concrete examples, 4) streak-recovery mechanics, 5) a dark-fantasy-meets-clean-minimal UI direction, 6) anti-churn mechanics, 7) an MVP feature list a solo dev could ship in Kotlin + Jetpack Compose in 6 weeks.""".trimIndent(),
    """Act as a senior product strategist and full-stack engineer. Design an AI study planner for university students: it takes a syllabus + exam date and auto-generates a spaced-repetition schedule, adapts when the student falls behind, and quizzes them with generated questions. Cover: 1) one-line pitch, 2) onboarding flow (how it learns the syllabus), 3) the scheduling algorithm in plain steps, 4) the "fall behind" recovery UX, 5) quiz generation approach, 6) UI direction (calm, focused, exam-season aesthetic), 7) data model sketch, 8) MVP scope for a solo dev.""".trimIndent(),
    """Act as a fintech product designer and engineer. Design a personal finance dashboard for a 22-year-old student with irregular income: automatic spend categorization from SMS/bank exports, a "safe to spend" daily number, and gentle nudges instead of shame. Cover: 1) one-line pitch, 2) data ingestion approach (manual import, no bank APIs), 3) the "safe to spend" calculation, 4) 3 behavioral nudges backed by real psychology, 5) dashboard layout and visual language, 6) privacy architecture (everything local-first), 7) MVP feature list.""".trimIndent(),
    """Act as a senior UX designer and engineer. Design a minimalist journaling app with mood analytics: one-tap daily check-ins, freeform entries, and automatic insights ("your mood dips every Sunday evening"). Cover: 1) one-line pitch, 2) the 30-second daily entry flow, 3) what gets tracked vs. deliberately NOT tracked, 4) the insights engine (simple, explainable, no black boxes), 5) visual design (warm, paper-like, calm), 6) streak mechanics that don't punish, 7) export/backup story, 8) MVP scope.""".trimIndent(),
    """Act as a product designer and engineer. Design a local-first recipe manager + weekly meal planner: save recipes from links, auto-generate a weekly plan from what's in the fridge, and produce one smart grocery list. Cover: 1) one-line pitch, 2) recipe import flow (link paste → clean parse), 3) the "cook from your fridge" matching logic, 4) weekly planner UX, 5) grocery list deduplication and aisle grouping, 6) visual direction (warm, food-magazine feel), 7) offline-first data architecture, 8) MVP scope.""".trimIndent(),
    """Act as a game designer and Android engineer. Design a Pomodoro focus timer disguised as a game: each focus session grows a virtual creature/plant, distractions "attack" it, and friends can co-focus in shared rooms. Cover: 1) one-line pitch, 2) the core session loop, 3) the creature growth/evolution system, 4) distraction mechanics (gentle, not punishing), 5) social co-focus rooms, 6) art direction (cozy pixel-art meets modern minimal), 7) notification/Do-Not-Disturb integration strategy, 8) MVP scope for a solo dev.""".trimIndent(),
    """Act as a senior web designer and creative developer. Design a portfolio website concept for a multi-skilled builder (developer + designer + student): a single-page site that feels like a premium product launch, not a resume. Cover: 1) the narrative arc of the page (section by section), 2) a distinctive visual identity (typography, color, motion), 3) 3 interactive moments that make visitors remember it, 4) project case-study template, 5) performance budget and tech approach (static, fast, free hosting), 6) what NOT to include.""".trimIndent(),
    """Act as a learning-science expert and app engineer. Design a language-learning flashcard app built on real spaced repetition (SM-2/FSRS): smart card scheduling, sentence mining from anything the user reads, and pronunciation practice. Cover: 1) one-line pitch, 2) how FSRS scheduling works in plain language, 3) the "sentence mine" flow (text → cards in 3 taps), 4) daily review session UX that stays under 15 minutes, 5) motivation without streak-anxiety, 6) visual direction, 7) offline-first sync design, 8) MVP scope.""".trimIndent(),
    """Act as a fitness coach and app engineer. Design a workout planner for beginners training at home with minimal equipment: adaptive plans that adjust to soreness feedback, video-free exercise guidance using animated diagrams, and progress photos with privacy. Cover: 1) one-line pitch, 2) the adaptive plan engine (how feedback changes next week's plan), 3) exercise instruction UX without videos, 4) rest-day and deload logic, 5) progress tracking that isn't just weight, 6) visual direction (energetic but not gym-bro), 7) MVP scope.""".trimIndent(),
    """Act as a senior product designer and engineer. Design an offline-first personal knowledge base ("second brain") for a student: quick capture from anywhere, automatic linking between notes, and a weekly review ritual. Cover: 1) one-line pitch, 2) the 5-second capture flow, 3) how auto-linking works without being creepy, 4) the weekly review UX, 5) folder-vs-graph organization philosophy, 6) visual design (calm, paper-like, fast), 7) local-first sync architecture, 8) MVP scope for a solo dev."""
)

/** Picks a different master prompt every tap — "Build something" never repeats itself back-to-back. */
private var lastBuildPromptIndex = -1
private fun randomBuildPrompt(): String {
    if (buildMasterPrompts.size < 2) return buildMasterPrompts.first()
    var i: Int
    do { i = buildMasterPrompts.indices.random() } while (i == lastBuildPromptIndex)
    lastBuildPromptIndex = i
    return buildMasterPrompts[i]
}

@Composable
private fun ConversationMessages(chat: Conversation, busy: Boolean, vm: ChatViewModel, onSettings: () -> Unit, settings: AppSettings, onCanvas: (String, String) -> Unit) {
    val aurora = settings.chatStyle == ChatStyle.AURORA.name
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var follow by rememberSaveable { mutableStateOf(true) }
    // Continuation can only resume the tail of the conversation (anything
    // after the target may only be error notices) — the same rule the
    // ViewModel's continuation plan enforces.
    val lastContentIndex = chat.messages.indexOfLast { it.role != ChatMessage.Role.ERROR }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    suspend fun scrollToLatest() {
        if (chat.messages.isNotEmpty()) {
            // Single-step bottom alignment: a maximal scroll offset clamps to
            // the end of the last item, so an over-viewport reply's bottom
            // lands in view without the intermediate top-aligned position (and
            // stale layoutInfo size read) of a scrollToItem + scrollBy pair —
            // that two-step could flash or jitter while the last item is
            // still growing during streaming.
            list.scrollToItem(chat.messages.lastIndex, Int.MAX_VALUE)
        }
    }
    // Scroll position changes frequently. Derive the jump affordance separately so
    // unrelated message content does not need to recompose on every scroll delta.
    val showJumpToLatest by remember(list, follow) {
        derivedStateOf { !follow && list.canScrollForward }
    }
    val lastText = chat.messages.lastOrNull()?.text
    LaunchedEffect(dragging) { if (dragging) follow = false }
    LaunchedEffect(list) { snapshotFlow { list.canScrollForward }.collect { if (!it && !dragging) follow = true } }
    LaunchedEffect(chat.messages.count { it.role == ChatMessage.Role.USER }) { follow = true }
    LaunchedEffect(chat.messages.size, lastText, busy) {
        if (follow && !dragging && chat.messages.isNotEmpty()) { withFrameNanos { }; scrollToLatest() }
    }
    Box(Modifier.widthIn(max = Design.readingWidth).fillMaxSize()) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Design.page, end = Design.page, top = 88.dp, bottom = 128.dp), verticalArrangement = Arrangement.spacedBy(if (aurora) 14.dp else if (settings.compactSpacing) Design.medium else Design.page)) {
            itemsIndexed(chat.messages, key = { _, it -> it.id }, contentType = { _, it -> it.role }) { index, message ->
                val rowBusy = busy && message == chat.messages.lastOrNull()
                val rowCanRetry = !busy && message == chat.messages.lastOrNull() && message.role != ChatMessage.Role.USER
                val rowContinueState = continueButtonState(message, isTail = index == lastContentIndex,
                    isGeneratingThis = rowBusy)
                if (aurora) AuroraMessageRow(message, rowBusy, canRetry = rowCanRetry,
                    onRetry = vm::retry, onEdit = { vm.edit(message) }, canEdit = !busy, onSettings = onSettings,
                    showTimestamps = settings.showTimestamps, onCanvas = onCanvas, onContinue = vm::continueGeneration,
                    continueState = rowContinueState,
                    onToggleChecklist = { itemIndex -> vm.toggleChecklist(message.id, itemIndex) },
                    isLatest = index == chat.messages.lastIndex)
                else MessageRow(message, rowBusy, canRetry = rowCanRetry,
                    onRetry = vm::retry, onEdit = { vm.edit(message) }, canEdit = !busy, onSettings = onSettings,
                    showTimestamps = settings.showTimestamps, onCanvas = onCanvas, onContinue = vm::continueGeneration,
                    continueState = rowContinueState,
                    onToggleChecklist = { itemIndex -> vm.toggleChecklist(message.id, itemIndex) })
            }
        }
        AnimatedVisibility(visible = showJumpToLatest,
            modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(if (settings.reducedMotion) 0 else 160)), exit = fadeOut(tween(if (settings.reducedMotion) 0 else 120))) {
        SmallFloatingActionButton(onClick = {
            follow = true; scope.launch { scrollToLatest() }
        }, modifier = Modifier.padding(Design.small), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Icon(Icons.Outlined.ArrowDownward, "Jump to latest message")
        }
        }
    }
}

/** Visibility of a message's Continue affordance. */
internal enum class ContinueButtonState { HIDDEN, READY }

/**
 * A reply offers continuation only when [ChatMessage.isContinuable] says so
 * AND it is the tail of the conversation (nothing but error notices after
 * it) — the same rule ChatViewModel's continuation plan enforces, so the
 * button never appears when tapping it would do nothing. While any
 * generation is in flight for this message — including its own
 * continuation — the button renders nothing at all; the composer's stop
 * control already signals the activity.
 */
internal fun continueButtonState(message: ChatMessage, isTail: Boolean, isGeneratingThis: Boolean): ContinueButtonState = when {
    isGeneratingThis -> ContinueButtonState.HIDDEN
    isTail && message.isContinuable -> ContinueButtonState.READY
    else -> ContinueButtonState.HIDDEN
}

/**
 * The [ Continue generating ] affordance shown on its own line below an
 * unfinished assistant reply. Shared by the Classic and Aurora rows so both
 * chat styles behave identically; Aurora only restyles the container with
 * its glass token.
 */
@Composable
private fun ContinueGeneratingButton(state: ContinueButtonState, aurora: Boolean, onClick: () -> Unit) {
    val tokens = rememberAuroraTokens()
    if (state == ContinueButtonState.HIDDEN) return
    val colors = if (aurora) ButtonDefaults.filledTonalButtonColors(
        containerColor = tokens.glassFill, contentColor = MaterialTheme.colorScheme.primary)
    else ButtonDefaults.filledTonalButtonColors()
    FilledTonalButton(onClick = onClick,
        modifier = Modifier.padding(top = Design.small).heightIn(min = 48.dp), colors = colors) {
        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Continue generating")
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MessageRow(message: ChatMessage, generating: Boolean, canRetry: Boolean, onRetry: () -> Unit, onEdit: () -> Unit, canEdit: Boolean, onSettings: () -> Unit, showTimestamps: Boolean, onCanvas: (String, String) -> Unit, onContinue: (String) -> Unit, continueState: ContinueButtonState, onToggleChecklist: ((Int) -> Unit)? = null) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    val user = message.role == ChatMessage.Role.USER
    val error = message.role == ChatMessage.Role.ERROR
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        // ChatGPT-like restraint: only name the model when we actually know it.
        if (!user && !error && message.model.isNotBlank()) Text(message.model, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Design.small))
        Surface(
            color = when {
                error -> MaterialTheme.colorScheme.errorContainer
                user -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerLow
            },
            shape = if (user) RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp) else Design.card,
            border = if (user) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = if (user) Modifier.widthIn(max = 580.dp) else Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(Design.small)) {
                message.attachments.forEach { file -> AttachmentLabel(file) }
                when {
                    error -> Text(message.text, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    message.text.isEmpty() && generating -> ThinkingIndicator()
                    user -> SelectionContainer { Text(message.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                    else -> StreamingContent(message.text, generating, onCanvas,
                        onToggleChecklist = onToggleChecklist, checklistEnabled = !generating)
                }
                if (!generating && message.interrupted) Text("Reply incomplete", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!generating) Row(verticalAlignment = Alignment.CenterVertically) {
            // Quiet action row, same 45% alpha treatment as the Aurora style.
            val faded = Modifier.graphicsLayer { alpha = 0.45f }
            IconButton(onClick = { clipboard.setText(AnnotatedString(splitThink(message.text).first)); copied = true }, modifier = faded) {
                Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, if (copied) "Copied" else "Copy message", Modifier.size(20.dp))
            }
            if (user && canEdit) IconButton(onClick = { edit = true }, modifier = faded) { Icon(Icons.Outlined.Edit, "Edit message", Modifier.size(20.dp)) }
            if (canRetry) IconButton(onClick = onRetry, modifier = faded) { Icon(Icons.Outlined.Refresh, if (error) "Retry reply" else "Regenerate reply", Modifier.size(20.dp)) }
            if (error) IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Open settings", Modifier.size(20.dp)) }
            if (showTimestamps) Text(remember(message.timestamp, message.elapsedMs) {
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.timestamp)) +
                    if (message.elapsedMs > 0) " · %.1fs".format(message.elapsedMs / 1000.0) else ""
            }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ContinueGeneratingButton(continueState, aurora = false) { onContinue(message.id) }
    }
    if (edit) AlertDialog(onDismissRequest = { edit = false }, title = { Text("Edit this message?") },
        text = { Text("This message and all following replies will be replaced when you edit. Its text and attachments return to the composer.") },
        confirmButton = { TextButton(onClick = { edit = false; onEdit() }) { Text("Edit") } },
        dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancel") } })
}

@Composable
private fun AttachmentLabel(file: Attachment, onRemove: (() -> Unit)? = null) {
    var preview by remember { mutableStateOf(false) }
    if (preview) AttachmentPreview(file) { preview = false }
    Surface(onClick = { preview = true }, shape = Design.card, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.semantics { contentDescription = "Open attachment ${file.name}" }) {
        Row(Modifier.padding(start = Design.medium, end = if (onRemove == null) Design.medium else 0.dp).heightIn(min = Design.touch), verticalAlignment = Alignment.CenterVertically) {
            if (file.isImage) LocalAttachmentImage(file, Modifier.size(40.dp))
            else Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(Design.small)) {
                Text(file.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${maxOf(1, file.size / 1024)} KB · ${if (file.isImage) "Image" else "Document"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remove ${file.name}", Modifier.size(20.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Composer(chat: Conversation, busy: Boolean, reducedMotion: Boolean, preparing: Boolean, onChange: (String) -> Unit, onSend: () -> Unit, onStop: () -> Unit,
                     onAttach: () -> Unit, onVoice: () -> Unit, onRemove: (String) -> Unit, skills: List<AgentSkill> = emptyList(), aurora: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val tokens = rememberAuroraTokens()
    var composerFocused by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = Design.small), verticalArrangement = Arrangement.spacedBy(Design.small)) {
        if (chat.attachments.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(Design.small)) {
            items(chat.attachments, key = { it.id }) { file -> Box(Modifier.width(240.dp)) { AttachmentLabel(file) { onRemove(file.id) } } }
        }
        if (preparing) Text("Preparing attachment…", Modifier.padding(horizontal = Design.small).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelMedium)
        // "/" skill invocation: list matching enabled skills just above the text box.
        val slashQuery = remember(chat.draft) { AgentConfig.slashTrigger(chat.draft) }
        val skillMatches = remember(slashQuery, skills) {
            if (slashQuery == null) emptyList()
            else skills.filter { it.name.contains(slashQuery, ignoreCase = true) }.take(5)
        }
        AnimatedVisibility(
            visible = skillMatches.isNotEmpty() && !busy,
            enter = if (reducedMotion) EnterTransition.None else expandVertically() + fadeIn(tween(140)),
            exit = if (reducedMotion) ExitTransition.None else shrinkVertically() + fadeOut(tween(100))
        ) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(vertical = Design.tiny)) {
                    skillMatches.forEach { skill ->
                        TextButton(onClick = { onChange(AgentConfig.applySkill(chat.draft, skill.name)) }, modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = Design.medium, vertical = Design.small)) {
                            Text("/" + skill.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Icon(Icons.Outlined.AutoAwesome, "Use skill ${skill.name}", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        // Matte Graphite composer (guide §A): solid primary pill — pure white in
        // Graphite — with obsidian text and a circular obsidian mic/send button.
        // Aurora keeps its glass treatment.
        val pillContent = if (aurora) scheme.onSurface else scheme.onPrimary
        Surface(shape = if (aurora) Design.auroraComposer else Design.composer,
            color = if (aurora) scheme.surface.copy(alpha = 0.72f) else scheme.primary,
            border = if (aurora) BorderStroke(1.dp, tokens.glassBorder) else BorderStroke(1.dp, silverBorderBrush()),
            modifier = Modifier
                .then(if (aurora) Modifier.shadow(if (composerFocused) 16.dp else 0.dp, Design.auroraComposer,
                    ambientColor = tokens.composerGlow, spotColor = tokens.composerGlow) else Modifier)
                .animateContentSize(animationSpec = tween(if (reducedMotion) 0 else 180))) {
            Row(Modifier.padding(Design.tiny), verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = onAttach, enabled = !busy && !preparing,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = pillContent)) {
                    Icon(Icons.Outlined.Add, "Attach a file")
                }
                BasicTextField(chat.draft, onChange, modifier = Modifier.weight(1f).heightIn(min = Design.touch)
                    .padding(vertical = Design.medium).onFocusChanged { composerFocused = it.isFocused }
                    .semantics { contentDescription = "Message" }, maxLines = 6,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = pillContent),
                    cursorBrush = SolidColor(pillContent),
                    decorationBox = { inner -> Box {
                        if (chat.draft.isEmpty()) Text("Ask anything", color = pillContent.copy(alpha = 0.55f))
                        inner()
                    } })
                if (chat.draft.isBlank() && chat.attachments.isEmpty() && !busy) {
                    if (aurora) Surface(shape = CircleShape, color = scheme.tertiary.copy(alpha = 0.16f)) {
                        IconButton(onClick = onVoice) { Icon(Icons.Outlined.MicNone, "Dictate a message", tint = scheme.tertiary) }
                    } else Box(Modifier.size(42.dp).clip(CircleShape).background(scheme.onPrimary)
                        .clickable(onClickLabel = "Dictate a message", role = Role.Button) { onVoice() },
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.MicNone, "Dictate a message", tint = scheme.primary)
                    }
                } else if (aurora) {
                    // Send/stop share one perfect circular container (48dp); no corner morph.
                    val sendEnabled = busy || (!preparing && (chat.draft.isNotBlank() || chat.attachments.isNotEmpty()))
                    Box(Modifier.size(Design.touch).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)))
                        .clickable(enabled = sendEnabled, onClickLabel = if (busy) "Stop generating" else "Send message",
                            role = Role.Button) { if (busy) onStop() else onSend() },
                        contentAlignment = Alignment.Center) {
                        Icon(if (busy) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                            if (busy) "Stop generating" else "Send message", tint = Color.White)
                    }
                } else {
                    val sendEnabled = busy || (!preparing && (chat.draft.isNotBlank() || chat.attachments.isNotEmpty()))
                    Box(Modifier.size(42.dp).clip(CircleShape)
                        .background(scheme.onPrimary.copy(alpha = if (sendEnabled) 1f else 0.4f))
                        .clickable(enabled = sendEnabled, onClickLabel = if (busy) "Stop generating" else "Send message",
                            role = Role.Button) { if (busy) onStop() else onSend() },
                        contentAlignment = Alignment.Center) {
                        Icon(if (busy) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                            if (busy) "Stop generating" else "Send message", tint = scheme.primary)
                    }
                }
            }
        }
        if (!WindowInsets.isImeVisible) Text("AI can make mistakes. Check important information.", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = if (aurora) MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp) else MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (aurora) 0.6f else 1f))
    }
}

/**
 * Aurora chat-style message row. Classic [MessageRow] is untouched; the chat
 * style setting picks which one renders.
 */
@Composable
private fun AuroraMessageRow(message: ChatMessage, generating: Boolean, canRetry: Boolean, onRetry: () -> Unit, onEdit: () -> Unit, canEdit: Boolean, onSettings: () -> Unit, showTimestamps: Boolean, onCanvas: (String, String) -> Unit, onContinue: (String) -> Unit, continueState: ContinueButtonState, isLatest: Boolean, onToggleChecklist: ((Int) -> Unit)? = null) {
    val tokens = rememberAuroraTokens()
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    val user = message.role == ChatMessage.Role.USER
    val error = message.role == ChatMessage.Role.ERROR
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    // Only the newest message animates in; older rows stay static (no scroll replay).
    // (This Compose version passes the full height (Int) to the offset lambda,
    // so dp->px uses the ambient density captured here.)
    val density = LocalDensity.current
    AnimatedVisibility(visible = true, label = "aurora-row",
        enter = if (isLatest) fadeIn(tween(220)) + slideInVertically(tween(220)) { with(density) { 12.dp.roundToPx() } }
        else EnterTransition.None) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
            if (!user && !error && message.model.isNotBlank()) Row(
                modifier = Modifier.padding(bottom = Design.small), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ThinkingSparkle(Modifier, 12.dp, animated = false, contentDescription = null)
                Text(message.model, style = MaterialTheme.typography.labelSmall, color = scheme.primary)
            }
            if (user) {
                // Classic, understated user bubble: solid theme-aware fill, no gradient,
                // no shadow — reads well on light and dark themes alike.
                val userShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 8.dp, bottomEnd = 22.dp)
                Surface(color = scheme.surfaceContainerHigh, shape = userShape, modifier = Modifier.widthIn(max = 580.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(Design.small)) {
                        message.attachments.forEach { file -> AttachmentLabel(file) }
                        SelectionContainer { Text(message.text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface) }
                    }
                }
            } else {
                Surface(
                    color = if (error) scheme.errorContainer else tokens.glassFill,
                    shape = Design.auroraBubble,
                    border = if (error) null else BorderStroke(1.dp, tokens.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp).auroraTopHighlight(),
                        verticalArrangement = Arrangement.spacedBy(Design.small)) {
                        message.attachments.forEach { file -> AttachmentLabel(file) }
                        when {
                            error -> Text(message.text, color = scheme.onErrorContainer, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            message.text.isEmpty() && generating -> ThinkingSparkleIndicator()
                            else -> StreamingContent(message.text, generating, onCanvas, aurora = true,
                                onToggleChecklist = onToggleChecklist, checklistEnabled = !generating)
                        }
                        if (!generating && message.interrupted) Text("Reply incomplete", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
            if (!generating) Row(verticalAlignment = Alignment.CenterVertically) {
                // Quiet action row: icons sit at 45% alpha until needed.
                val faded = Modifier.graphicsLayer { alpha = 0.45f }
                IconButton(onClick = { clipboard.setText(AnnotatedString(splitThink(message.text).first)); copied = true }, modifier = faded) {
                    Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, if (copied) "Copied" else "Copy message", Modifier.size(20.dp))
                }
                if (user && canEdit) IconButton(onClick = { edit = true }, modifier = faded) { Icon(Icons.Outlined.Edit, "Edit message", Modifier.size(20.dp)) }
                if (canRetry) IconButton(onClick = onRetry, modifier = faded) { Icon(Icons.Outlined.Refresh, if (error) "Retry reply" else "Regenerate reply", Modifier.size(20.dp)) }
                if (error) IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Open settings", Modifier.size(20.dp)) }
                if (showTimestamps) Text(remember(message.timestamp, message.elapsedMs) {
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.timestamp)) +
                        if (message.elapsedMs > 0) " \u00b7 %.1fs".format(message.elapsedMs / 1000.0) else ""
                }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ContinueGeneratingButton(continueState, aurora = true) { onContinue(message.id) }
        }
    }
    if (edit) AlertDialog(onDismissRequest = { edit = false }, title = { Text("Edit this message?") },
        text = { Text("This message and all following replies will be replaced when you edit. Its text and attachments return to the composer.") },
        confirmButton = { TextButton(onClick = { edit = false; onEdit() }) { Text("Edit") } },
        dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancel") } })
}

/** 1dp top-edge inner highlight that sells the frosted-glass AI card. */
private fun Modifier.auroraTopHighlight(): Modifier = drawBehind {
    val inset = 22.dp.toPx()
    if (size.width > inset * 2f) drawLine(Color.White.copy(alpha = 0.08f), Offset(inset, 1.dp.toPx()),
        Offset(size.width - inset, 1.dp.toPx()), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
}
