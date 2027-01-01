package com.max.assistant

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

data class PendingActionConfirmation(
    val id: Long = System.nanoTime(),
    val title: String,
    val details: String,
    val confirmLabel: String = "Confirm",
    val cancelLabel: String = "Cancel"
)

/**
 * Forces explicit on-screen user confirmation before sensitive actions
 * (sending messages, deleting memories/data, placing phone or WhatsApp calls, etc.).
 * Nothing runs unless the user explicitly taps Confirm.
 */
object ActionConfirmationManager {
    private val _pending = MutableStateFlow<PendingActionConfirmation?>(null)
    val pending: StateFlow<PendingActionConfirmation?> = _pending.asStateFlow()

    @Volatile
    private var activeDeferred: CompletableDeferred<Boolean>? = null

    suspend fun requestConfirmation(
        context: Context,
        title: String,
        details: String,
        confirmLabel: String = "Confirm",
        cancelLabel: String = "Cancel",
        timeoutMs: Long = 60_000L
    ): Boolean {
        // Cancel any previous pending prompt safely
        activeDeferred?.complete(false)

        val deferred = CompletableDeferred<Boolean>()
        activeDeferred = deferred
        val req = PendingActionConfirmation(
            title = title,
            details = details,
            confirmLabel = confirmLabel,
            cancelLabel = cancelLabel
        )
        _pending.value = req

        // Bring app forward so the user clearly sees the confirmation dialog
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            context.startActivity(intent)
        }

        val confirmed = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
        if (_pending.value?.id == req.id) {
            _pending.value = null
        }
        if (activeDeferred === deferred) {
            activeDeferred = null
        }
        return confirmed
    }

    fun respond(confirmed: Boolean) {
        val d = activeDeferred
        _pending.value = null
        activeDeferred = null
        d?.complete(confirmed)
    }
}
