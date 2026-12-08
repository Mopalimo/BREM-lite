package com.brem.lite.data.local

import java.util.Calendar

enum class LoanTermUnit { DAYS, WEEKS, MONTHS, YEARS }
enum class PaymentMethod { CASH, MPESA, AIRTEL_MONEY, TIGO_PESA, HALOPESA, OTHER }

data class LoanOfferInput(
    val customerId: Long,
    val principalMinor: Long,
    val monthlyInterestBasisPoints: Int,
    val termValue: Int,
    val termUnit: LoanTermUnit,
    val disbursementMethod: PaymentMethod,
    val issuedAt: Long = System.currentTimeMillis(),
    val dueAt: Long? = null,
    val notes: String = "",
    val serviceProviderPhone: String = ""
)

/**
 * Local workflow rules for the offline-first app.
 *
 * This records agreements and reports only. It does not send, receive or hold money.
 * The customer identity/session must be authenticated by the app before calling
 * customer-side methods; local DAO checks alone are not an authorization boundary.
 */
class LoanWorkflow(
    private val loanDao: LoanDao,
    private val repaymentDao: RepaymentDao
) {
    suspend fun createLoanOffer(input: LoanOfferInput): Long {
        require(input.customerId > 0) { "Choose a valid customer." }
        require(input.principalMinor > 0) { "Loan amount must be greater than zero." }
        require(input.monthlyInterestBasisPoints >= 0) { "Interest cannot be negative." }
        require(input.termValue in 1..1200) { "Loan duration must be between 1 and 1200 units." }

        val dueAt = input.dueAt ?: calculateDueDate(input.issuedAt, input.termValue, input.termUnit)
        require(dueAt > input.issuedAt) { "Due date must be after the issue date." }
        val months = when (input.termUnit) {
            LoanTermUnit.DAYS -> ((input.termValue + 29) / 30).coerceAtLeast(1)
            LoanTermUnit.WEEKS -> ((input.termValue * 7 + 29) / 30).coerceAtLeast(1)
            LoanTermUnit.MONTHS -> input.termValue
            LoanTermUnit.YEARS -> input.termValue * 12
        }

        return loanDao.insert(
            LoanEntity(
                customerId = input.customerId,
                principalMinor = input.principalMinor,
                monthlyInterestBasisPoints = input.monthlyInterestBasisPoints,
                issuedAt = input.issuedAt,
                termMonths = months,
                notes = input.notes.trim(),
                termValue = input.termValue,
                termUnit = input.termUnit.name,
                dueAt = dueAt,
                disbursementMethod = input.disbursementMethod.name,
                acceptanceStatus = "PENDING_CUSTOMER",
                serviceProviderPhone = input.serviceProviderPhone.trim()
            )
        )
    }

    /**
     * customerId must come from a verified customer session, never from an editable form or URL.
     * The backend/session verifier is not connected yet; this scoped lookup is defense in depth.
     */
    suspend fun acceptLoanOffer(loanId: Long, authenticatedCustomerId: Long, customerNote: String = ""): Boolean {
        require(authenticatedCustomerId > 0) { "A verified customer account is required." }
        val loan = requireNotNull(loanDao.findByIdForCustomer(loanId, authenticatedCustomerId)) { "Loan offer not found for this customer." }
        check(loan.acceptanceStatus == "PENDING_CUSTOMER") { "This loan offer is no longer awaiting a response." }
        return loanDao.acceptLoan(loanId, authenticatedCustomerId, System.currentTimeMillis(), customerNote.trim()) == 1
    }

    suspend fun declineLoanOffer(loanId: Long, authenticatedCustomerId: Long, reason: String): Boolean {
        require(authenticatedCustomerId > 0) { "A verified customer account is required." }
        require(reason.isNotBlank()) { "Please provide a reason for declining." }
        val loan = requireNotNull(loanDao.findByIdForCustomer(loanId, authenticatedCustomerId)) { "Loan offer not found for this customer." }
        check(loan.acceptanceStatus == "PENDING_CUSTOMER") { "This loan offer is no longer awaiting a response." }
        return loanDao.declineLoan(loanId, authenticatedCustomerId, reason.trim()) == 1
    }

    suspend fun submitRepayment(
        loanId: Long,
        authenticatedCustomerId: Long,
        amountMinor: Long,
        customerReportedPaidAt: Long,
        method: PaymentMethod,
        evidencePath: String? = null,
        evidenceMessage: String? = null,
        transactionReference: String? = null,
        note: String = ""
    ): Long {
        require(authenticatedCustomerId > 0) { "A verified customer account is required." }
        require(amountMinor > 0) { "Payment amount must be greater than zero." }
        val loan = requireNotNull(loanDao.findByIdForCustomer(loanId, authenticatedCustomerId)) { "Loan not found for this customer." }
        check(loan.acceptanceStatus == "ACCEPTED") { "The customer must accept the loan before reporting a payment." }

        return repaymentDao.insert(
            RepaymentEntity(
                loanId = loanId,
                amountMinor = amountMinor,
                paidAt = customerReportedPaidAt,
                note = note.trim(),
                receiptReference = transactionReference?.trim()?.takeIf { it.isNotEmpty() },
                paymentMethod = method.name,
                status = "PENDING",
                submittedAt = System.currentTimeMillis(),
                evidencePath = evidencePath,
                evidenceMessage = evidenceMessage?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
    }

    suspend fun confirmRepayment(repaymentId: Long, reviewerNote: String = ""): Boolean {
        val repayment = requireNotNull(repaymentDao.findById(repaymentId)) { "Payment report not found." }
        check(repayment.status == "PENDING") { "This payment report has already been reviewed." }
        return repaymentDao.confirm(repaymentId, System.currentTimeMillis(), reviewerNote.trim()) == 1
    }

    suspend fun declineRepayment(repaymentId: Long, reason: String): Boolean {
        require(reason.isNotBlank()) { "A reason is required when declining a payment report." }
        val repayment = requireNotNull(repaymentDao.findById(repaymentId)) { "Payment report not found." }
        check(repayment.status == "PENDING") { "This payment report has already been reviewed." }
        return repaymentDao.decline(repaymentId, System.currentTimeMillis(), reason.trim()) == 1
    }

    private fun calculateDueDate(startAt: Long, value: Int, unit: LoanTermUnit): Long {
        val calendar = Calendar.getInstance().apply { timeInMillis = startAt }
        when (unit) {
            LoanTermUnit.DAYS -> calendar.add(Calendar.DAY_OF_YEAR, value)
            LoanTermUnit.WEEKS -> calendar.add(Calendar.WEEK_OF_YEAR, value)
            LoanTermUnit.MONTHS -> calendar.add(Calendar.MONTH, value)
            LoanTermUnit.YEARS -> calendar.add(Calendar.YEAR, value)
        }
        return calendar.timeInMillis
    }
}
