package com.brem.lite

import android.os.Bundle
import android.content.Intent
import com.brem.lite.data.cloud.BremCloudClient
import com.brem.lite.data.cloud.RepaymentOutboxScheduler
import com.brem.lite.data.local.LoanInterestCalculator
import com.brem.lite.data.local.LoanTermUnit
import com.brem.lite.notifications.LoanReminderScheduler
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.room.withTransaction
import kotlinx.coroutines.flow.flowOf
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

private val LocalBremDark = compositionLocalOf { false }
private val Navy: Color @Composable get() = if (LocalBremDark.current) Color(0xFFE7EEF7) else Color(0xFF10243A)
private val Emerald: Color @Composable get() = if (LocalBremDark.current) Color(0xFF52D6A5) else Color(0xFF159B70)
private val Canvas: Color @Composable get() = if (LocalBremDark.current) Color(0xFF0B1420) else Color(0xFFF4F6F8)
private val Muted: Color @Composable get() = if (LocalBremDark.current) Color(0xFFA6B4C5) else Color(0xFF687789)
private val Amber: Color @Composable get() = if (LocalBremDark.current) Color(0xFFF0C36D) else Color(0xFFB7791F)
private val CardSurface: Color @Composable get() = if (LocalBremDark.current) Color(0xFF142235) else Color.White
private val NoticeSurface: Color @Composable get() = if (LocalBremDark.current) Color(0xFF17372F) else Color(0xFFEAF5F0)

class MainActivity : AppCompatActivity() {
    private var darkMode by mutableStateOf(false)
    private var pendingInviteToken by mutableStateOf<String?>(null)
    private var pendingGoogleCallback by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recover any durable repayment actions left pending before the app was closed.
        RepaymentOutboxScheduler.enqueue(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
        pendingInviteToken = extractInviteToken(intent)
        pendingGoogleCallback = extractGoogleCallback(intent)
        val preferences = getSharedPreferences("brem_lite_preferences", MODE_PRIVATE)
        darkMode = preferences.getBoolean("dark_mode", false)
        setContent {
            val useDark = darkMode
            val colors = if (useDark) darkColorScheme(
                primary = Color(0xFF52D6A5),
                onPrimary = Color(0xFF08251B),
                background = Color(0xFF0B1420),
                surface = Color(0xFF142235),
                onSurface = Color(0xFFE7EEF7),
                onBackground = Color(0xFFE7EEF7)
            ) else lightColorScheme(
                primary = Color(0xFF159B70),
                onPrimary = CardSurface,
                background = Color(0xFFF4F6F8),
                surface = CardSurface,
                onSurface = Color(0xFF10243A),
                onBackground = Color(0xFF10243A)
            )
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalBremDark provides useDark) {
                    Surface(Modifier.fillMaxSize(), color = Canvas) {
                        val cloudClient = remember { BremCloudClient(applicationContext) }
                        BremCloudRoot(
                            database = (application as BremLiteApplication).database,
                            client = cloudClient,
                            inviteToken = pendingInviteToken,
                            onInviteConsumed = { pendingInviteToken = null },
                            googleCallback = pendingGoogleCallback,
                            onGoogleCallbackConsumed = { pendingGoogleCallback = null },
                            onGoogleSignIn = {
                                runCatching {
                                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(cloudClient.googleOAuthUrl())))
                                }.onFailure {
                                    android.widget.Toast.makeText(this@MainActivity, "Imeshindikana kufungua Google login.", android.widget.Toast.LENGTH_LONG).show()
                                }
                            },
                            darkMode = useDark,
                            onToggleDarkMode = {
                                val next = !darkMode
                                darkMode = next
                                preferences.edit().putBoolean("dark_mode", next).apply()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingInviteToken = extractInviteToken(intent)
        pendingGoogleCallback = extractGoogleCallback(intent)
    }

    private fun extractGoogleCallback(intent: Intent?): String? {
        val uri = intent?.data ?: return null
        return uri.toString().takeIf { uri.scheme == "brem-lite" && uri.host == "auth" && uri.path == "/callback" }
    }

    private fun extractInviteToken(intent: Intent?): String? {
        val uri = intent?.data ?: return null
        if (uri.scheme != "brem-lite" || uri.host != "invite") return null
        return uri.getQueryParameter("token")?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
    }
}

private enum class LenderPage { HOME, NEW_LOAN, RECORD_PAYMENT, PAYMENT_REVIEW, CLOUD_REPAYMENTS }
private enum class CustomerPage { HOME, LOAN_OFFER, REPORT_PAYMENT }

@Composable
fun BremLiteStartScreen(
    database: com.brem.lite.data.local.BremDatabase,
    darkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    cloudClient: BremCloudClient? = null,
    onSignOut: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var language by rememberSaveable { mutableStateOf(context.getSharedPreferences("brem_lite_preferences", android.content.Context.MODE_PRIVATE).getString("app_lang", "sw") ?: "sw") }
    var lenderPage by rememberSaveable { mutableStateOf(LenderPage.HOME.name) }
    var customerPage by rememberSaveable { mutableStateOf(CustomerPage.HOME.name) }
    var customerName by rememberSaveable { mutableStateOf("") }
    var previewNotice by rememberSaveable { mutableStateOf("") }
    val sw = language == "sw"

    Column(Modifier.fillMaxSize().background(if (lenderPage == LenderPage.HOME.name && customerPage == CustomerPage.HOME.name) Color(0xFF0A0F1C) else Color(0xFFE9EDF2))) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF070F25)).padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.brem_logo),
                    contentDescription = if (sw) "Nembo ya BREM Lite" else "BREM Lite logo",
                    modifier = Modifier.width(112.dp).height(76.dp),
                    contentScale = ContentScale.Fit
                )
                Column {
                    Text("BREM LITE", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (sw) "Usimamizi wa mikopo" else "Loan management", color = Color(0xFFA8B5D0), fontSize = 12.sp)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    language = if (sw) "en" else "sw"
                    context.getSharedPreferences("brem_lite_preferences", android.content.Context.MODE_PRIVATE)
                        .edit().putString("app_lang", language).apply()
                }) {
                    Text(if (sw) "EN" else "SW", color = Color(0xFFD4AF37), fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onToggleDarkMode) {
                    Text(
                        if (darkMode) (if (sw) "MWANGA" else "LIGHT") else (if (sw) "GIZA" else "DARK"),
                        color = Emerald,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    Modifier.size(44.dp)
                        .background(Color(0xFF15336F), CircleShape)
                        .border(1.5.dp, Color(0xFFD4AF37), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AdminPanelSettings, contentDescription = if (sw) "Ikoni ya msimamizi" else "Administrator icon", tint = Color(0xFFD4AF37), modifier = Modifier.size(25.dp))
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 48.dp)) {
            Text(if (sw) "Dashibodi ya mtoa huduma" else "Service provider dashboard", color = if (lenderPage == LenderPage.HOME.name) Color(0xFFF1F5F9) else Navy, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(if (sw) "Simamia wateja, makubaliano na marejesho." else "Manage service agreements and repayments.", color = if (lenderPage == LenderPage.HOME.name) Color(0xFF94A3B8) else Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            LenderNavigation(sw, lenderPage) { lenderPage = it; previewNotice = "" }
            Spacer(Modifier.height(14.dp))
            when (LenderPage.valueOf(lenderPage)) {
                LenderPage.HOME -> LenderHome(sw, database, cloudClient) { page -> lenderPage = page; previewNotice = "" }
                LenderPage.NEW_LOAN -> NewLoanPreview(sw, database, cloudClient) { previewNotice = it }
                LenderPage.RECORD_PAYMENT -> if (cloudClient != null) BremCloudLenderRepaymentPanel(cloudClient)
                    else RecordPaymentScreen(sw, database) { previewNotice = it }
                LenderPage.PAYMENT_REVIEW -> if (cloudClient != null) BremCloudLenderRepaymentPanel(cloudClient)
                    else PaymentReviewPreview(sw, database) { previewNotice = it }
                LenderPage.CLOUD_REPAYMENTS -> BremCloudLenderRepaymentPanel(cloudClient)
            }
            if (previewNotice.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                NoticeCard(previewNotice)
            }
            Spacer(Modifier.height(20.dp))
            Text(context.getString(R.string.dashboard_privacy_footer), color = Color(0xFF64748B), fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp)
            if (onSignOut != null) {
                TextButton(onClick = onSignOut, modifier = Modifier.heightIn(min = 48.dp)) { Text(context.getString(if (sw) R.string.dashboard_sign_out_sw else R.string.dashboard_sign_out_en), color = Color(0xFFF87171), fontSize = 14.sp) }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun LenderNavigation(sw: Boolean, selected: String, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NavChip(if (sw) "Muhtasari" else "Overview", selected == LenderPage.HOME.name, Modifier.widthIn(min = 88.dp)) { onSelect(LenderPage.HOME.name) }
        NavChip(if (sw) "Mkopo mpya" else "New loan", selected == LenderPage.NEW_LOAN.name, Modifier.widthIn(min = 88.dp)) { onSelect(LenderPage.NEW_LOAN.name) }
        NavChip(if (sw) "Rekodi malipo" else "Record payment", selected == LenderPage.RECORD_PAYMENT.name, Modifier.widthIn(min = 112.dp)) { onSelect(LenderPage.RECORD_PAYMENT.name) }
        NavChip(if (sw) "Hakiki" else "Review", selected == LenderPage.PAYMENT_REVIEW.name, Modifier.widthIn(min = 88.dp)) { onSelect(LenderPage.PAYMENT_REVIEW.name) }
        NavChip(context.getString(if (sw) R.string.dashboard_cloud_sync_sw else R.string.dashboard_cloud_sync_en), selected == LenderPage.CLOUD_REPAYMENTS.name, Modifier.widthIn(min = 104.dp)) { onSelect(LenderPage.CLOUD_REPAYMENTS.name) }
    }
}

@Composable
private fun CustomerNavigation(sw: Boolean, selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        NavChip(if (sw) "Nyumbani" else "Home", selected == CustomerPage.HOME.name, Modifier.weight(1f)) { onSelect(CustomerPage.HOME.name) }
        NavChip(if (sw) "Ofa ya mkopo" else "Loan offer", selected == CustomerPage.LOAN_OFFER.name, Modifier.weight(1f)) { onSelect(CustomerPage.LOAN_OFFER.name) }
        NavChip(if (sw) "Ripoti malipo" else "Report payment", selected == CustomerPage.REPORT_PAYMENT.name, Modifier.weight(1f)) { onSelect(CustomerPage.REPORT_PAYMENT.name) }
    }
}

@Composable
private fun LenderHome(
    sw: Boolean,
    database: com.brem.lite.data.local.BremDatabase,
    cloudClient: BremCloudClient?,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val loans by database.loanDao().observeLoans().collectAsState(initial = emptyList())
    val customers by database.customerDao().observeActiveCustomers().collectAsState(initial = emptyList())
    val pendingPayments by database.repaymentDao().observePendingVerifications().collectAsState(initial = emptyList())
    val allRepayments by database.repaymentDao().observeAllRepayments().collectAsState(initial = emptyList())
    var performancePeriod by rememberSaveable { mutableStateOf(PerformancePeriod.WEEK.name) }
    var showCustomerForm by rememberSaveable { mutableStateOf(false) }
    var confirmedTotals by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    val acceptedLoans = loans.filter { it.acceptanceStatus == "ACCEPTED" && !it.isClosed }
    val activeLoans = acceptedLoans.size
    val waitingOffers = loans.count { it.acceptanceStatus == "PENDING_CUSTOMER" }
    val totalRepayments = acceptedLoans.sumOf { loan -> confirmedTotals[loan.id] ?: 0L }
    val outstanding = acceptedLoans.sumOf { loan ->
        val total = runCatching {
            LoanInterestCalculator.calculate(loan.principalMinor, loan.monthlyInterestBasisPoints,
                loan.termValue, LoanTermUnit.valueOf(loan.termUnit)).totalPayable
        }.getOrDefault(loan.principalMinor)
        (total - (confirmedTotals[loan.id] ?: 0L)).coerceAtLeast(0L)
    }
    val interestTotal = acceptedLoans.sumOf { loan ->
        runCatching {
            (LoanInterestCalculator.calculate(loan.principalMinor, loan.monthlyInterestBasisPoints,
                loan.termValue, LoanTermUnit.valueOf(loan.termUnit)).totalPayable - loan.principalMinor).coerceAtLeast(0L)
        }.getOrDefault(0L)
    }
    val panel = Color(0xFF121A2B)
    val muted = Color(0xFF94A3B8)
    val mainText = Color(0xFFF1F5F9)
    val border = Color(0xFF1F2D47)
    val green = Color(0xFF10B981)
    val gold = Color(0xFFF5B731)
    val amber = Color(0xFFF59E0B)
    fun money(value: Long) = "TSh " + "%,d".format(value)

    LaunchedEffect(loans, customers, pendingPayments) {
        val latestTotals = mutableMapOf<Long, Long>()
        for (loan in loans) {
            latestTotals[loan.id] = database.repaymentDao().confirmedTotal(loan.id)
            val dueAt = loan.dueAt ?: continue
            val customer = customers.firstOrNull { it.id == loan.customerId } ?: continue
            if (loan.acceptanceStatus != "ACCEPTED" || loan.isClosed) {
                LoanReminderScheduler.cancel(context, "lender", loan.id.toString(), dueAt)
                continue
            }
            val totalPayable = runCatching {
                LoanInterestCalculator.calculate(loan.principalMinor, loan.monthlyInterestBasisPoints,
                    loan.termValue, LoanTermUnit.valueOf(loan.termUnit)).totalPayable
            }.getOrDefault(loan.principalMinor)
            val confirmed = database.repaymentDao().confirmedTotal(loan.id)
            if (confirmed >= totalPayable) {
                LoanReminderScheduler.cancel(context, "lender", loan.id.toString(), dueAt)
            } else {
                LoanReminderScheduler.schedule(context, "lender", loan.id.toString(), customer.fullName,
                    customer.customerCode.ifBlank { customer.id.toString() }, dueAt)
            }
        }
        confirmedTotals = latestTotals
    }

    LaunchedEffect(cloudClient) {
        if (cloudClient != null && cloudClient.isConfigured) {
            try {
            // Reconcile lender-owned customers first so every imported offer has a local FK target.
            val cloudCustomers = cloudClient.lenderCustomers()
            for (index in 0 until cloudCustomers.length()) {
                val remote = cloudCustomers.optJSONObject(index) ?: continue
                val cloudId = remote.optString("id")
                val fullName = remote.optString("full_name").trim()
                val phone = remote.optString("phone").trim()
                val code = remote.optString("customer_code").trim()
                if (cloudId.isBlank() || fullName.isBlank() || phone.isBlank()) continue
                val createdAt = remote.optString("created_at").takeIf { it.isNotBlank() }
                    ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                    ?: System.currentTimeMillis()
                val byCloudId = database.customerDao().findByCloudCustomerId(cloudId)
                if (byCloudId != null) {
                    database.customerDao().updateCloudCustomer(byCloudId.id, fullName, phone, cloudId, code)
                } else {
                    val byPhone = database.customerDao().findByPhone(phone)
                    if (byPhone != null) {
                        // Attach an existing local customer only if it is not linked to another cloud identity.
                        if (byPhone.cloudCustomerId.isBlank() || byPhone.cloudCustomerId == cloudId) {
                            database.customerDao().updateCloudCustomer(byPhone.id, fullName, phone, cloudId, code)
                        }
                    } else {
                        database.customerDao().insert(
                            com.brem.lite.data.local.CustomerEntity(
                                fullName = fullName, phone = phone, cloudCustomerId = cloudId,
                                customerCode = code, createdAt = createdAt
                            )
                        )
                    }
                }
            }

            // Import offers created on another lender device and reconcile customer decisions.
            val cloudOffers = cloudClient.lenderLoanOffers()
            for (index in 0 until cloudOffers.length()) {
                val offer = cloudOffers.optJSONObject(index) ?: continue
                val cloudId = offer.optString("id")
                val status = offer.optString("status")
                val cloudCustomerId = offer.optString("customer_id")
                if (cloudId.isBlank() || cloudCustomerId.isBlank() ||
                    status !in listOf("PENDING_CUSTOMER", "ACCEPTED", "DECLINED")) continue
                val customer = database.customerDao().findByCloudCustomerId(cloudCustomerId) ?: continue
                val respondedAt = offer.optString("responded_at").takeIf { it.isNotBlank() }
                    ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                val existingLoan = database.loanDao().findByCloudLoanId(cloudId)
                if (existingLoan != null) {
                    if (status != "PENDING_CUSTOMER") {
                        database.loanDao().syncCloudResponse(cloudId, status, respondedAt,
                            offer.optString("customer_response_note"))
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
                val issuedAt = terms.optString("issued_at").takeIf { it.isNotBlank() }
                    ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: continue
                val dueAt = terms.optString("due_at").takeIf { it.isNotBlank() }
                    ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: continue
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
                    com.brem.lite.data.local.LoanEntity(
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
                        acceptanceStatus = status,
                        customerAcceptedAt = respondedAt,
                        customerResponseNote = offer.optString("customer_response_note"),
                        serviceProviderPhone = terms.optString("service_provider_phone"),
                        cloudLoanId = cloudId
                    )
                )
            }
            } catch (error: Exception) {
                android.util.Log.w("BremCloudSync", "Cloud-to-local sync did not complete.", error)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF14244B), Color(0xFF0E1A36))), RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2B416B))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (sw) "Salio la kukusanya" else "Outstanding collection", color = Color(0xFFE2E8F0), fontSize = 14.sp)
                Text(money(outstanding), color = if (outstanding == 0L) Color(0xFF64748B) else Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                HorizontalDivider(color = Color(0xFF38517D))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (sw) "Mikopo hai: $activeLoans" else "Active loans: $activeLoans", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                    Text(if (sw) "Ofa: $waitingOffers" else "Offers: $waitingOffers", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                }
            }
        }

        Text(if (sw) "Muhtasari" else "Overview", color = mainText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val kpis = listOf(
                Triple(if (sw) "Madeni yaliyobaki" else "Outstanding debt", money(outstanding), 0),
                Triple(if (sw) "Marejesho" else "Repayments", money(totalRepayments), 1),
                Triple(if (sw) "Riba ya mikopo" else "Loan interest", money(interestTotal), 2),
                Triple(if (sw) "Wateja" else "Customers", customers.size.toString(), 3)
            )
            kpis.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { item ->
                        val iconTint = when (item.third) { 0 -> amber; 1 -> green; 2 -> gold; else -> Color(0xFF60A5FA) }
                        Card(Modifier.weight(1f), shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = panel),
                            border = androidx.compose.foundation.BorderStroke(1.dp, border)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = when (item.third) {
                                        0 -> Icons.Filled.AccountBalanceWallet
                                        1 -> Icons.Filled.ArrowDownward
                                        2 -> Icons.Filled.TrendingUp
                                        else -> Icons.Filled.Person
                                    },
                                    contentDescription = item.first,
                                    tint = iconTint,
                                    modifier = Modifier.size(24.dp)
                                )
                                Text(item.first, color = muted, fontSize = 12.sp, maxLines = 2)
                                val isZero = when (item.third) {
                                    0 -> outstanding == 0L
                                    1 -> totalRepayments == 0L
                                    2 -> interestTotal == 0L
                                    else -> customers.isEmpty()
                                }
                                Text(item.second, color = if (isZero) Color(0xFF64748B) else mainText,
                                    fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                            }
                        }
                    }
                }
            }
        }

        PerformanceGraphCard(
            sw = sw,
            selectedPeriod = performancePeriod,
            points = remember(loans, allRepayments, performancePeriod, sw) {
                buildPerformancePoints(
                    loans.filter { it.acceptanceStatus == "ACCEPTED" },
                    allRepayments,
                    PerformancePeriod.valueOf(performancePeriod),
                    sw
                )
            },
            onPeriodChange = { performancePeriod = it.name }
        )

        Text(if (sw) "Huduma za Haraka" else "Quick actions", color = mainText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple(if (sw) "Toa Mkopo" else "Issue loan", Icons.Filled.Payments, LenderPage.NEW_LOAN.name),
                Triple(if (sw) "Pokea Malipo" else "Payments", Icons.Filled.ArrowDownward, LenderPage.RECORD_PAYMENT.name),
                Triple(if (sw) "Ripoti" else "Reports", Icons.Filled.Assessment, LenderPage.PAYMENT_REVIEW.name)
            ).forEachIndexed { index, item ->
                val actionColor = when (index) { 0 -> Color(0xFF2563EB); 1 -> green; else -> gold }
                Card(
                    onClick = { onNavigate(item.third) },
                    modifier = Modifier.weight(1f).heightIn(min = 88.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = panel),
                    border = androidx.compose.foundation.BorderStroke(1.dp, border)
                ) {
                    Column(Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(item.second, contentDescription = item.first, tint = actionColor, modifier = Modifier.size(24.dp))
                        Text(item.first, color = mainText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    }
                }
            }
        }

        Card(
            onClick = { showCustomerForm = !showCustomerForm },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panel),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1F5B49))
        ) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF073A2B))) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = if (sw) "Sajili mteja" else "Register customer", tint = green, modifier = Modifier.padding(12.dp).size(26.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (sw) "Sajili Mteja Mpya" else "Register New Customer", color = mainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(if (sw) "Ongeza mteja na umfungulie akaunti" else "Add a customer and create their account", color = muted, fontSize = 12.sp)
                }
                Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = green, modifier = Modifier.size(22.dp))
            }
        }
        if (showCustomerForm) {
            CustomerRecordsPanel(database, sw, cloudClient)
        }

        Text(if (sw) "Mikopo ya karibuni" else "Recent loans", color = mainText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = panel),
            border = androidx.compose.foundation.BorderStroke(1.dp, border)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loans.isEmpty()) {
                    Text("—", color = muted, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(if (sw) "Hakuna mikopo bado" else "No loans yet", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(if (sw) "Mikopo utakayoitoa itaonekana hapa." else "Loans you issue will appear here.", color = muted, fontSize = 13.sp)
                    Button(onClick = { onNavigate(LenderPage.NEW_LOAN.name) }, modifier = Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)), shape = RoundedCornerShape(12.dp)) {
                        Text(context.getString(if (sw) R.string.dashboard_first_loan_sw else R.string.dashboard_first_loan_en), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    loans.take(5).forEach { loan ->
                        val customer = customers.firstOrNull { it.id == loan.customerId }
                        Text(customer?.fullName ?: (if (sw) "Mteja #${loan.customerId}" else "Customer #${loan.customerId}"),
                            color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("${money(loan.principalMinor)} • ${loan.termValue} ${loan.termUnit.lowercase()} • ${loan.acceptanceStatus}",
                            color = muted, fontSize = 12.sp)
                        HorizontalDivider(color = Color(0xFF26385D))
                    }
                }
            }
        }
        if (pendingPayments.isNotEmpty()) {
            Text(if (sw) "Malipo yanayosubiri uhakiki: ${pendingPayments.size}" else "Payments awaiting review: ${pendingPayments.size}",
                color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}


private enum class PerformancePeriod { DAY, WEEK, MONTH, YEAR }

private data class PerformancePoint(
    val label: String,
    val loans: Long,
    val repayments: Long
)

private fun buildPerformancePoints(
    acceptedLoans: List<com.brem.lite.data.local.LoanEntity>,
    allRepayments: List<com.brem.lite.data.local.RepaymentEntity>,
    period: PerformancePeriod,
    sw: Boolean
): List<PerformancePoint> {
    val now = java.util.Calendar.getInstance()
    val start = (now.clone() as java.util.Calendar).apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
        when (period) {
            PerformancePeriod.DAY -> Unit
            PerformancePeriod.WEEK -> {
                setFirstDayOfWeek(java.util.Calendar.MONDAY)
                val offset = (get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
                add(java.util.Calendar.DAY_OF_MONTH, -offset)
            }
            PerformancePeriod.MONTH -> set(java.util.Calendar.DAY_OF_MONTH, 1)
            PerformancePeriod.YEAR -> {
                set(java.util.Calendar.MONTH, java.util.Calendar.JANUARY)
                set(java.util.Calendar.DAY_OF_MONTH, 1)
            }
        }
    }
    val labels = when (period) {
        PerformancePeriod.DAY -> listOf("00", "04", "08", "12", "16", "20")
        PerformancePeriod.WEEK -> if (sw) listOf("Jtatu", "Jnne", "Jtano", "Alh", "Ijum", "Jmosi", "Jpili")
            else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        PerformancePeriod.MONTH -> if (sw) listOf("Wiki 1", "Wiki 2", "Wiki 3", "Wiki 4", "Wiki 5")
            else listOf("Week 1", "Week 2", "Week 3", "Week 4", "Week 5")
        PerformancePeriod.YEAR -> if (sw) listOf("Jan", "Feb", "Mac", "Apr", "Mei", "Jun", "Jul", "Ago", "Sep", "Okt", "Nov", "Des")
            else listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }
    val loanValues = LongArray(labels.size)
    val repaymentValues = LongArray(labels.size)
    val acceptedIds = acceptedLoans.map { it.id }.toSet()
    val end = (start.clone() as java.util.Calendar).apply {
        when (period) {
            PerformancePeriod.DAY -> add(java.util.Calendar.DAY_OF_MONTH, 1)
            PerformancePeriod.WEEK -> add(java.util.Calendar.DAY_OF_MONTH, 7)
            PerformancePeriod.MONTH -> add(java.util.Calendar.MONTH, 1)
            PerformancePeriod.YEAR -> add(java.util.Calendar.YEAR, 1)
        }
    }.timeInMillis
    val startMillis = start.timeInMillis

    fun bucket(timestamp: Long): Int? {
        if (timestamp < startMillis || timestamp >= end) return null
        val date = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
        return when (period) {
            PerformancePeriod.DAY -> (date.get(java.util.Calendar.HOUR_OF_DAY) / 4).coerceIn(0, 5)
            PerformancePeriod.WEEK -> (date.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
            PerformancePeriod.MONTH -> ((date.get(java.util.Calendar.DAY_OF_MONTH) - 1) / 7).coerceIn(0, 4)
            PerformancePeriod.YEAR -> date.get(java.util.Calendar.MONTH)
        }
    }

    acceptedLoans.forEach { loan ->
        bucket(loan.issuedAt)?.let { loanValues[it] += loan.principalMinor }
    }
    allRepayments.asSequence()
        .filter { it.status == "CONFIRMED" && it.loanId in acceptedIds }
        .forEach { repayment ->
            bucket(repayment.paidAt)?.let { repaymentValues[it] += repayment.amountMinor }
        }
    return labels.indices.map { index ->
        PerformancePoint(labels[index], loanValues[index], repaymentValues[index])
    }
}

@Composable
private fun PerformanceGraphCard(
    sw: Boolean,
    selectedPeriod: String,
    points: List<PerformancePoint>,
    onPeriodChange: (PerformancePeriod) -> Unit
) {
    val periods = listOf(
        PerformancePeriod.DAY to if (sw) "Siku" else "Day",
        PerformancePeriod.WEEK to if (sw) "Wiki" else "Week",
        PerformancePeriod.MONTH to if (sw) "Mwezi" else "Month",
        PerformancePeriod.YEAR to if (sw) "Mwaka" else "Year"
    )
    val totalLoans = points.sumOf { it.loans }
    val totalRepayments = points.sumOf { it.repayments }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121A2B)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1F2D47)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (sw) "Mwenendo wa fedha" else "Financial performance", color = Color(0xFFF1F5F9), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(if (sw) "Mikopo na marejesho" else "Loans and repayments", color = Color(0xFF94A3B8), fontSize = 12.sp)
                }
                Text("LIVE", color = Color(0xFF10B981), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                periods.forEach { (period, label) ->
                    FilterChip(
                        selected = selectedPeriod == period.name,
                        onClick = { onPeriodChange(period) },
                        label = { Text(label, fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF1D4ED8),
                            selectedLabelColor = Color.White,
                            containerColor = Color(0xFF17243A),
                            labelColor = Color(0xFFCBD5E1)
                        )
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(9.dp).background(Color(0xFF2563EB), CircleShape))
                    Text(if (sw) "Mikopo" else "Loans issued", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(9.dp).background(Color(0xFF0E9F6E), CircleShape))
                    Text(if (sw) "Marejesho" else "Confirmed repayments", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                }
            }
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(220.dp)) {
                // Edge-to-edge plotting: both data series begin at the left wall and finish at the right wall.
                val left = 0f
                val right = size.width
                val top = 12f
                val bottom = size.height - 12f
                val chartHeight = bottom - top
                val maxValue = (points.maxOfOrNull { maxOf(it.loans, it.repayments) } ?: 0L)
                    .toFloat().coerceAtLeast(1f)
                for (line in 0..4) {
                    val y = top + chartHeight * line / 4f
                    drawLine(
                        color = Color(0xFF26344C),
                        start = Offset(left, y),
                        end = Offset(right, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                fun drawSeries(values: List<Long>, color: Color) {
                    if (values.isEmpty()) return
                    val path = Path()
                    val dx = if (values.size <= 1) 0f else (right - left) / (values.size - 1)
                    values.forEachIndexed { index, value ->
                        val x = left + dx * index
                        val y = bottom - (value.toFloat() / maxValue) * chartHeight
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 3.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round
                        )
                    )
                    values.forEachIndexed { index, value ->
                        val x = left + dx * index
                        val y = bottom - (value.toFloat() / maxValue) * chartHeight
                        drawCircle(color = Color(0xFF121A2B), radius = 5.dp.toPx(), center = Offset(x, y))
                        drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(x, y))
                    }
                }
                drawSeries(points.map { it.loans }, Color(0xFF2563EB))
                drawSeries(points.map { it.repayments }, Color(0xFF0E9F6E))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                points.forEach { point ->
                    Text(point.label, color = Color(0xFF94A3B8), fontSize = 12.sp, maxLines = 1)
                }
            }
            HorizontalDivider(color = Color(0xFF26344C))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (sw) "Mikopo iliyotolewa" else "Loans issued", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    Text("TSh " + "%,d".format(totalLoans), color = if (totalLoans == 0L) Color(0xFF64748B) else Color(0xFF60A5FA), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.End) {
                    Text(if (sw) "Marejesho yaliyothibitishwa" else "Confirmed repayments", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    Text("TSh " + "%,d".format(totalRepayments), color = if (totalRepayments == 0L) Color(0xFF64748B) else Color(0xFF10B981), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
            }
            Text(
                if (sw) "Takwimu za kipindi hiki. Malipo yanayosubiri au yaliyokataliwa hayahesabiwi."
                else "Selected period totals. Pending and declined reports are excluded.",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun CustomerHome(sw: Boolean, name: String, onNameChange: (String) -> Unit) {
    Text(
        if (name.isBlank()) {
            if (sw) "Dashibodi ya Mteja" else "Customer Dashboard"
        } else {
            if (sw) "Habari, ${name.trim()}!" else "Hello, ${name.trim()}!"
        },
        color = Navy,
        fontSize = 23.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(12.dp))
    DashboardCard(
        if (sw) "Taarifa zangu za mkopo" else "My loan information",
        if (sw) "Mteja ataona taarifa zinazohusishwa na akaunti yake pekee." else "The customer will only see information linked to their own account.",
        listOf(
            (if (sw) "Kiasi cha mkopo" else "Loan principal") to "TZS —",
            (if (sw) "Jumla ya kulipa" else "Total payable") to "TZS —",
            (if (sw) "Jumla uliyolipa" else "Confirmed payments") to "TZS —",
            (if (sw) "Salio lako" else "Your balance") to "TZS —",
            (if (sw) "Tarehe ya mwisho" else "Due date") to "—"
        )
    )
    Spacer(Modifier.height(12.dp))
    InfoCard(
        if (sw) "Faragha ya akaunti" else "Account privacy",
        if (sw) "Dashibodi halisi itafunguliwa baada ya kuthibitisha mwaliko wako. Haitaonyesha orodha ya wateja wengine, mikopo yao au dashibodi ya mtoa huduma." else "The live dashboard will open only after your invitation is verified. It will not show other customers, their loans or the lender dashboard."
    )
}
@Composable
private fun NewLoanPreview(
    sw: Boolean,
    database: com.brem.lite.data.local.BremDatabase,
    cloudClient: BremCloudClient?,
    onPreview: (String) -> Unit
) {
    val customers by database.customerDao().observeActiveCustomers().collectAsState(initial = emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var customerName by rememberSaveable { mutableStateOf("") }
    var customerPhone by rememberSaveable { mutableStateOf("") }
    var customerNida by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("3") }
    var unit by rememberSaveable { mutableStateOf("MONTHS") }
    var method by rememberSaveable { mutableStateOf("CASH") }
    var providerPhone by rememberSaveable { mutableStateOf("") }
    var terms by rememberSaveable { mutableStateOf("") }
    var saving by rememberSaveable { mutableStateOf(false) }

    val rateValue = rate.toBigDecimalOrNull()
    val durationValue = duration.toIntOrNull()
    val termUnit = runCatching { com.brem.lite.data.local.LoanTermUnit.valueOf(unit) }.getOrNull()
    val calculated = if (amount.toLongOrNull() != null && rateValue != null &&
        durationValue != null && termUnit != null && amount.toLong() > 0 &&
        rateValue >= java.math.BigDecimal.ZERO && durationValue > 0
    ) runCatching {
        val basisPoints = rateValue.multiply(java.math.BigDecimal("100"))
            .setScale(0, java.math.RoundingMode.HALF_UP).intValueExact()
        com.brem.lite.data.local.LoanInterestCalculator.calculate(
            amount.toLong(), basisPoints, durationValue, termUnit
        )
    }.getOrNull() else null

    FormCard(
        if (sw) "Tengeneza ofa ya mkopo" else "Create loan offer",
        if (sw) "Orodha ya wateja inatoka kwenye taarifa ulizohifadhi." else "Choose from customers saved on this device."
    ) {
        Text(if (sw) "Taarifa za mteja" else "Customer details", color = Emerald, fontWeight = FontWeight.Bold)
        Field(if (sw) "Jina kamili la mteja" else "Customer full name", customerName) { customerName = it }
        Field(if (sw) "Namba ya simu ya mteja" else "Customer phone number", customerPhone) { customerPhone = it.filter { ch -> ch.isDigit() || ch == '+' }.take(16) }
        OutlinedTextField(
            value = customerNida,
            onValueChange = { customerNida = it.filter(Char::isDigit).take(20) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (sw) "Namba ya NIDA (tarakimu 20)" else "NIDA number (20 digits)") },
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            supportingText = { Text(if (sw) "${customerNida.length}/20 • Itahifadhiwa kwa usimbaji fiche." else "${customerNida.length}/20 • Stored encrypted.") }
        )
        Field(if (sw) "Kiasi cha mkopo (TZS)" else "Principal amount (TZS)", amount) { amount = it }
        Field(if (sw) "Riba kwa mwezi (%)" else "Monthly interest rate (%)", rate) { rate = it }
        Field(if (sw) "Muda" else "Duration", duration) { duration = it }
        Text(if (sw) "Kipimo cha muda" else "Term unit", color = Muted, fontSize = 12.sp)
        ChoiceRow(listOf("DAYS", "WEEKS", "MONTHS", "YEARS"), unit) { unit = it }
        Text(if (sw) "Njia ya kutoa fedha" else "Disbursement method", color = Muted, fontSize = 12.sp)
        ChoiceRow(listOf("CASH", "M-PESA"), method) { method = it }
        Field(if (sw) "Namba ya simu ya mtoa huduma" else "Service provider phone number", providerPhone) { providerPhone = it }
        Field(if (sw) "Masharti / maelezo ya ziada" else "Extra terms / notes", terms, singleLine = false) { terms = it }
        if (calculated != null) {
            InfoCard(
                if (sw) "Makadirio ya jumla ya kulipa" else "Estimated total payable",
                "TZS ${"%,d".format(calculated.totalPayable)}"
            )
            Text(
                if (sw) "Riba ni ya flat/simple kwa asilimia ya kila mwezi. Siku na wiki hutumia mwezi wa siku 30." else "Interest is flat/simple at the monthly rate. Days and weeks use a 30-day month.",
                color = Muted, fontSize = 11.sp
            )
        }
        Button(
            enabled = !saving && customerName.isNotBlank() && customerPhone.filter(Char::isDigit).length >= 7 && customerNida.length == 20 && calculated != null,
            onClick = {
                val cleanName = customerName.trim()
                val cleanPhone = customerPhone.trim()
                val cleanNida = customerNida.trim()
                val principal = amount.toLongOrNull()
                val rateBps = rateValue?.multiply(java.math.BigDecimal("100"))
                    ?.setScale(0, java.math.RoundingMode.HALF_UP)?.toInt()
                val term = duration.toIntOrNull()
                val unitValue = termUnit
                if (cleanName.isBlank() || cleanPhone.filter(Char::isDigit).length < 7 || cleanNida.length != 20 ||
                    principal == null || rateBps == null || term == null || unitValue == null) {
                    onPreview(if (sw) "Jaza jina, simu na NIDA ya tarakimu 20 pamoja na taarifa sahihi za mkopo." else "Enter the customer's name, phone, 20-digit NIDA and valid loan details.")
                } else {
                    saving = true
                    scope.launch {
                        try {
                            val existing = database.customerDao().findByPhone(cleanPhone)
                            val customerId = if (existing == null) {
                                database.customerDao().insert(
                                    com.brem.lite.data.local.CustomerEntity(
                                        fullName = cleanName,
                                        phone = cleanPhone,
                                        nidaNumber = com.brem.lite.data.local.NidaCrypto.encrypt(cleanNida)
                                    )
                                )
                            } else {
                                val savedNida = com.brem.lite.data.local.NidaCrypto.decrypt(existing.nidaNumber)
                                require(existing.fullName.equals(cleanName, ignoreCase = true) && savedNida == cleanNida) {
                                    if (sw) "Namba ya simu imesajiliwa kwa jina au NIDA tofauti." else "This phone number is already registered with a different name or NIDA."
                                }
                                existing.id
                            }
                            val localCustomer = requireNotNull(database.customerDao().findById(customerId))
                            var inviteUrl = ""
                            var cloudLoanId = ""
                            var cloudIssuedAt: Long? = null
                            var cloudDueAt: Long? = null
                            var cloudCustomerId = localCustomer.cloudCustomerId
                            if (cloudClient?.isConfigured == true) {
                                if (cloudCustomerId.isBlank()) {
                                    val invite = cloudClient.createCustomerInvite(cleanName, cleanPhone)
                                    cloudCustomerId = invite.optString("customer_id")
                                    inviteUrl = invite.optString("invite_url")
                                    val customerCode = invite.optString("customer_code")
                                    require(cloudCustomerId.isNotBlank() && customerCode.isNotBlank() && inviteUrl.startsWith("https://")) {
                                        "Server haikurudisha taarifa sahihi za mwaliko."
                                    }
                                    database.customerDao().updateCloudDetails(customerId, cloudCustomerId, customerCode)
                                }
                                val cloudOffer = cloudClient.createLoanOffer(
                                    cloudCustomerId = cloudCustomerId,
                                    principalMinor = principal,
                                    monthlyInterestBasisPoints = rateBps,
                                    termValue = term,
                                    termUnit = unitValue.name,
                                    disbursementMethod = if (method == "M-PESA") "MPESA" else "CASH",
                                    serviceProviderPhone = providerPhone.trim(),
                                    notes = terms.trim()
                                )
                                cloudLoanId = cloudOffer.optString("loan_id")
                                require(cloudLoanId.isNotBlank()) { "Cloud haikurudisha kitambulisho cha mkopo." }
                                val serverTerms = cloudOffer.optJSONObject("terms")
                                    ?: throw IllegalStateException("Cloud haikurudisha masharti ya mkopo.")
                                cloudIssuedAt = runCatching { java.time.Instant.parse(serverTerms.optString("issued_at")).toEpochMilli() }.getOrNull()
                                cloudDueAt = runCatching { java.time.Instant.parse(serverTerms.optString("due_at")).toEpochMilli() }.getOrNull()
                                require(cloudIssuedAt != null && cloudDueAt != null && cloudDueAt!! > cloudIssuedAt!!) {
                                    "Cloud haikurudisha tarehe sahihi za mkopo."
                                }
                            }

                            val loanId = com.brem.lite.data.local.LoanWorkflow(
                                database.loanDao(), database.repaymentDao()
                            ).createLoanOffer(
                                com.brem.lite.data.local.LoanOfferInput(
                                    customerId = customerId,
                                    principalMinor = principal,
                                    monthlyInterestBasisPoints = rateBps,
                                    termValue = term,
                                    termUnit = unitValue,
                                    disbursementMethod = if (method == "M-PESA")
                                        com.brem.lite.data.local.PaymentMethod.MPESA
                                    else com.brem.lite.data.local.PaymentMethod.CASH,
                                    issuedAt = cloudIssuedAt ?: System.currentTimeMillis(),
                                    dueAt = cloudDueAt,
                                    notes = terms,
                                    serviceProviderPhone = providerPhone.trim()
                                )
                            )
                            if (cloudLoanId.isNotBlank()) {
                                database.loanDao().updateCloudLoanId(loanId, cloudLoanId)
                            }
                            if (inviteUrl.isNotBlank()) {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("BREM invite", inviteUrl))
                            }
                            customerName = ""
                            customerPhone = ""
                            customerNida = ""
                            amount = ""
                            rate = ""
                            terms = ""
                            providerPhone = ""
                            val cloudMessage = if (cloudClient?.isConfigured == true) {
                                if (inviteUrl.isNotBlank()) " • Link ya mwaliko imenakiliwa: $inviteUrl" else " • Ofa imetumwa kwenye akaunti ya mteja."
                            } else " • Ofa imehifadhiwa kwenye simu pekee; unganisha BREM Cloud ili kuituma kwa mteja."
                            onPreview(
                                (if (sw) "OFA #$loanId imehifadhiwa na inasubiri uthibitisho wa mteja." else "Offer #$loanId saved and awaits customer confirmation.") + cloudMessage
                            )
                        } catch (error: Exception) {
                            onPreview(error.message ?: if (sw) "Imeshindikana kuhifadhi ofa." else "Could not save the offer.")
                        } finally {
                            saving = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Emerald)
        ) {
            Text(if (saving) (if (sw) "Inahifadhi..." else "Saving...") else (if (sw) "Hifadhi Ofa ya Mkopo" else "Save Loan Offer"))
        }
    }
}

@Composable
private fun LoanOfferPreview(sw: Boolean, onPreview: (String) -> Unit) {
    FormCard(if (sw) "Ombi / Ofa ya mkopo" else "Loan offer",
        if (sw) "Kagua masharti na uthibitishe kupokea fedha." else "Review the terms and acknowledge receipt of funds.") {
        InfoCard(if (sw) "Taarifa za mkopo" else "Loan terms", "TZS —  •  —% / month  •  — months")
        InfoCard(if (sw) "Tarehe ya mwisho" else "Final due date", "—")
        InfoCard(if (sw) "Njia ya kupokea fedha" else "Disbursement method", "—")
        Button(onClick = { onPreview(if (sw) "Uthibitisho umeonyeshwa kama mfano tu; hakuna mkopo ulioanzishwa." else "Acknowledgement is preview-only; no loan was activated.") },
            modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Emerald)) {
            Text(if (sw) "NIMEPOKEA NA KUKUBALI" else "CONFIRM RECEIVED & ACCEPT")
        }
        OutlinedButton(onClick = { onPreview(if (sw) "Sababu ya kukataa inahitajika kabla ya kutuma." else "A decline reason is required before submission.") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (sw) "SIJAPOKEA / KATAA" else "NOT RECEIVED / DECLINE")
        }
    }
}

@Composable
private fun RepaymentReportPreview(sw: Boolean, onPreview: (String) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("CASH") }
    var reference by rememberSaveable { mutableStateOf("") }
    var evidence by rememberSaveable { mutableStateOf("") }
    FormCard(if (sw) "Ripoti Malipo Yangu" else "Report My Payment",
        if (sw) "Taarifa hizi zitakaguliwa na mtoa huduma." else "Your lender will review this payment report.") {
        Field(if (sw) "Kiasi ulicholipa (TZS)" else "Amount paid (TZS)", amount) { amount = it }
        Field(if (sw) "Tarehe ya malipo (YYYY-MM-DD)" else "Payment date (YYYY-MM-DD)", date) { date = it }
        Text(if (sw) "Njia ya malipo" else "Payment method", color = Muted, fontSize = 12.sp)
        ChoiceRow(listOf("CASH", "M-PESA", "AIRTEL", "TIGO", "HALOPESA", "OTHER"), method) { method = it }
        Field(if (sw) "Namba ya muamala (ikiwa ipo)" else "Transaction reference (optional)", reference) { reference = it }
        Field(if (sw) "Ujumbe wa SMS / maelezo ya ushahidi" else "Pasted SMS / evidence description", evidence, singleLine = false) { evidence = it }
        Text(if (sw) "Picha ya risiti itaongezwa hapa katika hatua ya kuunganisha faili." else "Receipt image upload will be connected in the evidence attachment step.", color = Muted, fontSize = 12.sp)
        Button(onClick = {
            if (amount.toLongOrNull() == null || amount.toLong() <= 0 || date.isBlank() ||
                (reference.isBlank() && evidence.isBlank())
            ) onPreview(if (sw) "Weka kiasi, tarehe na ushahidi. Kwa fedha taslimu, andika maelezo au namba ya risiti." else "Enter amount, date and evidence. For cash, add a written description or receipt reference.")
            else onPreview(if (sw) "Ripoti imehakikiwa kwenye muonekano tu; haijahifadhiwa wala kutumwa." else "Report validated in preview only; it has not been saved or sent.")
        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Emerald)) {
            Text(if (sw) "Wasilisha Ripoti ya Malipo" else "Submit Payment Report")
        }
    }
}


@Composable
private fun RecordPaymentScreen(
    sw: Boolean,
    database: com.brem.lite.data.local.BremDatabase,
    onMessage: (String) -> Unit
) {
    val loans by database.loanDao().observeLoans().collectAsState(initial = emptyList())
    val customers by database.customerDao().observeActiveCustomers().collectAsState(initial = emptyList())
    val eligible = loans.filter { it.acceptanceStatus == "ACCEPTED" && !it.isClosed }
    var selectedId by rememberSaveable { mutableStateOf(0L) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("CASH") }
    var reference by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(eligible) {
        if (selectedId == 0L || eligible.none { it.id == selectedId }) {
            selectedId = eligible.firstOrNull()?.id ?: 0L
        }
    }
    val historyFlow = remember(selectedId) {
        if (selectedId > 0L) database.repaymentDao().observeForLoan(selectedId)
        else flowOf(emptyList())
    }
    val history by historyFlow.collectAsState(initial = emptyList())
    val confirmed by database.repaymentDao().observeConfirmedTotal(selectedId).collectAsState(initial = 0L)
    val loan = eligible.firstOrNull { it.id == selectedId }
    val calc = loan?.let {
        runCatching {
            com.brem.lite.data.local.LoanInterestCalculator.calculate(
                it.principalMinor, it.monthlyInterestBasisPoints, it.termValue,
                com.brem.lite.data.local.LoanTermUnit.valueOf(it.termUnit)
            )
        }.getOrNull()
    }
    val balance = ((calc?.totalPayable ?: 0L) - confirmed).coerceAtLeast(0L)
    val amount = amountText.toLongOrNull() ?: 0L

    FormCard(
        if (sw) "Rekodi malipo yaliyopokelewa" else "Record payment received",
        if (sw) "Baada ya kupokea fedha, hifadhi kiasi, tarehe na kumbukumbu. Salio litapungua mara moja." else "After receiving the money, save the amount and reference. The balance updates immediately."
    ) {
        if (eligible.isEmpty()) {
            EmptyState(if (sw) "Hakuna mkopo uliokubaliwa ulio tayari kupokea malipo." else "No accepted loan is ready for repayment.")
        } else {
            Text(if (sw) "Chagua mkopo" else "Choose a loan", color = Emerald, fontWeight = FontWeight.Bold)
            eligible.forEach { item ->
                val person = customers.firstOrNull { it.id == item.customerId }
                FilterChip(
                    selected = selectedId == item.id,
                    onClick = { selectedId = item.id },
                    label = { Text((person?.fullName ?: "Mteja") + " • #" + item.id) }
                )
            }
            if (loan != null && calc != null) {
                InfoCard(if (sw) "Salio kabla ya malipo" else "Balance before payment", "TZS " + "%,d".format(balance))
                Field(if (sw) "Kiasi alicholipa (TZS)" else "Amount received (TZS)", amountText) { amountText = it.filter(Char::isDigit) }
                Text(if (sw) "Njia ya malipo" else "Payment method", color = Muted, fontSize = 12.sp)
                ChoiceRow(listOf("CASH", "MPESA", "AIRTEL_MONEY", "TIGO_PESA", "HALOPESA", "OTHER"), method) { method = it }
                Field(if (sw) "Namba ya muamala" else "Transaction reference", reference) { reference = it }
                Field(if (sw) "Maelezo" else "Note", note, singleLine = false) { note = it }
                Button(
                    enabled = !saving && amount > 0 && amount <= balance && (method == "CASH" || reference.isNotBlank()),
                    onClick = {
                        saving = true
                        scope.launch {
                            try {
                                val now = System.currentTimeMillis()
                                database.withTransaction {
                                    val latest = requireNotNull(database.loanDao().findById(loan.id))
                                    check(latest.acceptanceStatus == "ACCEPTED" && !latest.isClosed)
                                    val total = com.brem.lite.data.local.LoanInterestCalculator.calculate(
                                        latest.principalMinor, latest.monthlyInterestBasisPoints,
                                        latest.termValue, com.brem.lite.data.local.LoanTermUnit.valueOf(latest.termUnit)
                                    ).totalPayable
                                    val paid = database.repaymentDao().confirmedTotal(latest.id)
                                    check(amount > 0 && amount <= total - paid) { "Kiasi kinazidi salio lililobaki." }
                                    database.repaymentDao().insert(
                                        com.brem.lite.data.local.RepaymentEntity(
                                            loanId = latest.id,
                                            amountMinor = amount,
                                            paidAt = now,
                                            note = note.trim(),
                                            receiptReference = reference.trim().takeIf { it.isNotBlank() },
                                            paymentMethod = method,
                                            status = "CONFIRMED",
                                            submittedAt = now,
                                            reviewerNote = "Imerekodiwa na mtoa huduma",
                                            reviewedAt = now
                                        )
                                    )
                                }
                                onMessage(if (sw) "Malipo yamehifadhiwa. Salio jipya: TZS " + "%,d".format((balance - amount).coerceAtLeast(0L)) else "Payment saved. New balance: TZS " + "%,d".format((balance - amount).coerceAtLeast(0L)))
                                amountText = ""
                                reference = ""
                                note = ""
                            } catch (error: Exception) {
                                onMessage(error.message ?: if (sw) "Malipo hayakuhifadhiwa." else "Payment could not be saved.")
                            } finally {
                                saving = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald)
                ) { Text(if (sw) "Hifadhi Malipo" else "Save payment") }
                Text(if (sw) "Historia ya malipo" else "Payment history", color = Navy, fontWeight = FontWeight.Bold)
                if (history.isEmpty()) EmptyState(if (sw) "Bado hakuna malipo." else "No payments recorded yet.")
                else history.forEach { item ->
                    val date = DateFormat.getDateTimeInstance().format(Date(item.paidAt))
                    InfoCard("TZS " + "%,d".format(item.amountMinor) + " • " + item.paymentMethod + " • " + item.status, date + (item.receiptReference?.let { " • Ref: " + it } ?: ""))
                }
            }
        }
    }
}

@Composable
private fun PaymentReviewPreview(sw: Boolean, database: com.brem.lite.data.local.BremDatabase, onPreview: (String) -> Unit) {
    val pending by database.repaymentDao().observePendingVerifications().collectAsState(initial = emptyList())
    val loans by database.loanDao().observeLoans().collectAsState(initial = emptyList())
    val customers by database.customerDao().observeActiveCustomers().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var declineReasons by remember { mutableStateOf("") }
    var processingId by remember { mutableStateOf(0L) }

    FormCard(
        if (sw) "Malipo yanayosubiri uhakiki" else "Payments awaiting review",
        if (sw) "Hakiki taarifa na uthibitishe kupokea fedha kabla ya kupunguza salio." else "Review the report and independently verify receipt before reducing the balance."
    ) {
        if (pending.isEmpty()) {
            EmptyState(if (sw) "Hakuna ripoti za malipo zinazosubiri." else "There are no payment reports awaiting review.")
        } else {
            pending.forEach { report ->
                val loan = loans.firstOrNull { it.id == report.loanId }
                val customer = loan?.let { item -> customers.firstOrNull { it.id == item.customerId } }
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Canvas)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(customer?.fullName ?: "Loan #${report.loanId}", color = Navy, fontWeight = FontWeight.Bold)
                        Text("TZS ${"%,d".format(report.amountMinor)} • ${report.paymentMethod}", color = Navy)
                        if (!report.receiptReference.isNullOrBlank()) Text("Ref: ${report.receiptReference}", color = Muted, fontSize = 12.sp)
                        if (report.evidenceMessage?.isNotBlank() == true) Text(report.evidenceMessage, color = Muted, fontSize = 12.sp)
                        if (report.note.isNotBlank()) Text(report.note, color = Muted, fontSize = 12.sp)
                        OutlinedTextField(
                            value = declineReasons,
                            onValueChange = { declineReasons = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(if (sw) "Sababu ya kukataa (ikiwa unakataa)" else "Decline reason (if declining)") },
                            minLines = 2
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = processingId == 0L,
                                onClick = {
                                    processingId = report.id
                                    scope.launch {
                                        try {
                                            val ok = com.brem.lite.data.local.LoanWorkflow(
                                                database.loanDao(), database.repaymentDao()
                                            ).confirmRepayment(report.id)
                                            onPreview(if (ok) {
                                                if (sw) "Malipo yamethibitishwa. Yatahesabiwa kwenye salio." else "Payment confirmed and will count toward the balance."
                                            } else if (sw) "Ripoti hii tayari imehakikiwa." else "This report has already been reviewed.")
                                        } catch (error: Exception) {
                                            onPreview(error.message ?: "Could not confirm payment.")
                                        } finally {
                                            processingId = 0L
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Emerald),
                                modifier = Modifier.weight(1f)
                            ) { Text(if (sw) "Thibitisha" else "Confirm") }
                            OutlinedButton(
                                enabled = processingId == 0L && declineReasons.isNotBlank(),
                                onClick = {
                                    processingId = report.id
                                    scope.launch {
                                        try {                                            val ok = com.brem.lite.data.local.LoanWorkflow(
                                                database.loanDao(), database.repaymentDao()
                                            ).declineRepayment(report.id, declineReasons)
                                            onPreview(if (ok) {
                                                if (sw) "Ripoti imekataliwa kwa sababu uliyoweka." else "Payment report declined with your reason."
                                            } else if (sw) "Ripoti hii tayari imehakikiwa." else "This report has already been reviewed.")
                                            if (ok) declineReasons = ""
                                        } catch (error: Exception) {
                                            onPreview(error.message ?: "Could not decline payment.")
                                        } finally {
                                            processingId = 0L
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (sw) "Kataa" else "Decline") }
                        }
                    }
                }
            }
        }
        Text(
            if (sw) "Malipo yaliyosubiri au kukataliwa hayapunguzi salio. Thibitisha tu baada ya kuona fedha zimeingia." else "Pending or declined reports do not reduce the balance. Confirm only after verifying that funds were received.",
            color = Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun FormCard(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = CardSurface)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Navy, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 13.sp)
            content()
        }
    }
}

@Composable
private fun Field(label: String, value: String, singleLine: Boolean = true, readOnly: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = singleLine, readOnly = readOnly, minLines = if (singleLine) 1 else 3)
}

@Composable
private fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(3).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { option ->
                    FilterChip(selected = selected == option, onClick = { onSelect(option) }, label = { Text(option, fontSize = 11.sp) })
                }
            }
        }
    }
}

@Composable
private fun NoticeCard(message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF5F0)), shape = RoundedCornerShape(14.dp)) {
        Text(message, Modifier.padding(14.dp), color = Navy, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoCard(title: String, detail: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Canvas), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Text(detail, color = Navy, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyState(message: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("—", color = Muted, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(message, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun NavChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) Color(0xFF2563EB) else Color(0xFF121A2B),
            contentColor = Color(0xFFF1F5F9)
        )) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun DashboardChoice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.height(48.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (selected) Navy else CardSurface, contentColor = if (selected) CardSurface else Navy)) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DashboardCard(title: String, subtitle: String, items: List<Pair<String, String>>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = CardSurface), elevation = CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = Navy, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            items.forEachIndexed { index, item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(item.first, color = Muted, fontSize = 13.sp)
                    Text(item.second, color = if (index == 2) Emerald else Navy, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}


@Composable
private fun CustomerRecordsPanel(database: com.brem.lite.data.local.BremDatabase, sw: Boolean, cloudClient: BremCloudClient?) {
    val customers by database.customerDao().observeActiveCustomers().collectAsState(initial = emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fullName by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var nida by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var invitingCustomerId by rememberSaveable { mutableStateOf(0L) }
    var latestInviteUrl by remember { mutableStateOf("") }
    var latestInviteCustomerId by remember { mutableStateOf(0L) }

    fun generateCustomerInvite(customer: com.brem.lite.data.local.CustomerEntity) {
        val cloud = cloudClient
        if (cloud == null || !cloud.isConfigured) {
            message = if (sw) "BREM Cloud haijaunganishwa." else "BREM Cloud is not configured."
            return
        }
        invitingCustomerId = customer.id
        scope.launch {
            try {
                val invite = cloud.createCustomerInvite(customer.fullName, customer.phone)
                val cloudId = invite.optString("customer_id")
                val code = invite.optString("customer_code")
                val url = invite.optString("invite_url")
                require(cloudId.isNotBlank() && code.isNotBlank() && url.startsWith("https://")) {
                    "Server haikurudisha link sahihi ya mwaliko."
                }
                database.customerDao().updateCloudDetails(customer.id, cloudId, code)
                latestInviteUrl = url
                latestInviteCustomerId = customer.id
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("BREM invite", url))
                message = if (sw) "Mwaliko mpya umetengenezwa. ID: $code. Link imenakiliwa." else "New invitation created. ID: $code. Link copied."
            } catch (error: Exception) {
                message = error.message ?: if (sw) "Imeshindikana kutengeneza link." else "Could not create invitation link."
            } finally {
                invitingCustomerId = 0L
            }
        }
    }

    FormCard(
        if (sw) "Wateja waliosajiliwa" else "Saved customers",
        if (sw) "Taarifa huhifadhiwa kwenye simu hii." else "Records are stored locally on this device."
    ) {
        if (customers.isEmpty()) {
            EmptyState(if (sw) "Bado hakuna mteja. Sajili mteja wa kwanza." else "No customers yet. Add your first customer.")
        } else {
            customers.forEach { customer ->
                val visibleNida = com.brem.lite.data.local.NidaCrypto.decrypt(customer.nidaNumber)
                InfoCard(
                    customer.fullName,
                    "${customer.phone} • NIDA: ${visibleNida.takeLast(4).padStart(visibleNida.length, '•')}" +
                        if (customer.customerCode.isBlank()) "" else " • ID: ${customer.customerCode}"
                )
                if (latestInviteCustomerId == customer.id && latestInviteUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("BREM invite", latestInviteUrl))
                            message = if (sw) "Link imenakiliwa. Mtumie mteja." else "Invitation link copied. Send it to the customer."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (sw) "Nakili link ya mwaliko" else "Copy invitation link") }
                }
                OutlinedButton(
                    enabled = cloudClient?.isConfigured == true && invitingCustomerId != customer.id,
                    onClick = { generateCustomerInvite(customer) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (invitingCustomerId == customer.id) (if (sw) "Inatengeneza link..." else "Creating link...")
                        else if (customer.cloudCustomerId.isNotBlank()) (if (sw) "Tengeneza link mpya" else "Create a new link")
                        else (if (sw) "Tengeneza link ya mteja" else "Create customer invitation")
                    )
                }
            }
        }
        Field(if (sw) "Jina kamili la mteja" else "Customer full name", fullName) { fullName = it }
        Field(if (sw) "Namba ya simu" else "Phone number", phone) { phone = it }
        Field(if (sw) "Namba ya NIDA (tarakimu 20)" else "NIDA number (20 digits)", nida) { nida = it.filter(Char::isDigit).take(20) }
        Button(
            onClick = {
                val cleanName = fullName.trim()
                val cleanPhone = phone.trim()
                val cleanNida = nida.trim()
                if (cleanName.isBlank() || cleanPhone.length < 7 || cleanNida.length != 20) {
                    message = if (sw) "Weka jina, simu sahihi na NIDA yenye tarakimu 20." else "Enter a name, valid phone and a 20-digit NIDA number."
                } else {
                    scope.launch {
                        try {
                            database.customerDao().insert(
                                com.brem.lite.data.local.CustomerEntity(
                                    fullName = cleanName,
                                    phone = cleanPhone,
                                    nidaNumber = com.brem.lite.data.local.NidaCrypto.encrypt(cleanNida)
                                )
                            )
                            fullName = ""
                            phone = ""
                            nida = ""
                            message = if (sw) "Mteja amehifadhiwa kwenye simu." else "Customer saved on this device."
                        } catch (error: android.database.sqlite.SQLiteConstraintException) {
                            message = if (sw) "Namba hii tayari imesajiliwa." else "This phone number is already registered."
                        } catch (error: Exception) {
                            message = if (sw) "Imeshindikana kuhifadhi. Jaribu tena." else "Could not save. Please try again."
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Emerald)
        ) {
            Text(if (sw) "Hifadhi Mteja" else "Save Customer")
        }
        if (message.isNotBlank()) {
            Text(message, color = if (message.contains("saved", true) || message.contains("hifadhi", true)) Emerald else Amber, fontSize = 12.sp)
        }
    }
}