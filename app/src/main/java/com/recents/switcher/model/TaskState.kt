package com.recents.switcher.model

/**
 * Best-effort classification of an app's current run state. Determined once
 * when the switcher opens (or on an explicit refresh) - never polled
 * continuously, to keep idle CPU usage at ~0%.
 */
enum class TaskState {
    /** Currently the visible, focused task. */
    FOREGROUND,

    /** Has a live task/process that is not currently focused. */
    BACKGROUND,

    /** Process is gone but the OS retains a cached/recents entry for it. */
    CACHED,

    /** No visible task, but a process with active services is still alive. */
    SERVICE_ONLY,

    /** State could not be determined (e.g. permissions unavailable). */
    UNKNOWN,
}
