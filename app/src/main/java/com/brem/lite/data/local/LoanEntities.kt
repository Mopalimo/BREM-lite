package com.brem.lite.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "customers", indices = [Index(value = ["phone"], unique = true)])
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val phone: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = true
)

@Entity(tableName = "loans", foreignKeys = [ForeignKey(
    entity = CustomerEntity::class, parentColumns = ["id"], childColumns = ["customerId"],
    onDelete = ForeignKey.RESTRICT
)], indices = [Index("customerId"), Index("acceptanceStatus")])
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val principalMinor: Long,
    val monthlyInterestBasisPoints: Int,
    val issuedAt: Long,
    val termMonths: Int,
    val notes: String = "",
    val isClosed: Boolean = false,
    // Contract terms. termUnit supports DAYS, WEEKS, MONTHS or YEARS.
    val termValue: Int = termMonths,
    val termUnit: String = "MONTHS",
    val dueAt: Long? = null,
    val disbursementMethod: String = "CASH",
    // PENDING_CUSTOMER, ACCEPTED or DECLINED.
    val acceptanceStatus: String = "PENDING_CUSTOMER",
    val customerAcceptedAt: Long? = null,
    val customerResponseNote: String = ""
)

@Entity(tableName = "repayments", foreignKeys = [ForeignKey(
    entity = LoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"],
    onDelete = ForeignKey.RESTRICT
)], indices = [Index("loanId"), Index("paidAt"), Index("status")])
data class RepaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val amountMinor: Long,
    // Date the customer says they paid; this is not proof of receipt.
    val paidAt: Long,
    val note: String = "",
    val receiptReference: String? = null,
    val paymentMethod: String = "CASH",
    // PENDING, CONFIRMED or DECLINED. Only CONFIRMED repayments reduce the balance.
    val status: String = "PENDING",
    val submittedAt: Long = System.currentTimeMillis(),
    // App-private copied evidence file path, not a public URL.
    val evidencePath: String? = null,
    val evidenceMessage: String? = null,
    val reviewerNote: String = "",
    val reviewedAt: Long? = null
)
