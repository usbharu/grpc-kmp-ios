package dev.usbharu.myapplication.client

import dev.usbharu.myapplication.tasks.Tasks

object TaskLabels {
    val priorities: List<Tasks.Priority> = listOf(
        Tasks.Priority.PriorityLow,
        Tasks.Priority.PriorityMedium,
        Tasks.Priority.PriorityHigh,
        Tasks.Priority.PriorityUrgent,
    )

    val statuses: List<Tasks.Status> = listOf(
        Tasks.Status.StatusTodo,
        Tasks.Status.StatusInProgress,
        Tasks.Status.StatusDone,
        Tasks.Status.StatusArchived,
    )

    fun label(priority: Tasks.Priority): String = when (priority) {
        Tasks.Priority.PriorityUnspecified -> "UNSPECIFIED"
        Tasks.Priority.PriorityLow -> "LOW"
        Tasks.Priority.PriorityMedium -> "MEDIUM"
        Tasks.Priority.PriorityHigh -> "HIGH"
        Tasks.Priority.PriorityUrgent -> "URGENT"
        else -> "UNRECOGNIZED(${priority.number})"
    }

    fun label(status: Tasks.Status): String = when (status) {
        Tasks.Status.StatusUnspecified -> "UNSPECIFIED"
        Tasks.Status.StatusTodo -> "TODO"
        Tasks.Status.StatusInProgress -> "IN_PROGRESS"
        Tasks.Status.StatusDone -> "DONE"
        Tasks.Status.StatusArchived -> "ARCHIVED"
        else -> "UNRECOGNIZED(${status.number})"
    }

    fun summary(task: Tasks.Task): String =
        "[${label(task.status)}|${label(task.priority)}] ${task.title}"

    fun summary(event: Tasks.TaskEvent): String {
        val at = event.atMillis
        return when (val e = event.event) {
            is Tasks.TaskEvent.Event.Created -> "[$at] CREATED ${e.created.id.take(8)}… ${e.created.title}"
            is Tasks.TaskEvent.Event.Updated -> "[$at] UPDATED ${e.updated.id.take(8)}… ${e.updated.title}"
            is Tasks.TaskEvent.Event.DeletedId -> "[$at] DELETED ${e.deletedId.take(8)}…"
            else -> "[$at] <empty>"
        }
    }
}
