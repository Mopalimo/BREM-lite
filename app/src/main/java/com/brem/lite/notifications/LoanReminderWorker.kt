package com.brem.lite.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.brem.lite.MainActivity
import com.brem.lite.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

object LoanReminderScheduler {
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun schedule(
        context: Context,
        audience: String,
        loanId: String,
        customerName: String,
        customerCode: String,
        dueAt: Long
    ) {
        if (dueAt <= System.currentTimeMillis()) return
        val prefs = context.applicationContext.getSharedPreferences("brem_lite_preferences", Context.MODE_PRIVATE)
        if (prefs.getBoolean(sentKey(audience, loanId, dueAt), false)) return
        val reminderAt = dueAt - 3L * DAY_MS
        val delay = (reminderAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val uniqueName = uniqueName(audience, loanId, dueAt)
        val input = Data.Builder()
            .putString(LoanReminderWorker.KEY_AUDIENCE, audience)
            .putString(LoanReminderWorker.KEY_LOAN_ID, loanId)
            .putString(LoanReminderWorker.KEY_CUSTOMER_NAME, customerName)
            .putString(LoanReminderWorker.KEY_CUSTOMER_CODE, customerCode)
            .putLong(LoanReminderWorker.KEY_DUE_AT, dueAt)
            .build()
        val request = OneTimeWorkRequestBuilder<LoanReminderWorker>()
            .setInputData(input)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context, audience: String, loanId: String, dueAt: Long) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(uniqueName(audience, loanId, dueAt))
    }

    private fun uniqueName(audience: String, loanId: String, dueAt: Long) =
        "brem-loan-reminder-$audience-$loanId-$dueAt"

    fun sentKey(audience: String, loanId: String, dueAt: Long) =
        "brem-reminder-sent-$audience-$loanId-$dueAt"
}

class LoanReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val audience = inputData.getString(KEY_AUDIENCE) ?: return Result.failure()
        val loanId = inputData.getString(KEY_LOAN_ID) ?: return Result.failure()
        val customerName = inputData.getString(KEY_CUSTOMER_NAME).orEmpty()
        val customerCode = inputData.getString(KEY_CUSTOMER_CODE).orEmpty()
        val dueAt = inputData.getLong(KEY_DUE_AT, 0L)
        if (dueAt <= System.currentTimeMillis()) return Result.success()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val prefs = applicationContext.getSharedPreferences("brem_lite_preferences", Context.MODE_PRIVATE)
        val sw = prefs.getString("app_lang", "sw") != "en"
        val dateLocale = if (sw) Locale("sw", "TZ") else Locale.UK
        val dueDate = DateFormat.getDateInstance(DateFormat.MEDIUM, dateLocale).format(Date(dueAt))
        val daysLeft = ceil((dueAt - System.currentTimeMillis()).toDouble() / DAY_MS).toInt().coerceAtLeast(1)
        val customerId = if (customerCode.isBlank()) "" else " (ID: $customerCode)"
        val title: String
        val message: String
        if (audience == "customer") {
            title = if (sw) "Kikumbusho cha marejesho" else "Loan repayment reminder"
            message = if (sw) {
                "Ndg. $customerName$customerId, unatakiwa kulipa mkopo wako kabla ya tarehe $dueDate."
            } else {
                "Dear $customerName$customerId, your loan repayment is due by $dueDate."
            }
        } else {
            title = if (sw) "Kikumbusho cha mkopo" else "Loan due reminder"
            message = if (sw) {
                "Mteja $customerName$customerId amebakiza siku $daysLeft kuwasilisha marejesho ya mkopo."
            } else {
                "Customer $customerName$customerId has $daysLeft day(s) left to repay the loan."
            }
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, if (sw) "Vikumbusho vya mikopo" else "Loan reminders", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val openApp = PendingIntent.getActivity(
            applicationContext,
            loanId.hashCode(),
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        return try {
            NotificationManagerCompat.from(applicationContext).notify(loanId.hashCode(), notification)
            prefs.edit().putBoolean(LoanReminderScheduler.sentKey(audience, loanId, dueAt), true).apply()
            Result.success()
        } catch (_: SecurityException) {
            Result.success()
        }
    }

    companion object {
        const val KEY_AUDIENCE = "audience"
        const val KEY_LOAN_ID = "loan_id"
        const val KEY_CUSTOMER_NAME = "customer_name"
        const val KEY_CUSTOMER_CODE = "customer_code"
        const val KEY_DUE_AT = "due_at"
        private const val CHANNEL_ID = "brem_loan_reminders"
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
