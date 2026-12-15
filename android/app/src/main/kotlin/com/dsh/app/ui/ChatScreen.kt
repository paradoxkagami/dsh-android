package com.dsh.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.app.client.ChatMessage
import com.dsh.app.client.DshClient
import com.dsh.app.client.FollowUpdate
import com.dsh.app.client.SessionItem
import com.dsh.app.data.HostStore
import com.dsh.app.runtime.DshService
import com.dsh.app.runtime.EnginePhase
import com.dsh.app.runtime.RuntimeManager
import kotlinx.coroutines.launch
import okhttp3.WebSocket

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DshAppScreen(
    runtimeManager: RuntimeManager,
    hostStore: HostStore,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engineState by runtimeManager.state.collectAsState()
    val hosts by hostStore.hosts.collectAsState()
    val activeHostId by hostStore.activeHostId.collectAsState()
    val activeHost = hosts.firstOrNull { it.id == activeHostId } ?: hosts.first()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var useWebMode by remember { mutableStateOf(false) }
    var showEngineSheet by remember { mutableStateOf(false) }
    var showAddHostDialog by remember { mutableStateOf(false) }
    var reconnectNonce by remember { mutableStateOf(0) }

    var client by remember { mutableStateOf<DshClient?>(null) }
    var connected by remember { mutableStateOf(false) }
    var connectionHint by remember { mutableStateOf("未连接") }
    var sessions by remember { mutableStateOf<List<SessionItem>>(emptyList()) }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var isGenerating by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var activeSocket by remember { mutableStateOf<WebSocket?>(null) }

    val effectiveToken = if (activeHost.isLocal) engineState.token.orEmpty() else activeHost.token
    val effectiveLaunchUrl = if (activeHost.isLocal) {
        engineState.launchUrl
    } else if (effectiveToken.isNotBlank()) {
        "${activeHost.baseUrl}/?token=$effectiveToken"
    } else {
        activeHost.baseUrl
    }

    // Reconnect DshClient when host or local engine token changes
    LaunchedEffect(activeHost.id, activeHost.baseUrl, effectiveToken, engineState.phase, reconnectNonce) {
        activeSocket?.close(1000, "switch")
        activeSocket = null
        connected = false
        sessions = emptyList()
        activeSessionId = null
        messages = emptyList()

        if (activeHost.isLocal && engineState.phase != EnginePhase.RUNNING) {
            connectionHint = engineState.statusText
            client = null
            return@LaunchedEffect
        }

        val c = DshClient(activeHost.baseUrl)
        connectionHint = "正在连接 ${activeHost.name}…"
        if (effectiveToken.isNotBlank()) {
            val loginRes = c.login(effectiveToken)
            if (loginRes.isFailure) {
                connectionHint = loginRes.exceptionOrNull()?.message ?: "鉴权失败"
                return@LaunchedEffect
            }
        }
        client = c
        val listRes = c.listSessions()
        if (listRes.isSuccess) {
            connected = true
            connectionHint = "已连接 ${activeHost.name}"
            sessions = listRes.getOrDefault(emptyList())
            activeSessionId = sessions.firstOrNull()?.id
        } else {
            connectionHint = listRes.exceptionOrNull()?.message ?: "无法连接到主机"
        }
    }

    // Follow active session over WebSocket `/api/remote.mux`
    DisposableEffect(client, activeSessionId, connected) {
        val c = client
        val sid = activeSessionId
        if (c != null && sid != null && connected) {
            val ws = c.followSession(sid) { update ->
                scope.launch {
                    when (update) {
                        is FollowUpdate.Snapshot -> {
                            messages = update.messages
                            isGenerating = update.running
                        }
                        is FollowUpdate.TextDelta -> {
                            isGenerating = true
                            val last = messages.lastOrNull()
                            messages = if (last != null && last.role == "assistant" && last.streaming) {
                                messages.dropLast(1) + last.copy(content = last.content + update.delta)
                            } else {
                                messages + ChatMessage(
                                    id = "stream-${System.currentTimeMillis()}",
                                    role = "assistant",
                                    content = update.delta,
                                    streaming = true,
                                )
                            }
                        }
                        is FollowUpdate.ReasoningDelta -> {
                            isGenerating = true
                            val last = messages.lastOrNull()
                            messages = if (last != null && last.role == "assistant" && last.streaming) {
                                messages.dropLast(1) + last.copy(reasoning = last.reasoning + update.delta)
                            } else {
                                messages + ChatMessage(
                                    id = "stream-${System.currentTimeMillis()}",
                                    role = "assistant",
                                    content = "",
                                    reasoning = update.delta,
                                    streaming = true,
                                )
                            }
                        }
                        is FollowUpdate.ToolStep -> {
                            isGenerating = true
                            val last = messages.lastOrNull()
                            messages = if (last != null && last.role == "assistant" && last.streaming) {
                                messages.dropLast(1) + last.copy(toolSteps = last.toolSteps + update.label)
                            } else {
                                messages + ChatMessage(
                                    id = "stream-${System.currentTimeMillis()}",
                                    role = "assistant",
                                    content = "",
                                    toolSteps = listOf(update.label),
                                    streaming = true,
                                )
                            }
                        }
                        is FollowUpdate.TurnState -> {
                            isGenerating = update.running
                            if (!update.running) {
                                messages = messages.map { if (it.streaming) it.copy(streaming = false) else it }
                            }
                        }
                        is FollowUpdate.Error -> {
                            connectionHint = update.message
                        }
                    }
                }
            }
            activeSocket = ws
            onDispose { ws.close(1000, "dispose") }
        } else {
            onDispose {}
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = DshSurface,
                drawerContentColor = DshText,
                modifier = Modifier.width(290.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("DSH 对话", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = {
                            scope.launch {
                                val res = client?.createSession()
                                val newId = res?.getOrNull()
                                if (newId != null) {
                                    activeSessionId = newId
                                    messages = emptyList()
                                    client?.listSessions()?.getOrNull()?.let { sessions = it }
                                    drawerState.close()
                                } else {
                                    val err = res?.exceptionOrNull()?.message ?: "请先等待引擎就绪"
                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "新对话", tint = DshAccent)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(sessions, key = { it.id }) { s ->
                            val selected = s.id == activeSessionId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) DshSurfaceAlt else DshSurface)
                                    .clickable {
                                        activeSessionId = s.id
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = s.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (selected) DshAccent else DshText,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = DshBorder, modifier = Modifier.padding(vertical = 10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("主机切换", fontSize = 12.sp, color = DshSubtext)
                        TextButton(onClick = { showAddHostDialog = true }) {
                            Text("+ 添加电脑", fontSize = 12.sp, color = DshAccent)
                        }
                    }

                    hosts.forEach { h ->
                        val selected = h.id == activeHost.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) DshSurfaceAlt else DshSurface)
                                .clickable {
                                    hostStore.selectHost(h.id)
                                    scope.launch { drawerState.close() }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (h.isLocal) Icons.Default.PhoneAndroid else Icons.Default.Computer,
                                contentDescription = null,
                                tint = if (selected) DshAccent else DshSubtext,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = h.name,
                                modifier = Modifier.weight(1f),
                                color = if (selected) DshAccent else DshText,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!h.isLocal) {
                                IconButton(
                                    onClick = { hostStore.removeRemoteHost(h.id) },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除", tint = DshSubtext, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch { drawerState.close() }
                            showEngineSheet = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp), tint = DshText)
                        Spacer(Modifier.width(6.dp))
                        Text("本机引擎与脱敏日志", color = DshText, fontSize = 13.sp)
                    }
                }
            }
        },
    ) {
        Scaffold(
            containerColor = DshBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = DshBg,
                        titleContentColor = DshText,
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "菜单", tint = DshText)
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = sessions.firstOrNull { it.id == activeSessionId }?.title ?: activeHost.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val dotColor = when {
                                    connected -> DshAccent
                                    engineState.phase == EnginePhase.STARTING || engineState.phase == EnginePhase.INSTALLING -> DshWarn
                                    engineState.phase == EnginePhase.ERROR -> DshDanger
                                    else -> DshSubtext
                                }
                                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                Spacer(Modifier.width(6.dp))
                                Text(connectionHint, fontSize = 11.5.sp, color = DshSubtext, maxLines = 1)
                            }
                        }
                    },
                    actions = {
                        TextButton(onClick = { useWebMode = !useWebMode }) {
                            Icon(
                                Icons.Default.Language,
                                contentDescription = null,
                                tint = DshAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (useWebMode) "原生" else "网页版", color = DshAccent, fontSize = 13.sp)
                        }
                        IconButton(onClick = { showEngineSheet = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "引擎", tint = DshSubtext)
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useWebMode) {
                    if (effectiveLaunchUrl != null) {
                        DshWebView(url = effectiveLaunchUrl)
                    } else {
                        EmptyEnginePlaceholder(
                            status = engineState.statusText,
                            showStart = activeHost.isLocal,
                            showSafeMode = engineState.consecutiveFailures >= 2,
                            onStart = { DshService.sendAction(context, DshService.ACTION_START) },
                            onSafeStart = { DshService.sendAction(context, DshService.ACTION_START_SAFE) },
                            onOpenRemote = { showAddHostDialog = true },
                        )
                    }
                } else {
                    if (!connected && messages.isEmpty()) {
                        val engineRunning = !activeHost.isLocal || engineState.phase == EnginePhase.RUNNING
                        EmptyEnginePlaceholder(
                            status = connectionHint,
                            showStart = activeHost.isLocal && (engineState.phase == EnginePhase.STOPPED || engineState.phase == EnginePhase.ERROR),
                            showReconnect = engineRunning,
                            showSafeMode = engineState.consecutiveFailures >= 2,
                            onStart = { DshService.sendAction(context, DshService.ACTION_START) },
                            onReconnect = { reconnectNonce++ },
                            onSafeStart = { DshService.sendAction(context, DshService.ACTION_START_SAFE) },
                            onOpenRemote = { showAddHostDialog = true },
                        )
                    } else {
                        NativeChatBody(
                            messages = messages,
                            inputText = inputText,
                            isGenerating = isGenerating,
                            onInputChange = { inputText = it },
                            onSend = {
                                val text = inputText.trim()
                                if (text.isEmpty()) return@NativeChatBody
                                inputText = ""
                                scope.launch {
                                    var sid = activeSessionId
                                    if (sid == null) {
                                        sid = client?.createSession()?.getOrNull()
                                        if (sid != null) {
                                            activeSessionId = sid
                                            client?.listSessions()?.getOrNull()?.let { sessions = it }
                                        }
                                    }
                                    if (sid != null) {
                                        messages = messages + ChatMessage(
                                            id = "local-${System.currentTimeMillis()}",
                                            role = "user",
                                            content = text,
                                        )
                                        val mode = if (isGenerating) "steer" else "queue"
                                        val res = client?.sendPrompt(sid, text, mode)
                                        if (res?.isFailure == true) {
                                            Toast.makeText(context, res.exceptionOrNull()?.message ?: "发送失败", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            onStop = {
                                scope.launch {
                                    activeSessionId?.let { client?.abortSession(it) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showEngineSheet) {
        EngineBottomSheet(
            snapshot = engineState,
            onDismiss = { showEngineSheet = false },
            onBuildDiagnostics = { runtimeManager.buildDiagnosticsReport() },
        )
    }

    if (showAddHostDialog) {
        AddRemoteHostDialog(
            onDismiss = { showAddHostDialog = false },
            onConfirm = { name, url, token ->
                hostStore.addRemoteHost(name, url, token)
                showAddHostDialog = false
            },
        )
    }
}

@Composable
private fun NativeChatBody(
    messages: List<ChatMessage>,
    inputText: String,
    isGenerating: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages, key = { it.id }) { msg ->
                ChatMessageCard(msg)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DshSurface)
                .border(1.dp, DshBorder)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (isGenerating) "回复中，输入可随时插话…" else "发消息给 DSH…",
                        color = DshSubtext,
                        fontSize = 14.sp,
                    )
                },
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.width(8.dp))
            if (isGenerating && inputText.isBlank()) {
                IconButton(
                    onClick = onStop,
                    modifier = Modifier.size(46.dp).clip(CircleShape).background(DshDanger),
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "停止", tint = DshBg)
                }
            } else {
                IconButton(
                    onClick = onSend,
                    enabled = inputText.isNotBlank(),
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (inputText.isNotBlank()) DshAccent else DshSurfaceAlt),
                ) {
                    Icon(
                        Icons.Default.Send,
                        contentDescription = if (isGenerating) "插话" else "发送",
                        tint = if (inputText.isNotBlank()) DshBg else DshSubtext,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageCard(msg: ChatMessage) {
    val context = LocalContext.current
    val isUser = msg.role == "user"
    var processExpanded by remember(msg.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        if (!isUser && (msg.reasoning.isNotBlank() || msg.toolSteps.isNotEmpty())) {
            val summary = buildString {
                if (msg.toolSteps.isNotEmpty()) append("${msg.toolSteps.size} 个工具步骤")
                if (msg.reasoning.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append("思考过程")
                }
                append(if (processExpanded) "（收起）" else "（展开）")
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DshSurfaceAlt)
                    .border(1.dp, DshBorder, RoundedCornerShape(10.dp))
                    .clickable { processExpanded = !processExpanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(summary, fontSize = 12.sp, color = DshSubtext)
                if (processExpanded) {
                    Spacer(Modifier.height(6.dp))
                    msg.toolSteps.forEach { step ->
                        Text("• $step", fontSize = 12.sp, color = DshAccent)
                    }
                    if (msg.reasoning.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(msg.reasoning, fontSize = 12.sp, color = DshSubtext, lineHeight = 18.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        if (msg.content.isNotBlank() || msg.streaming) {
            Column(
                modifier = Modifier
                    .widthIn(max = 330.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isUser) DshAccent.copy(alpha = 0.18f) else DshSurface)
                    .border(
                        1.dp,
                        if (isUser) DshAccent.copy(alpha = 0.45f) else DshBorder,
                        RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = msg.content.ifBlank { "…" },
                    color = DshText,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                )
                if (!isUser && !msg.streaming && msg.content.isNotBlank()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("dsh-reply", msg.content))
                                Toast.makeText(context, "已复制回复", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "复制", tint = DshSubtext, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyEnginePlaceholder(
    status: String,
    showStart: Boolean,
    showReconnect: Boolean = false,
    showSafeMode: Boolean,
    onStart: () -> Unit,
    onReconnect: () -> Unit = {},
    onSafeStart: () -> Unit,
    onOpenRemote: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("DSH Android", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DshText)
        Spacer(Modifier.height(10.dp))
        Text(status, fontSize = 14.sp, color = DshSubtext)
        Spacer(Modifier.height(22.dp))
        if (showStart) {
            OutlinedButton(onClick = onStart) {
                Text("启动本机引擎", color = DshAccent)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (showReconnect) {
            OutlinedButton(onClick = onReconnect) {
                Text("重新连接", color = DshAccent)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (showSafeMode) {
            OutlinedButton(onClick = onSafeStart) {
                Text("以安全模式启动（跳过插件）", color = DshWarn)
            }
            Spacer(Modifier.height(8.dp))
        }
        TextButton(onClick = onOpenRemote) {
            Text("或者连接远程电脑上的 DSH →", color = DshSubtext)
        }
    }
}

@Composable
private fun AddRemoteHostDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("http://192.168.1.100:3080") }
    var token by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DshSurface,
        titleContentColor = DshText,
        textContentColor = DshText,
        title = { Text("添加远程电脑主机") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（如 家里电脑）") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("地址（可直接贴带 ?token= 的完整链接）") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Token（链接已包含时可留空）") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (url.isNotBlank()) onConfirm(name, url, token) }) {
                Text("保存并切换", color = DshAccent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("取消", color = DshSubtext)
            }
        },
    )
}
