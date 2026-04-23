package dev.usbharu.myapplication.client

import dev.usbharu.myapplication.tasks.Tasks
import dev.usbharu.myapplication.tasks.createTaskRequest
import dev.usbharu.myapplication.tasks.deleteTaskRequest
import dev.usbharu.myapplication.tasks.getTaskRequest
import dev.usbharu.myapplication.tasks.listTasksRequest
import dev.usbharu.myapplication.tasks.tagsUpdate
import dev.usbharu.myapplication.tasks.updateTaskRequest
import dev.usbharu.myapplication.tasks.watchEventsRequest
import dev.usbharu.myapplication.tasks.assignee
import io.github.timortel.kmpgrpc.core.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList

class TaskClient(
    host: String = "127.0.0.1",
    port: Int = 9090,
) {
    private val channel: Channel = Channel.Builder
        .forAddress(host, port)
        .usePlaintext()
        .build()
    private val stub = Tasks.TaskServiceStub(channel)

    suspend fun createTask(
        title: String,
        description: String,
        priority: Tasks.Priority,
        tags: List<String>,
        labels: Map<String, String>,
        assigneeUserId: String,
        assigneeDisplayName: String,
    ): Tasks.Task = stub.createTask(createTaskRequest {
        this.title = title
        this.description = description
        this.priority = priority
        this.tagsList.addAll(tags)
        this.labelsMap.putAll(labels)
        this.assignee = assignee {
            userId = assigneeUserId
            displayName = assigneeDisplayName
        }
    })

    suspend fun getTask(id: String): Tasks.Task =
        stub.getTask(getTaskRequest { this.id = id })

    suspend fun updateStatus(id: String, status: Tasks.Status): Tasks.Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            update = Tasks.UpdateTaskRequest.Update.NewStatus(status)
        })

    suspend fun updatePriority(id: String, priority: Tasks.Priority): Tasks.Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            update = Tasks.UpdateTaskRequest.Update.NewPriority(priority)
        })

    suspend fun updateTitle(id: String, title: String): Tasks.Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            update = Tasks.UpdateTaskRequest.Update.NewTitle(title)
        })

    suspend fun updateTags(id: String, tags: List<String>): Tasks.Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            update = Tasks.UpdateTaskRequest.Update.NewTags(
                tagsUpdate { tagsList.addAll(tags) }
            )
        })

    suspend fun deleteTask(id: String): Boolean =
        stub.deleteTask(deleteTaskRequest { this.id = id }).success

    suspend fun listTasks(filter: ListFilter? = null, limit: Int = 0): List<Tasks.Task> {
        val request = listTasksRequest {
            this.limit = limit
            this.filter = when (filter) {
                is ListFilter.ByStatus -> Tasks.ListTasksRequest.Filter.ByStatus(filter.status)
                is ListFilter.ByPriority -> Tasks.ListTasksRequest.Filter.ByPriority(filter.priority)
                is ListFilter.ByTag -> Tasks.ListTasksRequest.Filter.ByTag(filter.tag)
                null -> Tasks.ListTasksRequest.Filter.NotSet
            }
        }
        return stub.listTasks(request).toList()
    }

    fun watchEvents(): Flow<Tasks.TaskEvent> =
        stub.watchEvents(watchEventsRequest { })

    suspend fun bulkCreate(drafts: List<TaskDraft>): Tasks.BulkCreateResponse {
        val requests = drafts.map { draft ->
            createTaskRequest {
                title = draft.title
                description = draft.description
                priority = draft.priority
                tagsList.addAll(draft.tags)
                labelsMap.putAll(draft.labels)
                assignee = assignee {
                    userId = draft.assigneeUserId
                    displayName = draft.assigneeDisplayName
                }
            }
        }
        return stub.bulkCreate(requests.asFlow())
    }

    suspend fun close() {
        channel.shutdown()
    }
}

sealed class ListFilter {
    data class ByStatus(val status: Tasks.Status) : ListFilter()
    data class ByPriority(val priority: Tasks.Priority) : ListFilter()
    data class ByTag(val tag: String) : ListFilter()
}

data class TaskDraft(
    val title: String,
    val description: String = "",
    val priority: Tasks.Priority = Tasks.Priority.PriorityMedium,
    val tags: List<String> = emptyList(),
    val labels: Map<String, String> = emptyMap(),
    val assigneeUserId: String = "bulk",
    val assigneeDisplayName: String = "Bulk Creator",
)
