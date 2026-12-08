package com.brem.lite.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE isActive = 1 ORDER BY fullName COLLATE NOCASE")
    fun observeActiveCustomers(): Flow<List<CustomerEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long
    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    suspend fun findById(customerId: Long): CustomerEntity?
    @Query("SELECT * FROM customers WHERE phone = :phone LIMIT 1")
    suspend fun findByPhone(phone: String): CustomerEntity?
    @Query("SELECT * FROM customers WHERE cloudCustomerId = :cloudId LIMIT 1")
    suspend fun findByCloudCustomerId(cloudId: String): CustomerEntity?
    @Query("UPDATE customers SET cloudCustomerId = :cloudId, customerCode = :code WHERE id = :customerId")
    suspend fun updateCloudDetails(customerId: Long, cloudId: String, code: String): Int
    @Query("""
        UPDATE customers SET fullName = :fullName, phone = :phone, cloudCustomerId = :cloudId,
        customerCode = :code, isActive = 1 WHERE id = :customerId
    """)
    suspend fun updateCloudCustomer(customerId: Long, fullName: String, phone: String, cloudId: String, code: String): Int
}

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans ORDER BY issuedAt DESC")
    fun observeLoans(): Flow<List<LoanEntity>>
    @Query("SELECT * FROM loans WHERE customerId = :customerId ORDER BY issuedAt DESC")
    fun observeLoansForCustomer(customerId: Long): Flow<List<LoanEntity>>
    @Query("SELECT * FROM loans WHERE acceptanceStatus = 'PENDING_CUSTOMER' ORDER BY issuedAt ASC")
    fun observeLoansAwaitingCustomerAcceptance(): Flow<List<LoanEntity>>
    @Query("SELECT * FROM loans WHERE id = :loanId LIMIT 1")
    suspend fun findById(loanId: Long): LoanEntity?
    @Query("SELECT * FROM loans WHERE id = :loanId AND customerId = :customerId LIMIT 1")
    suspend fun findByIdForCustomer(loanId: Long, customerId: Long): LoanEntity?
    @Query("SELECT * FROM loans WHERE cloudLoanId = :cloudId LIMIT 1")
    suspend fun findByCloudLoanId(cloudId: String): LoanEntity?
    @Query("UPDATE loans SET cloudLoanId = :cloudId WHERE id = :loanId")
    suspend fun updateCloudLoanId(loanId: Long, cloudId: String): Int
    @Query("""
        UPDATE loans SET acceptanceStatus = :status, customerAcceptedAt = :respondedAt,
        customerResponseNote = :note
        WHERE cloudLoanId = :cloudId AND acceptanceStatus = 'PENDING_CUSTOMER'
    """)
    suspend fun syncCloudResponse(cloudId: String, status: String, respondedAt: Long?, note: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(loan: LoanEntity): Long
    @Query("""
        UPDATE loans SET acceptanceStatus = 'ACCEPTED', customerAcceptedAt = :acceptedAt,
        customerResponseNote = :note
        WHERE id = :loanId AND customerId = :customerId AND acceptanceStatus = 'PENDING_CUSTOMER'
    """)
    suspend fun acceptLoan(loanId: Long, customerId: Long, acceptedAt: Long, note: String = ""): Int
    @Query("""
        UPDATE loans SET acceptanceStatus = 'DECLINED', customerResponseNote = :reason
        WHERE id = :loanId AND customerId = :customerId AND acceptanceStatus = 'PENDING_CUSTOMER'
    """)
    suspend fun declineLoan(loanId: Long, customerId: Long, reason: String): Int
}

@Dao
interface RepaymentDao {
    @Query("SELECT * FROM repayments ORDER BY paidAt DESC")
    fun observeAllRepayments(): Flow<List<RepaymentEntity>>
    @Query("SELECT * FROM repayments WHERE loanId = :loanId ORDER BY submittedAt DESC")
    fun observeForLoan(loanId: Long): Flow<List<RepaymentEntity>>
    @Query("SELECT * FROM repayments WHERE status = 'PENDING' ORDER BY submittedAt ASC")
    fun observePendingVerifications(): Flow<List<RepaymentEntity>>
    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM repayments WHERE loanId = :loanId AND status = 'CONFIRMED'")
    fun observeConfirmedTotal(loanId: Long): Flow<Long>
    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM repayments WHERE loanId = :loanId AND status = 'CONFIRMED'")
    suspend fun confirmedTotal(loanId: Long): Long
    @Query("SELECT * FROM repayments WHERE id = :repaymentId LIMIT 1")
    suspend fun findById(repaymentId: Long): RepaymentEntity?
    @Query("SELECT * FROM repayments WHERE cloudRepaymentId = :cloudId LIMIT 1")
    suspend fun findByCloudRepaymentId(cloudId: String): RepaymentEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCloudRepayment(repayment: RepaymentEntity): Long
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(repayment: RepaymentEntity): Long
    @Query("""
        UPDATE repayments SET status = 'CONFIRMED', reviewerNote = :note, reviewedAt = :reviewedAt
        WHERE id = :repaymentId AND status = 'PENDING'
    """)
    suspend fun confirm(repaymentId: Long, reviewedAt: Long, note: String = ""): Int
    @Query("""
        UPDATE repayments SET status = 'DECLINED', reviewerNote = :reason, reviewedAt = :reviewedAt
        WHERE id = :repaymentId AND status = 'PENDING'
    """)
    suspend fun decline(repaymentId: Long, reviewedAt: Long, reason: String): Int
}

@Dao
interface RepaymentOutboxDao {
    @Query("SELECT * FROM repayment_outbox WHERE state = 'PENDING' AND ownerUserId = :ownerUserId ORDER BY createdAt ASC")
    suspend fun pendingForOwner(ownerUserId: String): List<RepaymentOutboxEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(item: RepaymentOutboxEntity): Long

    @Query("UPDATE repayment_outbox SET state = 'SYNCED', lastError = '' WHERE requestId = :requestId AND state = 'PENDING'")
    suspend fun markSynced(requestId: String): Int

    @Query("UPDATE repayment_outbox SET attempts = :attempts, lastError = :error, state = :state WHERE requestId = :requestId")
    suspend fun recordAttempt(requestId: String, attempts: Int, error: String, state: String): Int
}

@Database(
    entities = [CustomerEntity::class, LoanEntity::class, RepaymentEntity::class, RepaymentOutboxEntity::class],
    version = 7,
    exportSchema = true
)
abstract class BremDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun loanDao(): LoanDao
    abstract fun repaymentDao(): RepaymentDao
    abstract fun repaymentOutboxDao(): RepaymentOutboxDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE loans ADD COLUMN termValue INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE loans ADD COLUMN termUnit TEXT NOT NULL DEFAULT 'MONTHS'")
                db.execSQL("ALTER TABLE loans ADD COLUMN dueAt INTEGER")
                db.execSQL("ALTER TABLE loans ADD COLUMN disbursementMethod TEXT NOT NULL DEFAULT 'CASH'")
                db.execSQL("ALTER TABLE loans ADD COLUMN acceptanceStatus TEXT NOT NULL DEFAULT 'PENDING_CUSTOMER'")
                db.execSQL("ALTER TABLE loans ADD COLUMN customerAcceptedAt INTEGER")
                db.execSQL("ALTER TABLE loans ADD COLUMN customerResponseNote TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE loans SET termValue = termMonths")
                db.execSQL("UPDATE loans SET acceptanceStatus = 'ACCEPTED'")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_loans_acceptanceStatus ON loans(acceptanceStatus)")
                db.execSQL("ALTER TABLE repayments ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'CASH'")
                db.execSQL("ALTER TABLE repayments ADD COLUMN status TEXT NOT NULL DEFAULT 'PENDING'")
                db.execSQL("ALTER TABLE repayments ADD COLUMN submittedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE repayments ADD COLUMN evidencePath TEXT")
                db.execSQL("ALTER TABLE repayments ADD COLUMN evidenceMessage TEXT")
                db.execSQL("ALTER TABLE repayments ADD COLUMN reviewerNote TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE repayments ADD COLUMN reviewedAt INTEGER")
                db.execSQL("UPDATE repayments SET status = 'CONFIRMED'")
                db.execSQL("UPDATE repayments SET submittedAt = paidAt WHERE submittedAt = 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_repayments_status ON repayments(status)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN nidaNumber TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE loans ADD COLUMN serviceProviderPhone TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN cloudCustomerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customers ADD COLUMN customerCode TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE loans ADD COLUMN cloudLoanId TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_loans_cloudLoanId ON loans(cloudLoanId)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE repayments ADD COLUMN cloudRepaymentId TEXT DEFAULT NULL")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_repayments_cloudRepaymentId ON repayments(cloudRepaymentId)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS repayment_outbox (
                        requestId TEXT NOT NULL,
                        operation TEXT NOT NULL,
                        ownerUserId TEXT NOT NULL,
                        payloadJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        attempts INTEGER NOT NULL,
                        state TEXT NOT NULL,
                        lastError TEXT NOT NULL,
                        PRIMARY KEY(requestId)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_repayment_outbox_state_createdAt ON repayment_outbox(state, createdAt)")
            }
        }
    }
}