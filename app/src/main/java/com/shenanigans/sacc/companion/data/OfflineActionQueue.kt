package com.shenanigans.sacc.companion.data

/**
 * Safe offline action queue for when Tailscale is temporarily unreachable.
 * HARD INVARIANT: Strict allowlist of non-destructive routine actions ONLY (`autopilot.toggle`, `snooze.set`).
 * A2 Approvals, model downloads, and arbitrary commands are strictly forbidden offline.
 */
class OfflineActionQueue {

    enum class ActionTier { SAFE_ROUTINE, A2_APPROVAL }

    data class QueuedCommand(
        val id: String,
        val actionType: String,
        val payloadJson: String,
        val tier: ActionTier,
        val queuedAtMs: Long = System.currentTimeMillis()
    )

    data class EnqueueResult(val accepted: Boolean, val reason: String)

    private val queue = ArrayDeque<QueuedCommand>()

    @Synchronized
    fun enqueue(command: QueuedCommand, standbyRevoked: Boolean = false): EnqueueResult {
        if (standbyRevoked) {
            return EnqueueResult(false, "Blocked: Kill Switch Standby Mode is active.")
        }
        if (command.tier != ActionTier.SAFE_ROUTINE || command.actionType !in ALLOWED_OFFLINE_ACTIONS) {
            return EnqueueResult(
                accepted = false,
                reason = "Blocked: Only allowlisted routine actions ($ALLOWED_OFFLINE_ACTIONS) may be queued offline; A2 approvals require live biometric confirmation."
            )
        }
        if (queue.size >= MAX_QUEUE_SIZE) {
            return EnqueueResult(accepted = false, reason = "Offline queue is full ($MAX_QUEUE_SIZE items).")
        }
        queue.addLast(command)
        return EnqueueResult(accepted = true, reason = "Queued for next Tailscale reconnection.")
    }

    @Synchronized
    fun drainAll(nowMs: Long = System.currentTimeMillis(), standbyRevoked: Boolean = false): List<QueuedCommand> {
        if (standbyRevoked) {
            queue.clear()
            return emptyList()
        }
        val valid = queue.filter { nowMs - it.queuedAtMs <= ENTRY_TTL_MS }
        queue.clear()
        return valid
    }

    @Synchronized
    fun size(): Int = queue.size

    @Synchronized
    fun clear() = queue.clear()

    companion object {
        const val MAX_QUEUE_SIZE = 25
        const val ENTRY_TTL_MS = 15L * 60L * 1000L
        val ALLOWED_OFFLINE_ACTIONS = setOf("autopilot.toggle", "snooze.set")
    }
}
