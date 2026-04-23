package dev.usbharu.myapplication.client

import dev.usbharu.myapplication.tasks.Priority
import dev.usbharu.myapplication.tasks.Status
import dev.usbharu.myapplication.tasks.Task
import dev.usbharu.myapplication.tasks.TaskEvent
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
    val tasks: List<Task> = emptyList(),
    val lastTask: Task? = null,
    val lastMessage: String = "Ready.",
    val lastError: String? = null,
    val events: List<TaskEvent> = emptyList(),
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
                description = "Created from iOS client",
                priority = listOf(
                    Priority.PRIORITY_LOW,
                    Priority.PRIORITY_MEDIUM,
                    Priority.PRIORITY_HIGH,
                    Priority.PRIORITY_URGENT,
                )[creationCounter % 4],
                tags = listOf("ios", "sample", "round$creationCounter"),
                labels = mapOf("origin" to "ios-app", "round" to creationCounter.toString()),
                assigneeUserId = "ios-user",
                assigneeDisplayName = "iOS User",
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

    fun updateStatus(id: String, status: Status) {
        launchAction("updateStatus") {
            val updated = client.updateStatus(id, status)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    lastTask = updated,
                    tasks = refreshed,
                    lastMessage = "Status → ${status.label()}",
                )
            }
        }
    }

    fun updatePriority(id: String, priority: Priority) {
        launchAction("updatePriority") {
            val updated = client.updatePriority(id, priority)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    lastTask = updated,
                    tasks = refreshed,
                    lastMessage = "Priority → ${priority.label()}",
                )
            }
        }
    }

    fun updateTitle(id: String, newTitle: String) {
        launchAction("updateTitle") {
            val updated = client.updateTitle(id, newTitle)
            val refreshed = client.listTasks()
            update {
                it.copy(
                    lastTask = updated,
                    tasks = refreshed,
                    lastMessage = "Title updated",
                )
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

    fun listByStatus(status: Status) {
        launchAction("listByStatus") {
            val tasks = client.listTasks(ListFilter.ByStatus(status))
            update { it.copy(tasks = tasks, lastMessage = "Filter status=${status.label()} → ${tasks.size}") }
        }
    }

    fun listByPriority(priority: Priority) {
        launchAction("listByPriority") {
            val tasks = client.listTasks(ListFilter.ByPriority(priority))
            update { it.copy(tasks = tasks, lastMessage = "Filter priority=${priority.label()} → ${tasks.size}") }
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
                    priority = Priority.PRIORITY_LOW,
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
        scope.cancel()
        client.close()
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

private fun Priority.label(): String = when (this) {
    Priority.PRIORITY_UNSPECIFIED -> "UNSPECIFIED"
    Priority.PRIORITY_LOW -> "LOW"
    Priority.PRIORITY_MEDIUM -> "MEDIUM"
    Priority.PRIORITY_HIGH -> "HIGH"
    Priority.PRIORITY_URGENT -> "URGENT"
    is Priority.UNRECOGNIZED -> "UNRECOGNIZED(${number})"
}

private fun Status.label(): String = when (this) {
    Status.STATUS_UNSPECIFIED -> "UNSPECIFIED"
    Status.STATUS_TODO -> "TODO"
    Status.STATUS_IN_PROGRESS -> "IN_PROGRESS"
    Status.STATUS_DONE -> "DONE"
    Status.STATUS_ARCHIVED -> "ARCHIVED"
    is Status.UNRECOGNIZED -> "UNRECOGNIZED(${number})"
}
