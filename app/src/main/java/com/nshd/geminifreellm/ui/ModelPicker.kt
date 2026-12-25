package com.nshd.geminifreellm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.nshd.geminifreellm.ChatViewModel
import com.nshd.geminifreellm.model.*
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPicker(state: ChatViewModel.State, vm: ChatViewModel, onDismiss: () -> Unit, onManage: (Provider) -> Unit) {
    var autoTab by rememberSaveable { mutableStateOf(true) }
    var expanded by rememberSaveable { mutableStateOf(state.settings.selected.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable(expanded) { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<Pair<Provider, String>?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val providers = remember(state.settings.selected, state.settings.profiles) {
        Provider.entries.sortedBy { if (it == state.settings.selected) 0 else if (state.settings.profiles.any { p -> p.provider == it }) 1 else 2 }
    }
    LaunchedEffect(expanded, autoTab) { if (autoTab) vm.refreshAutoCatalogs() else Provider.entries.firstOrNull { it.name == expanded }?.let(vm::loadCatalog) }
    fun select(provider: Provider, model: String) {
        if (selecting) return
        scope.launch {
            selecting = true
            if (vm.selectModel(provider, model)) onDismiss() else feedback = "Could not select this model. Check its ID, connection settings and key."
            selecting = false
        }
    }
    // Let the model list consume its own downward scroll. Only absorb the unconsumed
    // downward delta at the top of nested content, so a tiny pull-to-scroll cannot drag
    // the entire sheet to Hidden. Deliberate handle drags, Back and outside taps remain.
    val protectModelScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = if (available.y > 0f) Offset(0f, available.y) else Offset.Zero
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 4.dp).size(width = 36.dp, height = 4.dp)
                .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        }
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding()
                .widthIn(max = Design.readingWidth).nestedScroll(protectModelScroll)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Design.page), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Choose your AI", style = MaterialTheme.typography.titleLarge)
                    Text("Switch models and keep this conversation", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(onClick = onDismiss, shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, "Close model picker", Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Design.page)) {
                Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(true to "Auto · all providers", false to "Manual selection").forEach { (value, label) ->
                        val selected = autoTab == value
                        Surface(onClick = { autoTab = value }, shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier.weight(1f).height(38.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (autoTab) AutoModelsPanel(state, vm, onDismiss)
            else {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Design.page, vertical = Design.small),
                placeholder = { Text("Search models in expanded provider", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true, shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedBorderColor = MaterialTheme.colorScheme.outline,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear model search") }
                })
            Row(Modifier.padding(horizontal = Design.page), verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { favoritesOnly = !favoritesOnly }, shape = CircleShape,
                    color = if (favoritesOnly) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (favoritesOnly) Icons.Outlined.Star else Icons.Outlined.StarOutline, null, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface)
                        Text("Favorites", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.width(Design.small))
                Text("Catalog ≠ account quota", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            feedback?.let { Text(it, Modifier.padding(horizontal = Design.page), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            LazyColumn(Modifier.weight(1f).semantics { contentDescription = "Provider model list" }, contentPadding = PaddingValues(Design.page), verticalArrangement = Arrangement.spacedBy(Design.small)) {
                item { Text("Sending shares this chat with the chosen provider.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                providers.forEach { provider ->
                    val open = expanded == provider.name
                    val profile = state.settings.active.takeIf { state.settings.selected == provider }
                        ?: state.settings.profiles.firstOrNull { it.provider == provider }
                        ?: ProviderProfile(provider)
                    val catalog = state.catalogs[provider] ?: ModelCatalog()
                    item(key = provider.name) {
                        Surface(shape = Design.card, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, if (open) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant)) {
                            Row(Modifier.fillMaxWidth().clickable { expanded = if (open) "" else provider.name }.padding(Design.medium)
                                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (provider == Provider.CUSTOM && state.settings.selected == provider) profile.name else provider.label,
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(if (catalog.models.isNotEmpty()) "${catalog.models.size} models" else if (profile.apiKey.isNotBlank()) "Key configured" else "Configure or browse",
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (!state.settings.autoRouting && state.settings.selected == provider) Icon(Icons.Outlined.CheckCircleOutline, "Active provider", Modifier.padding(end = Design.small))
                                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                            }
                        }
                    }
                    if (open) {
                        item(key = "controls/${provider.name}") {
                            Column {
                                if (provider == Provider.CUSTOM) {
                                    val connections = state.settings.profiles.filter { it.provider == Provider.CUSTOM }
                                    if (connections.isNotEmpty()) {
                                        Text("Saved compatible agents", style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.padding(top = Design.small))
                                        Text("Each connection keeps its own endpoint, key and model. Choose Use to switch without deleting another connection.",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        connections.forEach { connection ->
                                            val isActiveConnection = state.settings.selected == Provider.CUSTOM &&
                                                state.settings.active.id == connection.id
                                            Surface(
                                                shape = Design.card,
                                                color = if (isActiveConnection) MaterialTheme.colorScheme.secondaryContainer
                                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                modifier = Modifier.fillMaxWidth().padding(top = Design.tiny)
                                            ) {
                                                Row(Modifier.fillMaxWidth().padding(Design.medium),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(Design.small)) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(connection.name.ifBlank { "Compatible API" },
                                                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(connection.model.ifBlank { "No model selected" },
                                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(connection.baseUrl.ifBlank { "Base URL not set" },
                                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    if (isActiveConnection) {
                                                        Text("Active", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                                    } else {
                                                        Button(enabled = !selecting, shape = CircleShape,
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = MaterialTheme.colorScheme.primary,
                                                                contentColor = MaterialTheme.colorScheme.onPrimary),
                                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                                                            onClick = {
                                                            scope.launch {
                                                                selecting = true
                                                                if (vm.selectProfile(connection.id)) {
                                                                    manual = ""
                                                                    query = ""
                                                                    vm.loadCatalog(Provider.CUSTOM, true)
                                                                } else feedback = "Could not switch to this connection. Reopen Settings and check its configuration."
                                                                selecting = false
                                                            }
                                                        }) { Text("Use") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (state.settings.profiles.any { it.provider == provider }) Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Allow in Auto", Modifier.weight(1f))
                                    Switch(provider !in state.settings.autoExcluded, { enabled -> scope.launch { vm.setAutoProvider(provider, enabled) } },
                                        colors = graphiteSwitchColors())
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(Design.small)) {
                                    TextButton(onClick = { vm.loadCatalog(provider, true) }, enabled = !catalog.loading) { Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp)); Text("Refresh") }
                                    TextButton(onClick = { onManage(provider) }) { Text("Connection settings") }
                                }
                                if (catalog.loading) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Loading model catalog" })
                                catalog.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                if (catalog.fetchedAt > 0) Text("Catalog updated ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(catalog.fetchedAt))}", style = MaterialTheme.typography.labelSmall)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(manual, { manual = it.take(200) }, Modifier.weight(1f), singleLine = true,
                                        label = { Text("Enter model ID manually") }, shape = Design.card)
                                    IconButton(onClick = { select(provider, manual) }, enabled = manual.isNotBlank() && !selecting) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Use manual model ID") }
                                }
                            }
                        }
                        val listed = (catalog.models + if (profile.model.isNotBlank() && catalog.models.none { it.id == profile.model }) listOf(ModelInfo(profile.model)) else emptyList())
                            .filter { (!favoritesOnly || modelKey(provider, it.id) in state.settings.favorites) && (it.id.contains(query, true) || it.name.contains(query, true)) }
                            .sortedWith(compareByDescending<ModelInfo> { modelKey(provider, it.id) in state.settings.favorites }.thenBy { it.id })
                        if (!catalog.loading && listed.isEmpty()) item(key = "empty/${provider.name}") { Text("No matching models. Refresh, change the search or enter an ID.", style = MaterialTheme.typography.bodyMedium) }
                        items(listed, key = { "${provider.name}/${it.id}" }, contentType = { "model" }) { model ->
                            val key = modelKey(provider, model.id)
                            val active = !state.settings.autoRouting && state.settings.selected == provider && profile.model == model.id
                            val access = state.access[key]
                            Surface(shape = Design.card,
                                color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant)) {
                                Column(Modifier.fillMaxWidth().clickable(enabled = !selecting) { select(provider, model.id) }
                                    .padding(Design.medium).semantics { selected = active }) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(model.id, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp))
                                        if (active) Icon(Icons.Outlined.Check, "Selected model", Modifier.size(20.dp))
                                        IconButton(onClick = { vm.favorite(provider, model.id) }) {
                                            Icon(if (key in state.settings.favorites) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                                                if (key in state.settings.favorites) "Remove favorite ${model.id}" else "Favorite ${model.id}")
                                        }
                                    }
                                    Text(access?.let { "${it.state.label} · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.checkedAt))}" } ?: "Access unverified",
                                        style = MaterialTheme.typography.labelSmall, color = if (access != null && access.state !in listOf(AccessState.USABLE, AccessState.UNKNOWN)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (model.contextTokens != null) Text("${model.contextTokens} context tokens", style = MaterialTheme.typography.labelSmall)
                                    if (model.freePricing != null) Text(if (model.freePricing) "Catalog lists free pricing · quota unknown" else "Catalog lists paid pricing", style = MaterialTheme.typography.labelSmall)
                                    TextButton(onClick = { check = provider to model.id }, enabled = state.checking.isEmpty()) {
                                        Text(if (key in state.checking) "Checking access…" else "Check access")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
    check?.let { target -> AlertDialog(onDismissRequest = { check = null }, title = { Text("Check model access?") },
        text = { Text("Send a short ‘Reply with OK only’ request to ${target.first.label} / ${target.second}. This may use quota or incur a charge. Your chat is not included.") },
        confirmButton = { TextButton(onClick = { vm.checkModel(target.first, target.second); check = null }) { Text("Check access") } },
        dismissButton = { TextButton(onClick = { check = null }) { Text("Cancel") } }) }
}
