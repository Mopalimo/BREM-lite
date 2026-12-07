package com.brem.lite

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brem.lite.data.cloud.BremCloudClient
import com.brem.lite.data.cloud.BremCloudException
import com.brem.lite.data.cloud.BremCloudSession
import com.brem.lite.notifications.LoanReminderScheduler
import com.brem.lite.data.local.BremDatabase
import com.brem.lite.data.local.LoanInterestCalculator
import com.brem.lite.data.local.LoanTermUnit
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val CloudGreen = androidx.compose.ui.graphics.Color(0xFF159B70)
private val CloudNavy = androidx.compose.ui.graphics.Color(0xFF10243A)
private val CloudMuted = androidx.compose.ui.graphics.Color(0xFF687789)

@Composable
fun BremCloudGate(
    client: BremCloudClient,
    inviteToken: String?,
    onAuthenticated: (BremCloudSession, String) -> Unit,
    onInviteConsumed: () -> Unit,
    onContinueOffline: () -> Unit,
    onGoogleSignIn: () -> Unit,
    googleCallback: String? = null,
    onGoogleCallbackConsumed: () -> Unit
) {
    var role by rememberSaveable { mutableStateOf("LENDER") }
    var createLender by rememberSaveable { mutableStateOf(false) }
    var fullName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var customerCode by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val sw = context.getSharedPreferences("brem_lite_preferences", android.content.Context.MODE_PRIVATE).getString("app_lang", "sw") != "en"
    val gold = androidx.compose.ui.graphics.Color(0xFFC6A45A)
    val white = androidx.compose.ui.graphics.Color.White

    LaunchedEffect(googleCallback) {
        if (!googleCallback.isNullOrBlank()) {
            busy = true
            try {
                val session = client.completeGoogleOAuthCallback(googleCallback)
                val user = client.currentUser()
                val metadata = user.optJSONObject("app_metadata") ?: JSONObject()
                val actualRole = metadata.optString("brem_role").ifBlank { "lender" }
                if (actualRole != "lender") {
                    client.signOut()
                    throw BremCloudException("Google login hii inaruhusiwa kwa mkopeshaji pekee.")
                }
                onAuthenticated(session, actualRole)
            } catch (error: Exception) {
                message = error.message ?: "Google sign-in haikufanikiwa."
            } finally {
                busy = false
                onGoogleCallbackConsumed()
            }
        }
    }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.brem_logo),
            contentDescription = "BREM Lite logo",
            modifier = Modifier.fillMaxWidth().height(218.dp).padding(horizontal = 10.dp),
            contentScale = ContentScale.Fit
        )
        Text("BREM LITE", color = CloudNavy, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
        Text(if (sw) "Ingia kwenye akaunti yako" else "Sign in to your account", color = CloudNavy, fontSize = 18.sp)
        Spacer(Modifier.height(24.dp))

        if (!client.isConfigured) {
            Text(if (sw) "Akaunti za mtandaoni bado hazijaunganishwa." else "Online accounts are not connected yet.", color = CloudNavy, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (sw) "Taarifa zako za ndani zitaendelea kuhifadhiwa kwenye simu. GUNX haitatumika kuhifadhi taarifa za BREM." else "Your local data will continue to be stored on this phone. GUNX is not used to store BREM data.", color = CloudMuted)
            return@Column
        }

        if (!inviteToken.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, CloudGreen),
                colors = CardDefaults.cardColors(containerColor = white),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (sw) "Karibu BREM Lite" else "Welcome to BREM Lite", color = CloudNavy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(if (sw) "Tengeneza password yako binafsi. Usimpe mtu mwingine password hii." else "Create your personal password. Do not share it with anyone.", color = CloudMuted)
                    OutlinedTextField(
                        value = password, onValueChange = { password = it },
                        label = { Text(if (sw) "Tengeneza password (angalau herufi 8)" else "Create password (at least 8 characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassword, onValueChange = { confirmPassword = it },
                        label = { Text(if (sw) "Rudia password" else "Confirm password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = !busy && password.length >= 8 && password == confirmPassword,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        onClick = {
                            busy = true
                            message = ""
                            scope.launch {
                                try {
                                    val (_, session) = client.activateCustomerInvite(inviteToken, password)
                                    onInviteConsumed()
                                    onAuthenticated(session, "customer")
                                } catch (error: Exception) {
                                    message = error.message ?: "Imeshindikana kufungua akaunti."
                                } finally { busy = false }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CloudNavy, contentColor = white)
                    ) { Text(if (busy) { if (sw) "Inafungua akaunti..." else "Creating account..." } else { if (sw) "Fungua Akaunti Yangu" else "Create My Account" }, fontWeight = FontWeight.Bold) }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(2.dp, gold),
                colors = CardDefaults.cardColors(containerColor = white),
                elevation = CardDefaults.cardElevation(defaultElevation = 7.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    Text(
                        if (createLender) { if (sw) "Sajili akaunti ya mkopeshaji" else "Register lender account" } else { if (sw) "Chagua aina ya akaunti" else "Choose account type" },
                        color = CloudNavy, fontSize = 20.sp, fontWeight = FontWeight.Bold
                    )
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(2.dp)
                            .background(androidx.compose.ui.graphics.Color(0xFFE9EAED), androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Button(
                            onClick = { role = "LENDER"; createLender = false; message = "" },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (role == "LENDER") CloudGreen else androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = if (role == "LENDER") white else CloudMuted
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = if (role == "LENDER") 2.dp else 0.dp)
                        ) { Text(if (role == "LENDER") { if (sw) "✓  Mkopeshaji" else "✓  Lender" } else { if (sw) "Mkopeshaji" else "Lender" }, fontWeight = FontWeight.Bold) }
                        Button(
                            onClick = { role = "CUSTOMER"; createLender = false; message = "" },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (role == "CUSTOMER") CloudGreen else androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = if (role == "CUSTOMER") white else CloudMuted
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = if (role == "CUSTOMER") 2.dp else 0.dp)
                        ) { Text(if (role == "CUSTOMER") { if (sw) "✓  Mteja" else "✓  Customer" } else { if (sw) "Mteja" else "Customer" }, fontWeight = FontWeight.Bold) }
                    }

                    if (role == "LENDER" && createLender) {
                        OutlinedTextField(
                            fullName, { fullName = it },
                            label = { Text(if (sw) "Jina kamili" else "Full name") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (role == "LENDER") {
                        OutlinedTextField(
                            value = email, onValueChange = { email = it },
                            label = { Text("Email") },
                            leadingIcon = { Text("✉", color = CloudNavy, fontSize = 19.sp) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
                        )
                    } else {
                        OutlinedTextField(
                            value = customerCode, onValueChange = { customerCode = it.uppercase() },
                            label = { Text(if (sw) "Customer ID ya BREM" else "BREM Customer ID") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
                        )
                    }
                    OutlinedTextField(
                        value = password, onValueChange = { password = it },
                        label = { Text("Password") },
                        leadingIcon = { Text("▣", color = gold, fontSize = 19.sp) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
                    )
                    Button(
                        enabled = !busy && password.length >= 8 &&
                            (if (role == "LENDER") email.contains("@") && (!createLender || fullName.trim().length >= 2)
                             else customerCode.matches(Regex("BRM-[A-F0-9]{8}"))),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        onClick = {
                            busy = true
                            message = ""
                            scope.launch {
                                try {
                                    val session = if (role == "LENDER") {
                                        if (createLender) {
                                            client.registerLender(email, password, fullName)
                                            client.refreshSessionIfNeeded() ?: client.signInLender(email, password)
                                        } else client.signInLender(email, password)
                                    } else client.signInCustomer(customerCode, password)
                                    val user = client.currentUser()
                                    val appMeta = user.optJSONObject("app_metadata") ?: JSONObject()
                                    val actualRole = appMeta.optString("brem_role").ifBlank { "lender" }
                                    if (actualRole != role.lowercase()) {
                                        client.signOut()
                                        throw BremCloudException("Aina ya akaunti haifanani na chaguo lako. Chagua Mkopeshaji au Mteja sahihi.")
                                    }
                                    onAuthenticated(session, actualRole)
                                } catch (error: Exception) {
                                    message = error.message ?: "Imeshindikana kuingia."
                                } finally { busy = false }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CloudNavy, contentColor = white),
                        border = androidx.compose.foundation.BorderStroke(2.dp, gold),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
                    ) {
                        Text(
                            if (busy) { if (sw) "Tafadhali subiri..." else "Please wait..." } else if (role == "LENDER" && createLender) { if (sw) "Fungua Akaunti" else "Create Account" } else { if (sw) "Ingia" else "Sign In" },
                            fontWeight = FontWeight.Bold, fontSize = 17.sp
                        )
                    }
                    if (role == "LENDER" && !createLender) {
                        OutlinedButton(
                            onClick = onGoogleSignIn,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
                        ) { Text(if (sw) "G  Endelea kwa Google / Gmail" else "G  Continue with Google / Gmail", fontWeight = FontWeight.SemiBold) }
                    }
                    if (role == "LENDER") {
                        OutlinedButton(
                            onClick = { createLender = !createLender; message = "" },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CloudGreen)
                        ) {
                            Text(
                                if (createLender) { if (sw) "Nina akaunti tayari — Ingia" else "I already have an account — Sign in" } else { if (sw) "Sina akaunti — Jisajili" else "I do not have an account — Register" },
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = onContinueOffline,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CloudNavy)
                        ) {
                            Text(if (sw) "Endelea bila mtandao (tumia taarifa za simu hii)" else "Continue offline (use data on this phone)", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (busy && googleCallback != null) {
            Spacer(Modifier.height(10.dp))
            CircularProgressIndicator(color = CloudGreen)
        }
        if (message.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
    }
}

@Composable
fun BremCloudRoot(
    database: BremDatabase,
    client: BremCloudClient,
    inviteToken: String?,
    onInviteConsumed: () -> Unit,
    googleCallback: String?,
    onGoogleCallbackConsumed: () -> Unit,
    onGoogleSignIn: () -> Unit,
    darkMode: Boolean,
    onToggleDarkMode: () -> Unit
) {
    val context = LocalContext.current
    val rootScope = rememberCoroutineScope()
    var session by remember { mutableStateOf<BremCloudSession?>(null) }
    var role by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(true) }
    var offlineMode by rememberSaveable { mutableStateOf(false) }
    var accountBlocked by remember { mutableStateOf(false) }

    LaunchedEffect(client) {
        if (client.isConfigured) {
            val restored = client.refreshSessionIfNeeded()
            if (restored != null) {
                try {
                    val user = client.currentUser()
                    val appMeta = user.optJSONObject("app_metadata") ?: JSONObject()
                    val restoredRole = appMeta.optString("brem_role").ifBlank { "lender" }
                    if (restoredRole == "customer") {
                        role = "customer"
                        session = restored
                    } else {
                        val prefs = context.getSharedPreferences("brem_local_tenant", android.content.Context.MODE_PRIVATE)
                        val boundOwner = prefs.getString("lender_user_id", null)
                        if (boundOwner == null) {
                            prefs.edit().putString("lender_user_id", restored.userId).apply()
                            role = "lender"
                            session = restored
                        } else if (boundOwner == restored.userId) {
                            role = "lender"
                            session = restored
                        } else {
                            accountBlocked = true
                        }
                    }
                } catch (_: Exception) {
                    client.signOut()
                }
            }
        }
        checking = false
    }

    if (checking) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text("Inakagua akaunti...", color = CloudMuted)
        }
    } else if (accountBlocked) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text("Kifaa hiki kimefungwa kwa akaunti nyingine ya mkopeshaji.", color = CloudNavy, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Taarifa za ndani za kifaa hiki hazitaonyeshwa kwa akaunti tofauti. Tumia akaunti ya awali ya mkopeshaji kwenye kifaa hiki.", color = CloudMuted)
            Button(onClick = {
                rootScope.launch {
                    client.signOut()
                    accountBlocked = false
                }
            }, modifier = Modifier.fillMaxWidth()) {
                Text("Toka kwenye akaunti hii")
            }
        }
    } else if (session != null && role == "customer") {
        BremCustomerCloudHome(client) {
            rootScope.launch {
                client.signOut()
                session = null
                role = ""
            }
        }
    } else if (session != null && role == "lender") {
        BremLiteStartScreen(
            database = database,
            darkMode = darkMode,
            onToggleDarkMode = onToggleDarkMode,
            cloudClient = client,
            onSignOut = {
                // Local records remain on this installation and stay bound to this lender.
                rootScope.launch {
                    client.signOut()
                    session = null
                    role = ""
                }
            }
        )
    } else if (offlineMode) {
        BremLiteStartScreen(
            database = database,
            darkMode = darkMode,
            onToggleDarkMode = onToggleDarkMode,
            cloudClient = null,
            onSignOut = { offlineMode = false }
        )
    } else if (!client.isConfigured) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("BREM LITE", color = CloudNavy, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("BREM Cloud bado haijaunganishwa.", color = CloudNavy, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                "Taarifa za wateja zitaendelea kuhifadhiwa kwenye simu pekee. Ili kutuma link za mwaliko na kufungua akaunti za wateja, tunahitaji project tofauti ya BREM Supabase. GUNX haitatumika.",
                color = CloudMuted
            )
            if (inviteToken.isNullOrBlank()) {
                Button(onClick = { offlineMode = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Endelea bila mtandao (mkopeshaji pekee)")
                }
            } else {
                Text("Mwaliko huu hauwezi kuamilishwa hadi BREM Cloud iunganishwe.", color = MaterialTheme.colorScheme.error)
            }
        }
    } else {
        BremCloudGate(
            client = client,
            inviteToken = inviteToken,
            onContinueOffline = { offlineMode = true },
            onGoogleSignIn = onGoogleSignIn,
            googleCallback = googleCallback,
            onGoogleCallbackConsumed = onGoogleCallbackConsumed,
            onAuthenticated = { signedIn, signedInRole ->
                session = signedIn
                role = signedInRole
                if (signedInRole == "lender") {
                    val prefs = context.getSharedPreferences("brem_local_tenant", android.content.Context.MODE_PRIVATE)
                    val boundOwner = prefs.getString("lender_user_id", null)
                    if (boundOwner == null) prefs.edit().putString("lender_user_id", signedIn.userId).apply()
                    else if (boundOwner != signedIn.userId) {
                        accountBlocked = true
                        session = null
                        role = ""
                    }
                }
            },
            onInviteConsumed = onInviteConsumed
        )
    }
}

@Composable
fun BremCustomerCloudHome(
    client: BremCloudClient,
    onSignOut: () -> Unit
) {
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var offers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var reviewedChecks by remember { mutableStateOf(setOf<String>()) }
    var receivedChecks by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun refresh() {
        busy = true
        try {
            val account = client.customerAccount()
            profile = account
            val rows: JSONArray = client.customerLoanOffers(account.optString("id"))
            val loadedOffers = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
            offers = loadedOffers
            val customerName = account.optString("full_name", "Mteja")
            val customerCode = account.optString("customer_code", "")
            for (offer in loadedOffers) {
                val loanId = offer.optString("id")
                val terms = offer.optJSONObject("terms_snapshot") ?: JSONObject()
                val dueAt = runCatching {
                    java.time.Instant.parse(terms.optString("due_at")).toEpochMilli()
                }.getOrDefault(0L)
                if (loanId.isBlank() || dueAt <= 0L) continue
                if (offer.optString("status") != "ACCEPTED") {
                    LoanReminderScheduler.cancel(context, "customer", loanId, dueAt)
                    continue
                }
                val totalPayable = terms.optLong("total_payable_minor", 0L)
                val reports = client.customerLoanRepaymentReports(loanId)
                var confirmedTotal = 0L
                for (index in 0 until reports.length()) {
                    val report = reports.optJSONObject(index) ?: continue
                    if (report.optString("status") == "CONFIRMED") {
                        confirmedTotal += report.optLong("amount_minor", 0L)
                    }
                }
                if (totalPayable <= 0L || confirmedTotal >= totalPayable) {
                    LoanReminderScheduler.cancel(context, "customer", loanId, dueAt)
                } else {
                    LoanReminderScheduler.schedule(
                        context, "customer", loanId,
                        terms.optString("customer_name").ifBlank { customerName },
                        terms.optString("customer_code").ifBlank { customerCode },
                        dueAt
                    )
                }
            }
        } catch (error: Exception) {
            message = error.message ?: "Imeshindikana kupakia taarifa."
        } finally { busy = false }
    }
    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("BREM LITE", color = CloudNavy, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            if (profile == null) "Dashibodi ya Mteja" else "Habari, ${profile?.optString("full_name") ?: ""}!",
            color = CloudNavy, fontSize = 23.sp, fontWeight = FontWeight.Bold
        )
        Text("Customer ID: ${profile?.optString("customer_code") ?: "—"}", color = CloudMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { scope.launch { refresh() } }) { Text("Onyesha upya") }
            OutlinedButton(onClick = onSignOut) { Text("Toka") }
        }
        if (busy) CircularProgressIndicator()
        if (offers.isEmpty() && !busy) {
            Text("Bado hakuna ofa ya mkopo iliyotumwa kwenye akaunti yako.", color = CloudMuted)
        }
        offers.forEach { offer ->
            val terms = offer.optJSONObject("terms_snapshot") ?: JSONObject()
            val loanId = offer.optString("id")
            val status = offer.optString("status")
            val principal = terms.optLong("principal_minor")
            val interestBps = terms.optInt("monthly_interest_basis_points")
            val duration = terms.optInt("term_value")
            val unit = terms.optString("term_unit")
            val calculatedTotal = runCatching {
                LoanInterestCalculator.calculate(
                    principal, interestBps, duration, LoanTermUnit.valueOf(unit)
                ).totalPayable
            }.getOrDefault(0L)
            val total = terms.optLong("total_payable_minor", calculatedTotal)
            val totalInterest = terms.optLong("interest_minor", (total - principal).coerceAtLeast(0L))
            Card(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Masharti ya mkopo", color = CloudNavy, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Kiasi: TZS ${"%,d".format(principal)}", color = CloudNavy)
                    Text("Riba kwa mwezi: ${"%.2f".format(interestBps / 100.0)}%", color = CloudNavy)
                    Text("Riba yote: TZS ${"%,d".format(totalInterest)}", color = CloudNavy)
                    Text("Muda: $duration $unit", color = CloudNavy)
                    Text("Jumla ya kulipa: TZS ${"%,d".format(total)}", color = CloudNavy, fontWeight = FontWeight.Bold)
                    Text("Mwisho wa malipo: ${terms.optString("due_at", "—").take(10)}", color = CloudNavy)
                    Text("Simu ya mtoa huduma: ${terms.optString("service_provider_phone", "—")}", color = CloudNavy)
                    Text("Njia ya kupokea fedha: ${terms.optString("disbursement_method", "—")}", color = CloudNavy)
                    if (terms.optString("notes").isNotBlank()) Text("Maelezo: ${terms.optString("notes")}", color = CloudMuted, fontSize = 12.sp)
                    Text("Hali: $status", color = CloudGreen, fontWeight = FontWeight.Bold)
                    if (status == "PENDING_CUSTOMER") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = loanId in reviewedChecks,
                                onCheckedChange = { checked ->
                                    reviewedChecks = if (checked) reviewedChecks + loanId else reviewedChecks - loanId
                                }
                            )
                            Text("Nimekagua na kuelewa kiasi, riba, muda na tarehe ya mwisho.", color = CloudNavy, fontSize = 12.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = loanId in receivedChecks,
                                onCheckedChange = { checked ->
                                    receivedChecks = if (checked) receivedChecks + loanId else receivedChecks - loanId
                                }
                            )
                            Text("Nathibitisha kuwa nimepokea kiasi cha mkopo kilichoonyeshwa.", color = CloudNavy, fontSize = 12.sp)
                        }
                        Button(
                            enabled = loanId in reviewedChecks && loanId in receivedChecks,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                scope.launch {
                                    try {
                                        client.respondToLoanOffer(
                                            loanId,
                                            true,
                                            "Nimekagua masharti na kuthibitisha kupokea kiasi cha mkopo kilichoonyeshwa.",
                                            offer.optString("terms_hash"),
                                            reviewedTerms = true,
                                            confirmedReceivedAmount = true
                                        )
                                        reviewedChecks = reviewedChecks - loanId
                                        receivedChecks = receivedChecks - loanId
                                        message = "Umeikubali ofa. Mkopeshaji amepewa taarifa."
                                        refresh()
                                    } catch (error: Exception) { message = error.message ?: "Imeshindikana." }
                                }
                            }
                        ) { Text("NAKUBALI MASHARTI") }
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                scope.launch {
                                    try {
                                        client.respondToLoanOffer(loanId, false, "Sikubaliani na ofa hii.")
                                        message = "Umeikataa ofa hii."
                                        refresh()
                                    } catch (error: Exception) { message = error.message ?: "Imeshindikana." }
                                }
                            }
                        ) { Text("KATAA OFA") }
                    } else if (status == "ACCEPTED") {
                        Text("Umeshakubali masharti haya. Mabadiliko ya masharti yatahitaji ofa mpya.", color = CloudGreen, fontSize = 12.sp)
                    }
                }
            }
        }
        BremCustomerRepaymentPanel(
            client = client,
            offers = offers,
            onMessage = { message = it },
            onRefresh = { scope.launch { refresh() } }
        )
        if (message.isNotBlank()) Text(message, color = CloudMuted, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
        Text("Akaunti hii inaonyesha taarifa zako pekee.", color = CloudMuted, fontSize = 12.sp)
    }
}