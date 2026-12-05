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
)], indices = [Index("customerId")])
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val principalMinor: Long,
    val monthlyInterestBasisPoints: Int,
    val issuedAt: Long,
    val termMonths: Int,
    val notes: String = "",
    val isClosed: Boolean = false
)

@Entity(tableName = "repayments", foreignKeys = [ForeignKey(
    entity = LoanEntity::class, parentColumns = ["id"], childColumns = ["loanId"],
    onDelete = ForeignKey.RESTRICT
)], indices = [Index("loanId"), Index("paidAt")])
data class RepaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val amountMinor: Long,
    val paidAt: Long,
    val note: String = "",
    val receiptReference: String? = null
)
