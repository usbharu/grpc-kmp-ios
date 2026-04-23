package dev.usbharu.myapplication.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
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
import dev.usbharu.myapplication.client.TasksViewModel
import dev.usbharu.myapplication.client.TaskLabels
import dev.usbharu.myapplication.tasks.Tasks.Priority
import dev.usbharu.myapplication.tasks.Tasks.Status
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen() {
    var host by rememberSaveable { mutableStateOf("10.0.2.2") }
    var port by rememberSaveable { mutableStateOf("9090") }
    var generation by rememberSaveable { mutableStateOf(0) }

    val viewModel = remember(generation) {
        TasksViewModel(host = host, port = port.toIntOrNull() ?: 9090)
    }
    val state by viewModel.state.collectAsState()

    DisposableEffect(viewModel) {
        onDispose { viewModel.shutdown() }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("gRPC Tasks") }) }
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
            FlowRow {
                TextButton("CreateTask") { viewModel.createSampleTask() }
                TextButton("GetTask(last)", enabled = state.lastTask != null) {
                    state.lastTask?.id?.let { viewModel.getTask(it) }
                }
                TextButton("DeleteTask(last)", enabled = state.lastTask != null) {
                    state.lastTask?.id?.let { viewModel.deleteTask(it) }
                }
                TextButton("BulkCreate x3") { viewModel.bulkCreateSamples(3) }
            }

            if (state.lastTask != null) {
                SectionHeader("Update last task")
                LabelRow("Status")
                FlowRow {
                    TaskLabels.statuses.forEach { s ->
                        TextButton(TaskLabels.label(s)) {
                            state.lastTask?.id?.let { viewModel.updateStatus(it, s) }
                        }
                    }
                }
                LabelRow("Priority")
                FlowRow {
                    TaskLabels.priorities.forEach { p ->
                        TextButton(TaskLabels.label(p)) {
                            state.lastTask?.id?.let { viewModel.updatePriority(it, p) }
                        }
                    }
                }
                FlowRow {
                    TextButton("Title → Renamed") {
                        state.lastTask?.id?.let { viewModel.updateTitle(it, "Renamed ${Random.nextInt(10, 100)}") }
                    }
                    TextButton("Tags → android,edited") {
                        state.lastTask?.id?.let { viewModel.updateTags(it, listOf("android", "edited")) }
                    }
                }
            }

            SectionHeader("ListTasks (server streaming)")
            TextButton("Refresh (no filter)") { viewModel.refresh() }
            LabelRow("by status")
            FlowRow {
                TaskLabels.statuses.forEach { s ->
                    TextButton(TaskLabels.label(s)) { viewModel.listByStatus(s) }
                }
            }
            LabelRow("by priority")
            FlowRow {
                TaskLabels.priorities.forEach { p ->
                    TextButton(TaskLabels.label(p)) { viewModel.listByPriority(p) }
                }
            }
            FlowRow {
                TextButton("tag=android") { viewModel.listByTag("android") }
                TextButton("tag=bulk") { viewModel.listByTag("bulk") }
                TextButton("tag=sample") { viewModel.listByTag("sample") }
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
                        Text(TaskLabels.summary(task), fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                Text(TaskLabels.summary(ev), fontSize = 11.sp)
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
private fun TextButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick, enabled = enabled) { Text(label, fontSize = 13.sp) }
}

@Composable
private fun FlowRow(content: @Composable () -> Unit) {
    // Simple horizontal wrap by letting items overflow if needed; for "casual UI" this is fine.
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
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
