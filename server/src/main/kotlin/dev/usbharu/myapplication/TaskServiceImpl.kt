package dev.usbharu.myapplication

import dev.usbharu.myapplication.tasks.BulkCreateResponse
import dev.usbharu.myapplication.tasks.CreateTaskRequest
import dev.usbharu.myapplication.tasks.DeleteTaskRequest
import dev.usbharu.myapplication.tasks.DeleteTaskResponse
import dev.usbharu.myapplication.tasks.GetTaskRequest
import dev.usbharu.myapplication.tasks.ListTasksRequest
import dev.usbharu.myapplication.tasks.Priority
import dev.usbharu.myapplication.tasks.Status
import dev.usbharu.myapplication.tasks.Task
import dev.usbharu.myapplication.tasks.TaskEvent
import dev.usbharu.myapplication.tasks.TaskService
import dev.usbharu.myapplication.tasks.UpdateTaskRequest
import dev.usbharu.myapplication.tasks.WatchEventsRequest
import dev.usbharu.myapplication.tasks.copy
import dev.usbharu.myapplication.tasks.invoke
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.fold
import kotlinx.coroutines.flow.take
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TaskServiceImpl : TaskService {
    private val tasks = ConcurrentHashMap<String, Task>()
    private val events = MutableSharedFlow<TaskEvent>(extraBufferCapacity = 128, replay = 0)

    override suspend fun CreateTask(message: CreateTaskRequest): Task {
        val now = System.currentTimeMillis()
        val newId = UUID.randomUUID().toString()
        val task = Task {
            id = newId
            title = message.title
            description = message.description
            priority = if (message.priority == Priority.PRIORITY_UNSPECIFIED) {
                Priority.PRIORITY_MEDIUM
            } else {
                message.priority
            }
            status = Status.STATUS_TODO
            tags = message.tags
            labels = message.labels
            createdAtMillis = now
            updatedAtMillis = now
            assignee = message.assignee
        }
        tasks[newId] = task
        events.tryEmit(TaskEvent {
            atMillis = now
            event = TaskEvent.Event.Created(task)
        })
        return task
    }

    override suspend fun GetTask(message: GetTaskRequest): Task {
        return tasks[message.id]
            ?: error("Task ${message.id} not found")
    }

    override suspend fun UpdateTask(message: UpdateTaskRequest): Task {
        val current = tasks[message.id] ?: error("Task ${message.id} not found")
        val now = System.currentTimeMillis()
        val updated = when (val u = message.update) {
            is UpdateTaskRequest.Update.NewStatus -> current.copy {
                status = u.value
                updatedAtMillis = now
            }
            is UpdateTaskRequest.Update.NewPriority -> current.copy {
                priority = u.value
                updatedAtMillis = now
            }
            is UpdateTaskRequest.Update.NewTitle -> current.copy {
                title = u.value
                updatedAtMillis = now
            }
            is UpdateTaskRequest.Update.NewTags -> current.copy {
                tags = u.value.tags
                updatedAtMillis = now
            }
            null -> current
        }
        tasks[message.id] = updated
        events.tryEmit(TaskEvent {
            atMillis = now
            event = TaskEvent.Event.Updated(updated)
        })
        return updated
    }

    override suspend fun DeleteTask(message: DeleteTaskRequest): DeleteTaskResponse {
        val removed = tasks.remove(message.id)
        if (removed != null) {
            events.tryEmit(TaskEvent {
                atMillis = System.currentTimeMillis()
                event = TaskEvent.Event.DeletedId(message.id)
            })
        }
        return DeleteTaskResponse { success = removed != null }
    }

    override fun ListTasks(message: ListTasksRequest): Flow<Task> {
        val snapshot = tasks.values.sortedByDescending { it.updatedAtMillis }
        val filtered = when (val f = message.filter) {
            is ListTasksRequest.Filter.ByStatus -> snapshot.filter { it.status == f.value }
            is ListTasksRequest.Filter.ByPriority -> snapshot.filter { it.priority == f.value }
            is ListTasksRequest.Filter.ByTag -> snapshot.filter { f.value in it.tags }
            null -> snapshot
        }
        val limited = if (message.limit > 0) filtered.take(message.limit) else filtered
        return limited.asFlow()
    }

    override fun WatchEvents(message: WatchEventsRequest): Flow<TaskEvent> {
        return events.asSharedFlow()
    }

    override suspend fun BulkCreate(message: Flow<CreateTaskRequest>): BulkCreateResponse {
        val createdIds = message.fold(mutableListOf<String>()) { acc, req ->
            acc += CreateTask(req).id
            acc
        }
        return BulkCreateResponse {
            createdCount = createdIds.size
            ids = createdIds
        }
    }
}
