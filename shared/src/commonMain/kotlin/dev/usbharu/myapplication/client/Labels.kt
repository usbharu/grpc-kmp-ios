package dev.usbharu.myapplication.client

import dev.usbharu.myapplication.tasks.Priority
import dev.usbharu.myapplication.tasks.Status
import dev.usbharu.myapplication.tasks.Task
import dev.usbharu.myapplication.tasks.TaskEvent

object TaskLabels {
    val priorities: List<Priority> = listOf(
        Priority.PRIORITY_LOW,
        Priority.PRIORITY_MEDIUM,
        Priority.PRIORITY_HIGH,
        Priority.PRIORITY_URGENT,
    )

    val statuses: List<Status> = listOf(
        Status.STATUS_TODO,
        Status.STATUS_IN_PROGRESS,
        Status.STATUS_DONE,
        Status.STATUS_ARCHIVED,
    )

    fun label(priority: Priority): String = when (priority) {
        Priority.PRIORITY_UNSPECIFIED -> "UNSPECIFIED"
        Priority.PRIORITY_LOW -> "LOW"
        Priority.PRIORITY_MEDIUM -> "MEDIUM"
        Priority.PRIORITY_HIGH -> "HIGH"
        Priority.PRIORITY_URGENT -> "URGENT"
        is Priority.UNRECOGNIZED -> "UNRECOGNIZED(${priority.number})"
    }

    fun label(status: Status): String = when (status) {
        Status.STATUS_UNSPECIFIED -> "UNSPECIFIED"
        Status.STATUS_TODO -> "TODO"
        Status.STATUS_IN_PROGRESS -> "IN_PROGRESS"
        Status.STATUS_DONE -> "DONE"
        Status.STATUS_ARCHIVED -> "ARCHIVED"
        is Status.UNRECOGNIZED -> "UNRECOGNIZED(${status.number})"
    }

    fun summary(task: Task): String =
        "[${label(task.status)}|${label(task.priority)}] ${task.title}"

    fun summary(event: TaskEvent): String {
        val when_ = event.atMillis
        return when (val e = event.event) {
            is TaskEvent.Event.Created -> "[$when_] CREATED ${e.value.id.take(8)}… ${e.value.title}"
            is TaskEvent.Event.Updated -> "[$when_] UPDATED ${e.value.id.take(8)}… ${e.value.title}"
            is TaskEvent.Event.DeletedId -> "[$when_] DELETED ${e.value.take(8)}…"
            null -> "[$when_] <empty>"
        }
    }
}
