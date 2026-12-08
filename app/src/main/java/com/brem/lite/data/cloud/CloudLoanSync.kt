package com.brem.lite.data.cloud

import com.brem.lite.data.local.BremDatabase
import com.brem.lite.data.local.CustomerEntity
import com.brem.lite.data.local.LoanEntity
import java.time.Instant

/**
 * Reconciles lender-owned customers and loan offers from Supabase into this device's Room cache.
 * Server IDs are the stable identity; local-only NIDA data is preserved when linking by phone.
 */
suspend fun syncCloudLenderCustomersAndLoans(database: BremDatabase, client: BremCloudClient) {
    val cloudCustomers = client.lenderCustomers()
    for (index in 0 until cloudCustomers.length()) {
        val remote = cloudCustomers.optJSONObject(index) ?: continue
        val cloudId = remote.optString("id")
        val fullName = remote.optString("full_name").trim()
        val phone = remote.optString("phone").trim()
        val code = remote.optString("customer_code").trim()
        if (cloudId.isBlank() || fullName.isBlank() || phone.isBlank()) continue

        val createdAt = parseCloudTimestamp(remote.optString("created_at")) ?: System.currentTimeMillis()
        val byCloudId = database.customerDao().findByCloudCustomerId(cloudId)
        if (byCloudId != null) {
            database.customerDao().updateCloudCustomer(byCloudId.id, fullName, phone, cloudId, code)
        } else {
            val byPhone = database.customerDao().findByPhone(phone)
            if (byPhone != null) {
                // Never attach a local customer already linked to a different cloud identity.
                if (byPhone.cloudCustomerId.isBlank() || byPhone.cloudCustomerId == cloudId) {
                    database.customerDao().updateCloudCustomer(byPhone.id, fullName, phone, cloudId, code)
                }
            } else {
                database.customerDao().insert(
                    CustomerEntity(
                        fullName = fullName,
                        phone = phone,
                        cloudCustomerId = cloudId,
                        customerCode = code,
                        createdAt = createdAt
                    )
                )
            }
        }
    }

    val cloudOffers = client.lenderLoanOffers()
    for (index in 0 until cloudOffers.length()) {
        val offer = cloudOffers.optJSONObject(index) ?: continue
        val cloudId = offer.optString("id")
        val remoteStatus = offer.optString("status")
        val cloudCustomerId = offer.optString("customer_id")
        if (cloudId.isBlank() || cloudCustomerId.isBlank() ||
            remoteStatus !in listOf("PENDING_CUSTOMER", "ACCEPTED", "DECLINED", "CANCELLED")) continue

        val customer = database.customerDao().findByCloudCustomerId(cloudCustomerId) ?: continue
        val respondedAt = parseCloudTimestamp(offer.optString("responded_at"))
        val localStatus = if (remoteStatus == "CANCELLED") "DECLINED" else remoteStatus
        val existingLoan = database.loanDao().findByCloudLoanId(cloudId)
        if (existingLoan != null) {
            if (remoteStatus != "PENDING_CUSTOMER") {
                database.loanDao().syncCloudResponse(
                    cloudId,
                    localStatus,
                    respondedAt,
                    offer.optString("customer_response_note")
                )
            }
            continue
        }

        val terms = offer.optJSONObject("terms_snapshot") ?: continue
        val principal = terms.optLong("principal_minor", 0L)
        val interestBps = terms.optInt("monthly_interest_basis_points", -1)
        val termValue = terms.optInt("term_value", 0)
        val termUnit = terms.optString("term_unit")
        if (principal <= 0L || interestBps < 0 || termValue <= 0 ||
            termUnit !in listOf("DAYS", "WEEKS", "MONTHS", "YEARS")) continue

        val issuedAt = parseCloudTimestamp(terms.optString("issued_at")) ?: continue
        val dueAt = parseCloudTimestamp(terms.optString("due_at")) ?: continue
        if (dueAt <= issuedAt) continue
        val months = when (termUnit) {
            "DAYS" -> ((termValue + 29) / 30).coerceAtLeast(1)
            "WEEKS" -> ((termValue * 7 + 29) / 30).coerceAtLeast(1)
            "MONTHS" -> termValue
            else -> termValue * 12
        }
        val method = terms.optString("disbursement_method", "CASH")
            .takeIf { it in listOf("CASH", "MPESA", "AIRTEL_MONEY", "TIGO_PESA", "HALOPESA", "OTHER") }
            ?: "CASH"

        database.loanDao().insert(
            LoanEntity(
                customerId = customer.id,
                principalMinor = principal,
                monthlyInterestBasisPoints = interestBps,
                issuedAt = issuedAt,
                termMonths = months,
                notes = terms.optString("notes"),
                termValue = termValue,
                termUnit = termUnit,
                dueAt = dueAt,
                disbursementMethod = method,
                acceptanceStatus = localStatus,
                customerAcceptedAt = respondedAt,
                customerResponseNote = offer.optString("customer_response_note"),
                serviceProviderPhone = terms.optString("service_provider_phone"),
                cloudLoanId = cloudId
            )
        )
    }
}

private fun parseCloudTimestamp(value: String): Long? =
    value.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
