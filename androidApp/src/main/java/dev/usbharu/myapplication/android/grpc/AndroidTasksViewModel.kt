package dev.usbharu.myapplication.android.grpc

import dev.usbharu.myapplication.grpc.tasks.Priority
import dev.usbharu.myapplication.grpc.tasks.Status
import dev.usbharu.myapplication.grpc.tasks.Task
import dev.usbharu.myapplication.grpc.tasks.TaskEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

class AndroidTasksViewModel(
    host: String = "10.0.2.2",
    port: Int = 9090,
    private val client: GrpcTaskClient = GrpcTaskClient(host, port),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow(TasksUiState())
    val state: StateFlow<TasksUiState> = _state.asStateFlow()

    private var watchJob: Job? = null
    private var creationCounter = 0

    fun refresh() = action("listTasks") {
        val tasks = client.listTasks()
        update { it.copy(tasks = tasks, lastMessage = "Loaded ${tasks.size} tasks") }
    }

    fun createSampleTask() = action("createTask") {
        creationCounter += 1
        val created = client.createTask(
            title = "Android sample #$creationCounter",
            description = "Created from Android (grpc-kotlin)",
            priority = listOf(
                Priority.PRIORITY_LOW, Priority.PRIORITY_MEDIUM,
                Priority.PRIORITY_HIGH, Priority.PRIORITY_URGENT,
            )[creationCounter % 4],
            tags = listOf("android", "sample", "round$creationCounter"),
            labels = mapOf("origin" to "android-app", "round" to creationCounter.toString()),
            assigneeUserId = "android-user",
            assigneeDisplayName = "Android User",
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

    fun getTask(id: String) = action("getTask") {
        val task = client.getTask(id)
        update { it.copy(lastTask = task, lastMessage = "Got ${task.title}") }
    }

    fun updateStatus(id: String, status: Status) = action("updateStatus") {
        val updated = client.updateStatus(id, status)
        val refreshed = client.listTasks()
        update {
            it.copy(
                lastTask = updated,
                tasks = refreshed,
                lastMessage = "Status → ${labelOf(status)}",
            )
        }
    }

    fun updatePriority(id: String, priority: Priority) = action("updatePriority") {
        val updated = client.updatePriority(id, priority)
        val refreshed = client.listTasks()
        update {
            it.copy(
                lastTask = updated,
                tasks = refreshed,
                lastMessage = "Priority → ${labelOf(priority)}",
            )
        }
    }

    fun updateTitle(id: String, newTitle: String) = action("updateTitle") {
        val updated = client.updateTitle(id, newTitle)
        val refreshed = client.listTasks()
        update {
            it.copy(lastTask = updated, tasks = refreshed, lastMessage = "Title updated")
        }
    }

    fun updateTags(id: String, tags: List<String>) = action("updateTags") {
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

    fun deleteTask(id: String) = action("deleteTask") {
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

    fun listByStatus(status: Status) = action("listByStatus") {
        val tasks = client.listTasks(ListFilter.ByStatus(status))
        update { it.copy(tasks = tasks, lastMessage = "Filter status=${labelOf(status)} → ${tasks.size}") }
    }

    fun listByPriority(priority: Priority) = action("listByPriority") {
        val tasks = client.listTasks(ListFilter.ByPriority(priority))
        update { it.copy(tasks = tasks, lastMessage = "Filter priority=${labelOf(priority)} → ${tasks.size}") }
    }

    fun listByTag(tag: String) = action("listByTag") {
        val tasks = client.listTasks(ListFilter.ByTag(tag))
        update { it.copy(tasks = tasks, lastMessage = "Filter tag=$tag → ${tasks.size}") }
    }

    fun bulkCreateSamples(count: Int = 3) = action("bulkCreate") {
        val drafts = (1..count).map { i ->
            TaskDraft(
                title = "AndroidBulk #$i",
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
                    update { s -> s.copy(events = (listOf(event) + s.events).take(50)) }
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

    private fun action(name: String, block: suspend () -> Unit) {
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

    companion object {
        fun labelOf(p: Priority): String = when (p) {
            Priority.PRIORITY_UNSPECIFIED -> "UNSPECIFIED"
            Priority.PRIORITY_LOW -> "LOW"
            Priority.PRIORITY_MEDIUM -> "MEDIUM"
            Priority.PRIORITY_HIGH -> "HIGH"
            Priority.PRIORITY_URGENT -> "URGENT"
            Priority.UNRECOGNIZED -> "UNRECOGNIZED"
        }

        fun labelOf(s: Status): String = when (s) {
            Status.STATUS_UNSPECIFIED -> "UNSPECIFIED"
            Status.STATUS_TODO -> "TODO"
            Status.STATUS_IN_PROGRESS -> "IN_PROGRESS"
            Status.STATUS_DONE -> "DONE"
            Status.STATUS_ARCHIVED -> "ARCHIVED"
            Status.UNRECOGNIZED -> "UNRECOGNIZED"
        }

        fun summary(task: Task): String =
            "[${labelOf(task.status)}|${labelOf(task.priority)}] ${task.title}"

        fun summary(event: TaskEvent): String {
            val at = event.atMillis
            return when (event.eventCase) {
                TaskEvent.EventCase.CREATED -> "[$at] CREATED ${event.created.id.take(8)}… ${event.created.title}"
                TaskEvent.EventCase.UPDATED -> "[$at] UPDATED ${event.updated.id.take(8)}… ${event.updated.title}"
                TaskEvent.EventCase.DELETED_ID -> "[$at] DELETED ${event.deletedId.take(8)}…"
                TaskEvent.EventCase.EVENT_NOT_SET, null -> "[$at] <empty>"
            }
        }
    }
}
