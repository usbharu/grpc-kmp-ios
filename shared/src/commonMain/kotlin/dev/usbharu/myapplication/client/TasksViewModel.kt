package dev.usbharu.myapplication.client

import dev.usbharu.myapplication.tasks.Tasks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

data class TasksUiState(
    val isLoading: Boolean = false,
    val tasks: List<Tasks.Task> = emptyList(),
    val lastTask: Tasks.Task? = null,
    val lastMessage: String = "Ready.",
    val lastError: String? = null,
    val events: List<Tasks.TaskEvent> = emptyList(),
    val isWatching: Boolean = false,
)

class TasksViewModel(
    private val client: TaskClient,
    private val scope: CoroutineScope,
) {
    constructor() : this(
        client = TaskClient(),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    constructor(host: String, port: Int) : this(
        client = TaskClient(host, port),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val _state = MutableStateFlow(TasksUiState())
    val state: StateFlow<TasksUiState> = _state.asStateFlow()

    private var watchJob: Job? = null
    private var creationCounter = 0

    fun currentState(): TasksUiState = _state.value

    fun observe(onChange: (TasksUiState) -> Unit): Cancellable {
        val job = state.onEach { onChange(it) }.launchIn(scope)
        return Cancellable { job.cancel() }
    }

    fun refresh() {
        launchAction("listTasks") {
            val tasks = client.listTasks()
            update { it.copy(tasks = tasks, lastMessage = "Loaded ${tasks.size} tasks") }
        }
    }

    fun createSampleTask() {
        launchAction("createTask") {
            creationCounter += 1
            val created = client.createTask(
                title = "Sample task #$creationCounter",
                description = "Created from kmp-grpc client",
                priority = listOf(
                    Tasks.Priority.PriorityLow,
                    Tasks.Priority.PriorityMedium,
                    Tasks.Priority.PriorityHigh,
                    Tasks.Priority.PriorityUrgent,
                )[creationCounter % 4],
                tags = listOf("shared", "sample", "round$creationCounter"),
                labels = mapOf("origin" to "kmp-grpc", "round" to creationCounter.toString()),
                assigneeUserId = "shared-user",
                assigneeDisplayName = "Shared User",
            )
            val tasks = client.listTasks()
            update {
                it.copy(
                    lastTask = created,
                    tasks = tasks,
                    lastMessage = "Created ${created.id.take(8)}… (${created.title})",
                )
            }
        }
    }

    fun getTask(id: String) {
        launchAction("getTask") {
            val task = client.getTask(id)
            update { it.copy(lastTask = task, lastMessage = "Got ${task.title}") }
        }
    }

    fun updateStatus(id: String, status: Tasks.Status) {
        launchAction("updateStatus") {
            val updated = client.updateStatus(id, status)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    lastTask = updated,
                    tasks = refreshed,
                    lastMessage = "Status → ${TaskLabels.label(status)}",
                )
            }
        }
    }

    fun updatePriority(id: String, priority: Tasks.Priority) {
        launchAction("updatePriority") {
            val updated = client.updatePriority(id, priority)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    lastTask = updated,
                    tasks = refreshed,
                    lastMessage = "Priority → ${TaskLabels.label(priority)}",
                )
            }
        }
    }

    fun updateTitle(id: String, newTitle: String) {
        launchAction("updateTitle") {
            val updated = client.updateTitle(id, newTitle)
            val refreshed = client.listTasks()
            update {
                it.copy(lastTask = updated, tasks = refreshed, lastMessage = "Title updated")
            }
        }
    }

    fun updateTags(id: String, tags: List<String>) {
        launchAction("updateTags") {
            val updated = client.updateTags(id, tags)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    lastTask = updated,
                    tasks = refreshed,
                    lastMessage = "Tags → ${tags.joinToString()}",
                )
            }
        }
    }

    fun deleteTask(id: String) {
        launchAction("deleteTask") {
            val ok = client.deleteTask(id)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    tasks = refreshed,
                    lastTask = null,
                    lastMessage = if (ok) "Deleted ${id.take(8)}…" else "Nothing to delete",
                )
            }
        }
    }

    fun listByStatus(status: Tasks.Status) {
        launchAction("listByStatus") {
            val tasks = client.listTasks(ListFilter.ByStatus(status))
            update { it.copy(tasks = tasks, lastMessage = "Filter status=${TaskLabels.label(status)} → ${tasks.size}") }
        }
    }

    fun listByPriority(priority: Tasks.Priority) {
        launchAction("listByPriority") {
            val tasks = client.listTasks(ListFilter.ByPriority(priority))
            update { it.copy(tasks = tasks, lastMessage = "Filter priority=${TaskLabels.label(priority)} → ${tasks.size}") }
        }
    }

    fun listByTag(tag: String) {
        launchAction("listByTag") {
            val tasks = client.listTasks(ListFilter.ByTag(tag))
            update { it.copy(tasks = tasks, lastMessage = "Filter tag=$tag → ${tasks.size}") }
        }
    }

    fun bulkCreateSamples(count: Int = 3) {
        launchAction("bulkCreate") {
            val drafts = (1..count).map { i ->
                TaskDraft(
                    title = "Bulk #$i",
                    description = "Bulk-created",
                    priority = Tasks.Priority.PriorityLow,
                    tags = listOf("bulk"),
                )
            }
            val response = client.bulkCreate(drafts)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    tasks = refreshed,
                    lastMessage = "Bulk created ${response.createdCount}",
                )
            }
        }
    }

    fun toggleWatching() {
        if (watchJob?.isActive == true) {
            watchJob?.cancel()
            watchJob = null
            update { it.copy(isWatching = false, lastMessage = "Stopped watching") }
            return
        }
        update { it.copy(isWatching = true, events = emptyList(), lastMessage = "Watching events…") }
        watchJob = scope.launch {
            runCatching {
                client.watchEvents().collect { event ->
                    update { s ->
                        s.copy(events = (listOf(event) + s.events).take(50))
                    }
                }
            }.onFailure { err ->
                update { it.copy(isWatching = false, lastError = err.message) }
            }
        }
    }

    fun clearError() {
        update { it.copy(lastError = null) }
    }

    fun shutdown() {
        watchJob?.cancel()
        scope.launch {
            client.close()
            scope.cancel()
        }
    }

    private fun launchAction(name: String, block: suspend () -> Unit) {
        scope.launch {
            update { it.copy(isLoading = true, lastError = null) }
            runCatching { block() }
                .onFailure { err -> update { it.copy(lastError = "$name failed: ${err.message}") } }
            update { it.copy(isLoading = false) }
        }
    }

    private fun update(reducer: (TasksUiState) -> TasksUiState) {
        _state.value = reducer(_state.value)
    }
}

class Cancellable(private val onCancel: () -> Unit) {
    fun cancel() = onCancel()
}
