package dev.usbharu.myapplication.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.usbharu.myapplication.android.grpc.AndroidTasksViewModel
import dev.usbharu.myapplication.grpc.tasks.Priority
import dev.usbharu.myapplication.grpc.tasks.Status
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    TasksScreen()
                }
            }
        }
    }
}

private val priorities = listOf(
    Priority.PRIORITY_LOW,
    Priority.PRIORITY_MEDIUM,
    Priority.PRIORITY_HIGH,
    Priority.PRIORITY_URGENT,
)

private val statuses = listOf(
    Status.STATUS_TODO,
    Status.STATUS_IN_PROGRESS,
    Status.STATUS_DONE,
    Status.STATUS_ARCHIVED,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen() {
    var host by rememberSaveable { mutableStateOf("10.0.2.2") }
    var port by rememberSaveable { mutableStateOf("9090") }
    var generation by rememberSaveable { mutableStateOf(0) }

    val viewModel = remember(generation) {
        AndroidTasksViewModel(host = host, port = port.toIntOrNull() ?: 9090)
    }
    val state by viewModel.state.collectAsState()

    DisposableEffect(viewModel) {
        onDispose { viewModel.shutdown() }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("gRPC Tasks (grpc-kotlin)") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader("Server")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("host") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit) },
                    label = { Text("port") },
                    modifier = Modifier.width(110.dp),
                    singleLine = true,
                )
                Button(onClick = { generation += 1 }) { Text("Reconnect") }
            }

            StatusCard(
                isLoading = state.isLoading,
                isWatching = state.isWatching,
                lastMessage = state.lastMessage,
                lastError = state.lastError,
                lastTaskTitle = state.lastTask?.title,
                lastTaskId = state.lastTask?.id,
                onClearError = { viewModel.clearError() },
            )

            SectionHeader("Unary")
            BtnRow {
                TextBtn("CreateTask") { viewModel.createSampleTask() }
                TextBtn("GetTask(last)", enabled = state.lastTask != null) {
                    state.lastTask?.id?.let { viewModel.getTask(it) }
                }
                TextBtn("DeleteTask(last)", enabled = state.lastTask != null) {
                    state.lastTask?.id?.let { viewModel.deleteTask(it) }
                }
                TextBtn("BulkCreate x3") { viewModel.bulkCreateSamples(3) }
            }

            if (state.lastTask != null) {
                SectionHeader("Update last task")
                LabelRow("Status")
            BtnRow {
                    statuses.forEach { s ->
                        TextBtn(AndroidTasksViewModel.labelOf(s)) {
                            state.lastTask?.id?.let { viewModel.updateStatus(it, s) }
                        }
                    }
                }
                LabelRow("Priority")
            BtnRow {
                    priorities.forEach { p ->
                        TextBtn(AndroidTasksViewModel.labelOf(p)) {
                            state.lastTask?.id?.let { viewModel.updatePriority(it, p) }
                        }
                    }
                }
            BtnRow {
                    TextBtn("Title → Renamed") {
                        state.lastTask?.id?.let {
                            viewModel.updateTitle(it, "Renamed ${Random.nextInt(10, 100)}")
                        }
                    }
                    TextBtn("Tags → android,edited") {
                        state.lastTask?.id?.let { viewModel.updateTags(it, listOf("android", "edited")) }
                    }
                }
            }

            SectionHeader("ListTasks (server streaming)")
            TextBtn("Refresh (no filter)") { viewModel.refresh() }
            LabelRow("by status")
            BtnRow {
                statuses.forEach { s ->
                    TextBtn(AndroidTasksViewModel.labelOf(s)) { viewModel.listByStatus(s) }
                }
            }
            LabelRow("by priority")
            BtnRow {
                priorities.forEach { p ->
                    TextBtn(AndroidTasksViewModel.labelOf(p)) { viewModel.listByPriority(p) }
                }
            }
            BtnRow {
                TextBtn("tag=android") { viewModel.listByTag("android") }
                TextBtn("tag=bulk") { viewModel.listByTag("bulk") }
                TextBtn("tag=sample") { viewModel.listByTag("sample") }
            }

            SectionHeader("WatchEvents (server streaming)")
            Button(
                onClick = { viewModel.toggleWatching() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isWatching) Color(0xFFD32F2F) else MaterialTheme.colorScheme.primary,
                ),
            ) { Text(if (state.isWatching) "Stop watching" else "Start watching") }

            Divider()
            SectionHeader("Tasks (${state.tasks.size})")
            if (state.tasks.isEmpty()) {
                Text("No tasks.", color = Color.Gray, fontSize = 13.sp)
            }
            state.tasks.forEach { task ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x11000000))
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(AndroidTasksViewModel.summary(task), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(task.id.take(8) + "…", fontSize = 11.sp, color = Color.Gray)
                        if (task.tagsList.isNotEmpty()) {
                            Text("tags: ${task.tagsList.joinToString()}", fontSize = 11.sp, color = Color.Gray)
                        }
                    }
                    OutlinedButton(onClick = { viewModel.deleteTask(task.id) }) {
                        Text("delete", fontSize = 12.sp)
                    }
                }
            }

            Divider()
            SectionHeader("Events (${state.events.size})")
            if (state.events.isEmpty()) {
                Text("No events. Start watching and mutate something.", color = Color.Gray, fontSize = 13.sp)
            }
            state.events.forEach { ev ->
                Text(AndroidTasksViewModel.summary(ev), fontSize = 11.sp)
            }
            Spacer(Modifier.padding(8.dp))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
}

@Composable
private fun LabelRow(text: String) {
    Text(text, fontSize = 12.sp, color = Color.Gray)
}

@Composable
private fun TextBtn(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled) { Text(label, fontSize = 13.sp) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BtnRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) { content() }
}

@Composable
private fun StatusCard(
    isLoading: Boolean,
    isWatching: Boolean,
    lastMessage: String,
    lastError: String?,
    lastTaskTitle: String?,
    lastTaskId: String?,
    onClearError: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x11000000))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(if (isLoading) "⏳ loading…" else "✅ idle", fontSize = 12.sp)
            if (isWatching) Text("📡 watching", fontSize = 12.sp)
        }
        Text(lastMessage, fontSize = 12.sp, color = Color.DarkGray)
        if (lastError != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⚠️ $lastError", color = Color.Red, fontSize = 12.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onClearError) { Text("clear", fontSize = 11.sp) }
            }
        }
        if (lastTaskTitle != null && lastTaskId != null) {
            Text("🎯 selected: $lastTaskTitle (${lastTaskId.take(8)}…)",
                fontSize = 12.sp, color = Color(0xFF1565C0))
        }
    }
}
