package dev.usbharu.myapplication.android.grpc

import dev.usbharu.myapplication.grpc.tasks.BulkCreateResponse
import dev.usbharu.myapplication.grpc.tasks.CreateTaskRequest
import dev.usbharu.myapplication.grpc.tasks.DeleteTaskRequest
import dev.usbharu.myapplication.grpc.tasks.GetTaskRequest
import dev.usbharu.myapplication.grpc.tasks.ListTasksRequest
import dev.usbharu.myapplication.grpc.tasks.Priority
import dev.usbharu.myapplication.grpc.tasks.Status
import dev.usbharu.myapplication.grpc.tasks.TagsUpdate
import dev.usbharu.myapplication.grpc.tasks.Task
import dev.usbharu.myapplication.grpc.tasks.TaskEvent
import dev.usbharu.myapplication.grpc.tasks.TaskServiceGrpcKt.TaskServiceCoroutineStub
import dev.usbharu.myapplication.grpc.tasks.UpdateTaskRequest
import dev.usbharu.myapplication.grpc.tasks.WatchEventsRequest
import dev.usbharu.myapplication.grpc.tasks.createTaskRequest
import dev.usbharu.myapplication.grpc.tasks.deleteTaskRequest
import dev.usbharu.myapplication.grpc.tasks.getTaskRequest
import dev.usbharu.myapplication.grpc.tasks.listTasksRequest
import dev.usbharu.myapplication.grpc.tasks.tagsUpdate
import dev.usbharu.myapplication.grpc.tasks.task
import dev.usbharu.myapplication.grpc.tasks.updateTaskRequest
import dev.usbharu.myapplication.grpc.tasks.watchEventsRequest
import io.grpc.ManagedChannel
import io.grpc.okhttp.OkHttpChannelBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import java.util.concurrent.TimeUnit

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

class GrpcTaskClient(
    host: String = "10.0.2.2",
    port: Int = 9090,
) {
    private val channel: ManagedChannel = OkHttpChannelBuilder
        .forAddress(host, port)
        .usePlaintext()
        .build()
    private val stub = TaskServiceCoroutineStub(channel)

    suspend fun createTask(
        title: String,
        description: String,
        priority: Priority,
        tags: List<String>,
        labels: Map<String, String>,
        assigneeUserId: String,
        assigneeDisplayName: String,
    ): Task = stub.createTask(createTaskRequest {
        this.title = title
        this.description = description
        this.priority = priority
        this.tags += tags
        this.labels.putAll(labels)
        this.assignee = Task.Assignee.newBuilder()
            .setUserId(assigneeUserId)
            .setDisplayName(assigneeDisplayName)
            .build()
    })

    suspend fun getTask(id: String): Task =
        stub.getTask(getTaskRequest { this.id = id })

    suspend fun updateStatus(id: String, status: Status): Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            this.newStatus = status
        })

    suspend fun updatePriority(id: String, priority: Priority): Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            this.newPriority = priority
        })

    suspend fun updateTitle(id: String, newTitle: String): Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            this.newTitle = newTitle
        })

    suspend fun updateTags(id: String, tags: List<String>): Task =
        stub.updateTask(updateTaskRequest {
            this.id = id
            this.newTags = tagsUpdate { this.tags += tags }
        })

    suspend fun deleteTask(id: String): Boolean =
        stub.deleteTask(deleteTaskRequest { this.id = id }).success

    suspend fun listTasks(filter: ListFilter? = null, limit: Int = 0): List<Task> {
        val request = listTasksRequest {
            this.limit = limit
            when (filter) {
                is ListFilter.ByStatus -> this.byStatus = filter.status
                is ListFilter.ByPriority -> this.byPriority = filter.priority
                is ListFilter.ByTag -> this.byTag = filter.tag
                null -> {}
            }
        }
        return stub.listTasks(request).toList()
    }

    fun watchEvents(): Flow<TaskEvent> =
        stub.watchEvents(watchEventsRequest { })

    suspend fun bulkCreate(drafts: List<TaskDraft>): BulkCreateResponse {
        val requests = drafts.map { draft ->
            createTaskRequest {
                title = draft.title
                description = draft.description
                priority = draft.priority
                tags += draft.tags
                labels.putAll(draft.labels)
                assignee = Task.Assignee.newBuilder()
                    .setUserId(draft.assigneeUserId)
                    .setDisplayName(draft.assigneeDisplayName)
                    .build()
            }
        }
        return stub.bulkCreate(requests.asFlow())
    }

    fun close() {
        channel.shutdownNow().awaitTermination(2, TimeUnit.SECONDS)
    }
}
