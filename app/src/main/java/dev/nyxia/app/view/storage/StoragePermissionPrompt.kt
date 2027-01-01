package dev.nyxia.app.view.storage

/**
 * One-shot policy for the automatic storage explanation. The explanation is shown only the
 * first time host storage access is missing; afterwards the manual entry in Settings is the
 * only path. The flag is recorded when the dialog is shown, so cancelling, denying, returning
 * from system settings without granting, activity recreation and process restarts all keep it
 * consumed.
 */
class StoragePermissionPrompt(
    private val alreadyExplained: () -> Boolean,
    private val markExplained: () -> Unit
) {
    fun shouldAutoExplain(storageGranted: Boolean): Boolean =
        !storageGranted && !alreadyExplained()

    fun onAutoExplanationShown() {
        markExplained()
    }

    companion object {
        const val PREFS_NAME = "host_storage_permission"
        const val KEY_EXPLAINED = "auto_explained"
    }
}

/** Keeps one system authorization request in flight and refuses overlapping launches. */
class StoragePermissionGate {
    var pending: Boolean = false
        private set

    fun tryBegin(blockedByOther: Boolean = false): Boolean {
        if (pending || blockedByOther) return false
        pending = true
        return true
    }

    fun end() {
        pending = false
    }
}
