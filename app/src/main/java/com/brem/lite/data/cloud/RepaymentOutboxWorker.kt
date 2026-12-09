package com.brem.lite.data.cloud

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.brem.lite.BremLiteApplication
import com.brem.lite.data.local.RepaymentOutboxEntity
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Replays queued repayment submissions only after network connectivity is available.
 * The original requestId is sent unchanged so the server can safely deduplicate retries.
 */
object RepaymentOutboxScheduler {
    private const val UNIQUE_WORK = "brem-repayment-outbox-sync"

    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<RepaymentOutboxWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

private class OutboxPermanentException(message: String) : Exception(message)

class RepaymentOutboxWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val database = (applicationContext as BremLiteApplication).database
        val dao = database.repaymentOutboxDao()
        val client = BremCloudClient(applicationContext)
        val ownerUserId = try {
            client.currentSessionUserId()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            return Result.retry()
        }

        for (item in dao.pendingForOwner(ownerUserId)) {
            try {
                replay(client, item)
                dao.markSynced(item.requestId)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                val attempts = item.attempts + 1
                val message = error.message?.take(500) ?: "Cloud sync failed."
                val code = (error as? BremCloudException)?.httpCode
                // 409 is a business conflict (e.g. overpayment or reused idempotency key),
                // not a transient network failure. Do not retry it forever.
                val permanentClientError = (code != null &&
                    code in 400..499 && code !in setOf(408, 425, 429)) ||
                    error is OutboxPermanentException ||
                    error is org.json.JSONException ||
                    error is IllegalArgumentException

                dao.recordAttempt(
                    requestId = item.requestId,
                    attempts = attempts,
                    error = message,
                    state = if (permanentClientError) "FAILED" else "PENDING"
                )

                // Keep later operations queued; retry the whole pending queue on transient failures.
                if (!permanentClientError) return Result.retry()
            }
        }

        // Repayment reports are shared across the lender/customer workflow, but the
        // local Room reconciliation endpoint is lender-scoped. Calling it from a
        // customer session returns an authorization error and would retry forever
        // even after every customer outbox item had been uploaded successfully.
        val (role, hasLenderProfile) = try {
            val metadata = client.currentUser().optJSONObject("app_metadata")
            val currentRole = metadata?.optString("brem_role").orEmpty()
            // Existing lender accounts may predate explicit brem_role metadata.
            // Verify their own lender profile through RLS before using the fallback.
            val verifiedLender = currentRole.isBlank() && client.hasLenderProfile()
            currentRole to verifiedLender
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            return Result.retry()
        }

        when {
            shouldReconcileLenderRepaymentCache(role, hasLenderProfile) -> {
                try {
                    // A reconnect should refresh customer and loan records as well as repayments.
                    syncCloudLenderCustomersAndLoans(database, client)
                    syncCloudRepaymentReports(database, client)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    // Do not report success while lender cloud-to-local reconciliation is incomplete.
                    return Result.retry()
                }
            }
            role == "customer" -> {
                // Customer screens read their own reports from Supabase directly.
                // Their successful outbox uploads do not need lender-side Room reconciliation.
            }
            else -> return Result.retry()
        }
        return Result.success()
    }

    private suspend fun replay(client: BremCloudClient, item: RepaymentOutboxEntity) {
        val payload = JSONObject(item.payloadJson)
        when (item.operation) {
            OP_CUSTOMER_REPORT -> client.submitRepaymentReport(
                loanId = payload.getString("loan_id"),
                amountMinor = payload.getLong("amount_minor"),
                paidAtIso = payload.getString("paid_at"),
                paymentMethod = payload.getString("payment_method"),
                transactionReference = payload.optString("transaction_reference"),
                note = payload.optString("note"),
                clientRequestId = item.requestId
            )
            OP_LENDER_REPAYMENT -> client.recordLenderRepayment(
                loanId = payload.getString("loan_id"),
                amountMinor = payload.getLong("amount_minor"),
                paidAtIso = payload.getString("paid_at"),
                paymentMethod = payload.getString("payment_method"),
                transactionReference = payload.optString("transaction_reference"),
                note = payload.optString("note"),
                clientRequestId = item.requestId
            )
            else -> throw OutboxPermanentException("Aina ya ombi la malipo haijulikani.")
        }
    }

    companion object {
        const val OP_CUSTOMER_REPORT = "CUSTOMER_REPAYMENT_REPORT"
        const val OP_LENDER_REPAYMENT = "LENDER_REPAYMENT"
    }
}
