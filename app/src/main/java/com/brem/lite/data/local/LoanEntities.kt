package com.brem.lite.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "customers", indices = [Index(value = ["phone"], unique = true)])
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val phone: String,
    // Sensitive identity data: keep out of customer-facing screens and logs.
    @ColumnInfo(defaultValue = "''") val nidaNumber: String = "",
    @ColumnInfo(defaultValue = "''") val cloudCustomerId: String = "",
    @ColumnInfo(defaultValue = "''") val customerCode: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = true
)

@Entity(tableName = "loans", foreignKeys = [ForeignKey(
    entity = CustomerEntity::class, parentColumns = ["id"], childColumns = ["customerId"],
    onDelete = ForeignKey.RESTRICT
)], indices = [Index("customerId"), Index("acceptanceStatus"), Index("cloudLoanId")])
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val principalMinor: Long,
    val monthlyInterestBasisPoints: Int,
    val issuedAt: Long,
    val termMonths: Int,
    val notes: String = "",
    val isClosed: Boolean = false,
    @ColumnInfo(defaultValue = "1") val termValue: Int = termMonths,
    @ColumnInfo(defaultValue = "'MONTHS'") val termUnit: String = "MONTHS",
    val dueAt: Long? = null,
    @ColumnInfo(defaultValue = "'CASH'") val disbursementMethod: String = "CASH",
    @ColumnInfo(defaultValue = "'PENDING_CUSTOMER'") val acceptanceStatus: String = "PENDING_CUSTOMER",
    val customerAcceptedAt: Long? = null,
    @ColumnInfo(defaultValue = "''") val customerResponseNote: String = "",
    @ColumnInfo(defaultValue = "''") val serviceProviderPhone: String = "",
    @ColumnInfo(defaultValue = "''") val cloudLoanId: String = ""
)

@Entity(tableName = "repayments", foreignKeys = [ForeignKey(
    entity = LoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"],
    onDelete = ForeignKey.RESTRICT
)], indices = [Index("loanId"), Index("paidAt"), Index("status"), Index(value = ["cloudRepaymentId"], unique = true)])
data class RepaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val amountMinor: Long,
    val paidAt: Long,
    val note: String = "",
    val receiptReference: String? = null,
    @ColumnInfo(defaultValue = "'CASH'") val paymentMethod: String = "CASH",
    @ColumnInfo(defaultValue = "'PENDING'") val status: String = "PENDING",
    @ColumnInfo(defaultValue = "0") val submittedAt: Long = System.currentTimeMillis(),
    val evidencePath: String? = null,
    val evidenceMessage: String? = null,
    @ColumnInfo(defaultValue = "''") val reviewerNote: String = "",
    val reviewedAt: Long? = null,
    @ColumnInfo(defaultValue = "NULL") val cloudRepaymentId: String? = null
)

/**
 * Durable outbox for cloud repayment actions. The request ID is the server idempotency key.
 * Payloads contain repayment metadata only; never store passwords or access tokens here.
 */
@Entity(tableName = "repayment_outbox", indices = [Index(value = ["state", "createdAt"])])
data class RepaymentOutboxEntity(
    @PrimaryKey val requestId: String,
    val operation: String,
    val ownerUserId: String,
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val state: String = "PENDING",
    val lastError: String = ""
)
