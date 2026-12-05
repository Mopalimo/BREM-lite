package com.mopalimo.bremlite.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey val id: String,
    val customerCode: String,
    val fullName: String,
    val phone: String,
    val nida: String,
    val createdAt: Long
)

@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val principal: Long,
    val monthlyRate: Double,
    val durationMonths: Int,
    val totalInterest: Long,
    val totalPayable: Long,
    val totalPaid: Long = 0,
    val servicePhone: String,
    val createdAt: Long,
    val status: String = "PENDING_CUSTOMER_CONFIRMATION"
)

@Entity(tableName = "repayments")
data class RepaymentEntity(
    @PrimaryKey val id: String,
    val loanId: String,
    val amount: Long,
    val method: String,
    val note: String,
    val paidAt: Long
)

@Dao
interface BremDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addCustomer(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addLoan(loan: LoanEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addRepayment(repayment: RepaymentEntity)

    @Query("SELECT * FROM customers ORDER BY createdAt DESC")
    suspend fun customers(): List<CustomerEntity>

    @Query("SELECT * FROM loans ORDER BY createdAt DESC")
    suspend fun loans(): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE customerId = :customerId ORDER BY createdAt DESC")
    suspend fun loansForCustomer(customerId: String): List<LoanEntity>

    @Query("SELECT * FROM repayments WHERE loanId = :loanId ORDER BY paidAt DESC")
    suspend fun repaymentsForLoan(loanId: String): List<RepaymentEntity>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun customer(id: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE nida = :nida LIMIT 1")
    suspend fun customerByNida(nida: String): CustomerEntity?

    @Query("SELECT * FROM loans WHERE id = :id LIMIT 1")
    suspend fun loan(id: String): LoanEntity?

    @Query("UPDATE loans SET totalPaid = totalPaid + :amount, status = CASE WHEN totalPaid + :amount >= totalPayable THEN 'PAID' ELSE 'ACTIVE' END WHERE id = :loanId AND status IN ('ACTIVE', 'DISBURSED') AND totalPaid + :amount <= totalPayable")
    suspend fun applyRepayment(loanId: String, amount: Long): Int

    @Transaction
    suspend fun recordRepayment(repayment: RepaymentEntity): Boolean {
        val updated = applyRepayment(repayment.loanId, repayment.amount)
        if (updated != 1) return false
        addRepayment(repayment)
        return true
    }
}

@Database(entities = [CustomerEntity::class, LoanEntity::class, RepaymentEntity::class], version = 1, exportSchema = false)
abstract class BremDatabase : RoomDatabase() {
    abstract fun dao(): BremDao

    companion object {
        @Volatile private var INSTANCE: BremDatabase? = null
        fun get(context: Context): BremDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, BremDatabase::class.java, "brem_lite.db")
                .build().also { INSTANCE = it }
        }
    }
}
