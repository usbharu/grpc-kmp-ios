package dev.usbharu.myapplication.client

import dev.usbharu.myapplication.tasks.BulkCreateResponse
import dev.usbharu.myapplication.tasks.CreateTaskRequest
import dev.usbharu.myapplication.tasks.DeleteTaskRequest
import dev.usbharu.myapplication.tasks.GetTaskRequest
import dev.usbharu.myapplication.tasks.ListTasksRequest
import dev.usbharu.myapplication.tasks.Priority
import dev.usbharu.myapplication.tasks.Status
import dev.usbharu.myapplication.tasks.TagsUpdate
import dev.usbharu.myapplication.tasks.Task
import dev.usbharu.myapplication.tasks.TaskEvent
import dev.usbharu.myapplication.tasks.TaskService
import dev.usbharu.myapplication.tasks.UpdateTaskRequest
import dev.usbharu.myapplication.tasks.WatchEventsRequest
import dev.usbharu.myapplication.tasks.invoke
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.rpc.grpc.client.GrpcClient
import kotlinx.rpc.withService

class TaskClient(
    host: String = "127.0.0.1",
    port: Int = 9090,
) {
    private val grpcClient: GrpcClient = GrpcClient(host, port) {
        credentials = plaintext()
    }
    private val service: TaskService = grpcClient.withService<TaskService>()

    suspend fun createTask(
        title: String,
        description: String,
        priority: Priority,
        tags: List<String>,
        labels: Map<String, String>,
        assigneeUserId: String,
        assigneeDisplayName: String,
    ): Task = service.CreateTask(
        CreateTaskRequest {
            this.title = title
            this.description = description
            this.priority = priority
            this.tags = tags
            this.labels = labels
            this.assignee = Task.Assignee {
                userId = assigneeUserId
                displayName = assigneeDisplayName
            }
        }
    )

    suspend fun getTask(id: String): Task =
        service.GetTask(GetTaskRequest { this.id = id })

    suspend fun updateStatus(id: String, status: Status): Task =
        service.UpdateTask(UpdateTaskRequest {
            this.id = id
            update = UpdateTaskRequest.Update.NewStatus(status)
        })

    suspend fun updatePriority(id: String, priority: Priority): Task =
        service.UpdateTask(UpdateTaskRequest {
            this.id = id
            update = UpdateTaskRequest.Update.NewPriority(priority)
        })

    suspend fun updateTitle(id: String, title: String): Task =
        service.UpdateTask(UpdateTaskRequest {
            this.id = id
            update = UpdateTaskRequest.Update.NewTitle(title)
        })

    suspend fun updateTags(id: String, tags: List<String>): Task =
        service.UpdateTask(UpdateTaskRequest {
            this.id = id
            update = UpdateTaskRequest.Update.NewTags(
                TagsUpdate { this.tags = tags }
            )
        })

    suspend fun deleteTask(id: String): Boolean =
        service.DeleteTask(DeleteTaskRequest { this.id = id }).success

    suspend fun listTasks(filter: ListFilter? = null, limit: Int = 0): List<Task> {
        val request = ListTasksRequest {
            this.limit = limit
            this.filter = when (filter) {
                is ListFilter.ByStatus -> ListTasksRequest.Filter.ByStatus(filter.status)
                is ListFilter.ByPriority -> ListTasksRequest.Filter.ByPriority(filter.priority)
                is ListFilter.ByTag -> ListTasksRequest.Filter.ByTag(filter.tag)
                null -> null
            }
        }
        return service.ListTasks(request).toList()
    }

    fun watchEvents(): Flow<TaskEvent> =
        service.WatchEvents(WatchEventsRequest { })

    suspend fun bulkCreate(
        drafts: List<TaskDraft>,
    ): BulkCreateResponse {
        val requests = drafts.map { draft ->
            CreateTaskRequest {
                title = draft.title
                description = draft.description
                priority = draft.priority
                tags = draft.tags
                labels = draft.labels
                assignee = Task.Assignee {
                    userId = draft.assigneeUserId
                    displayName = draft.assigneeDisplayName
                }
            }
        }
        return service.BulkCreate(requests.asFlow())
    }

    fun close() {
        grpcClient.shutdown()
    }
}

sealed class ListFilter {
    data class ByStatus(val status: Status) : ListFilter()
    data class ByPriority(val priority: Priority) : ListFilter()
    data class ByTag(val tag: String) : ListFilter()
}

data class TaskDraft(
    val title: String,
    val description: String = "",
    val priority: Priority = Priority.PRIORITY_MEDIUM,
    val tags: List<String> = emptyList(),
    val labels: Map<String, String> = emptyMap(),
    val assigneeUserId: String = "bulk",
    val assigneeDisplayName: String = "Bulk Creator",
)
