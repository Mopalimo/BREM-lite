package com.brem.lite.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE isActive = 1 ORDER BY fullName COLLATE NOCASE")
    fun observeActiveCustomers(): Flow<List<CustomerEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long
    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    suspend fun findById(customerId: Long): CustomerEntity?
}

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans ORDER BY issuedAt DESC")
    fun observeLoans(): Flow<List<LoanEntity>>
    @Query("SELECT * FROM loans WHERE customerId = :customerId ORDER BY issuedAt DESC")
    fun observeLoansForCustomer(customerId: Long): Flow<List<LoanEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(loan: LoanEntity): Long
}

@Dao
interface RepaymentDao {
    @Query("SELECT * FROM repayments WHERE loanId = :loanId ORDER BY paidAt DESC")
    fun observeForLoan(loanId: Long): Flow<List<RepaymentEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(repayment: RepaymentEntity): Long
}

@Database(entities = [CustomerEntity::class, LoanEntity::class, RepaymentEntity::class], version = 1, exportSchema = true)
abstract class BremDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun loanDao(): LoanDao
    abstract fun repaymentDao(): RepaymentDao
}
