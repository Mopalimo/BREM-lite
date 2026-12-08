package com.brem.lite.data.cloud

import com.brem.lite.data.local.BremDatabase
import com.brem.lite.data.local.RepaymentEntity
import java.time.Instant

/**
 * Mirrors server-owned repayment reports into the lender's local Room cache.
 * The server report ID is the stable key; local-only offline records remain untouched.
 */
suspend fun syncCloudRepaymentReports(database: BremDatabase, client: BremCloudClient) {
    val reports = client.lenderRepaymentReports()
    for (index in 0 until reports.length()) {
        val row = reports.optJSONObject(index) ?: continue
        val cloudId = row.optString("id").takeIf { it.isNotBlank() } ?: continue
        val cloudLoanId = row.optString("loan_id").takeIf { it.isNotBlank() } ?: continue
        val loan = database.loanDao().findByCloudLoanId(cloudLoanId) ?: continue
        val amount = row.optLong("amount_minor", 0L)
        if (amount <= 0L) continue
        val status = row.optString("status")
        if (status !in setOf("PENDING", "CONFIRMED", "DECLINED")) continue
        val paidAt = parseTimestamp(row.optString("reported_paid_at")) ?: continue
        val submittedAt = parseTimestamp(row.optString("submitted_at")) ?: paidAt
        val reviewedAt = parseTimestamp(row.optString("reviewed_at"))
        val existing = database.repaymentDao().findByCloudRepaymentId(cloudId)
        database.repaymentDao().upsertCloudRepayment(
            RepaymentEntity(
                id = existing?.id ?: 0L,
                loanId = loan.id,
                amountMinor = amount,
                paidAt = paidAt,
                note = row.optString("note"),
                receiptReference = row.optString("transaction_reference").takeIf { it.isNotBlank() },
                paymentMethod = row.optString("payment_method").ifBlank { "CASH" },
                status = status,
                submittedAt = submittedAt,
                reviewerNote = row.optString("reviewer_note"),
                reviewedAt = reviewedAt,
                cloudRepaymentId = cloudId
            )
        )
    }
}

private fun parseTimestamp(value: String): Long? =
    value.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
