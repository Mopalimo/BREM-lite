package com.brem.lite

import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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

private val CloudGreen = androidx.compose.ui.graphics.Color(0xFF0E8A50)
private val CloudNavy = androidx.compose.ui.graphics.Color(0xFF0A2558)
private val CloudMuted = androidx.compose.ui.graphics.Color(0xFF687789)

@Composable
private fun GoogleMarkIcon() {
    Canvas(Modifier.width(22.dp).height(22.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.19f)
        val inset = stroke.width / 2f
        val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke.width, size.height - stroke.width)
        val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
        drawArc(androidx.compose.ui.graphics.Color(0xFF4285F4), -42f, 82f, false, topLeft, arcSize, style = stroke)
        drawArc(androidx.compose.ui.graphics.Color(0xFFEA4335), 42f, 88f, false, topLeft, arcSize, style = stroke)
        drawArc(androidx.compose.ui.graphics.Color(0xFFFBBC05), 132f, 88f, false, topLeft, arcSize, style = stroke)
        drawArc(androidx.compose.ui.graphics.Color(0xFF34A853), 222f, 82f, false, topLeft, arcSize, style = stroke)
        drawLine(
            color = androidx.compose.ui.graphics.Color(0xFF4285F4),
            start = androidx.compose.ui.geometry.Offset(size.width * 0.52f, size.height * 0.52f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.98f, size.height * 0.52f),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
    }
}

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
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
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
                    throw BremCloudException("Google login hii inaruhusiwa kwa mtoa huduma pekee.")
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

    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFF7F8FA)).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        Image(painter = painterResource(id = R.drawable.brem_logo), contentDescription = "BREM Lite logo", modifier = Modifier.fillMaxWidth().height(176.dp).padding(horizontal = 26.dp), contentScale = ContentScale.Fit)
        Text("BREM LITE", color = CloudNavy, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
        Text(if (sw) "Ingia kwenye akaunti yako" else "Sign in to your account", color = CloudNavy, fontSize = 16.sp)
        Spacer(Modifier.height(20.dp))
        if (!client.isConfigured) {
            Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = white)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (sw) "Akaunti za mtandaoni bado hazijaunganishwa." else "Online accounts are not connected yet.", color = CloudNavy, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(if (sw) "Taarifa zako zitaendelea kuhifadhiwa kwenye simu hii. GUNX haitatumika kuhifadhi taarifa za BREM." else "Your records remain on this phone. GUNX is not used to store BREM data.", color = CloudMuted)
                    Button(onClick = onContinueOffline, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(if (sw) "Endelea bila mtandao" else "Continue offline") }
                }
            }
            return@Column
        }
        if (!inviteToken.isNullOrBlank()) {
            Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), border = BorderStroke(1.5.dp, CloudGreen), colors = CardDefaults.cardColors(containerColor = white), elevation = CardDefaults.cardElevation(5.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (sw) "Karibu BREM Lite" else "Welcome to BREM Lite", color = CloudNavy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(if (sw) "Tengeneza password yako binafsi. Usimpe mtu mwingine password hii." else "Create your personal password. Do not share it with anyone.", color = CloudMuted)
                    OutlinedTextField(password, { password = it }, label = { Text(if (sw) "Tengeneza password (angalau herufi 8)" else "Create password (at least 8 characters)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(confirmPassword, { confirmPassword = it }, label = { Text(if (sw) "Rudia password" else "Confirm password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !busy && password.length >= 8 && password == confirmPassword, modifier = Modifier.fillMaxWidth().height(54.dp), onClick = {
                        busy = true
                        scope.launch {
                            try { val (_, session) = client.activateCustomerInvite(inviteToken, password); onInviteConsumed(); onAuthenticated(session, "customer") }
                            catch (error: Exception) { message = error.message ?: "Imeshindikana kufungua akaunti." }
                            finally { busy = false }
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = CloudNavy, contentColor = white)) { Text(if (sw) "Fungua Akaunti Yangu" else "Create My Account", fontWeight = FontWeight.Bold) }
                }
            }
        } else {
            Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(25.dp), border = BorderStroke(1.6.dp, Brush.horizontalGradient(listOf(CloudGreen, gold))), colors = CardDefaults.cardColors(containerColor = white), elevation = CardDefaults.cardElevation(8.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color(0xFFF0F1F4), androidx.compose.foundation.shape.RoundedCornerShape(28.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { role = "LENDER"; createLender = false; message = "" }, modifier = Modifier.weight(1f).height(46.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), colors = ButtonDefaults.buttonColors(containerColor = if (role == "LENDER") CloudGreen else androidx.compose.ui.graphics.Color.Transparent, contentColor = if (role == "LENDER") white else CloudMuted), elevation = ButtonDefaults.buttonElevation(defaultElevation = if (role == "LENDER") 2.dp else 0.dp)) { Text(if (role == "LENDER") "✓  Mtoa huduma" else if (sw) "Mtoa huduma" else "Service provider", fontWeight = FontWeight.Bold) }
                        Button(onClick = { role = "CUSTOMER"; createLender = false; message = "" }, modifier = Modifier.weight(1f).height(46.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), colors = ButtonDefaults.buttonColors(containerColor = if (role == "CUSTOMER") CloudGreen else androidx.compose.ui.graphics.Color.Transparent, contentColor = if (role == "CUSTOMER") white else CloudMuted), elevation = ButtonDefaults.buttonElevation(defaultElevation = if (role == "CUSTOMER") 2.dp else 0.dp)) { Text(if (role == "CUSTOMER") "✓  Mpokea huduma" else if (sw) "Mpokea huduma" else "Service recipient", fontWeight = FontWeight.Bold) }
                    }
                    if (role == "LENDER" && createLender) OutlinedTextField(fullName, { fullName = it }, label = { Text(if (sw) "Jina kamili" else "Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
                    if (role == "LENDER") OutlinedTextField(email, { email = it }, label = { Text("Email") }, leadingIcon = { Icon(Icons.Default.Email, null, tint = CloudNavy) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
                    else OutlinedTextField(customerCode, { customerCode = it.uppercase() }, label = { Text(if (sw) "Customer ID ya BREM" else "BREM Customer ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, leadingIcon = { Icon(Icons.Default.Lock, null, tint = gold) }, trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (sw) "Onyesha password" else "Show password", tint = CloudNavy) } }, visualTransformation = if (passwordVisible) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
                    Button(enabled = !busy && password.length >= 8 && (if (role == "LENDER") email.contains("@") && (!createLender || fullName.trim().length >= 2) else customerCode.matches(Regex("BRM-[A-F0-9]{8}"))), modifier = Modifier.fillMaxWidth().height(56.dp), onClick = {
                        busy = true; message = ""
                        scope.launch {
                            try {
                                val session = if (role == "LENDER") { if (createLender) { client.registerLender(email, password, fullName); client.refreshSessionIfNeeded() ?: client.signInLender(email, password) } else client.signInLender(email, password) } else client.signInCustomer(customerCode, password)
                                val user = client.currentUser()
                                val appMeta = user.optJSONObject("app_metadata") ?: JSONObject()
                                val actualRole = appMeta.optString("brem_role").ifBlank { "lender" }
                                if (actualRole != role.lowercase()) { client.signOut(); throw BremCloudException("Aina ya akaunti haifanani na chaguo lako. Chagua Mtoa huduma au Mpokea huduma sahihi.") }
                                onAuthenticated(session, actualRole)
                            } catch (error: Exception) { message = error.message ?: "Imeshindikana kuingia." }
                            finally { busy = false }
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = CloudNavy, contentColor = white), border = BorderStroke(2.dp, gold), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp)) {
                        Text(if (busy) { if (sw) "Tafadhali subiri..." else "Please wait..." } else if (role == "LENDER" && createLender) { if (sw) "Fungua Akaunti" else "Create Account" } else if (sw) "Ingia" else "Sign In", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    if (role == "LENDER" && !createLender) OutlinedButton(
                        onClick = onGoogleSignIn,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CloudNavy)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            GoogleMarkIcon()
                            Text(if (sw) "Endelea kwa Google / Gmail" else "Continue with Google / Gmail", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (role == "LENDER") {
                        OutlinedButton(onClick = { createLender = !createLender; message = "" }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp), border = BorderStroke(1.5.dp, CloudGreen), colors = ButtonDefaults.outlinedButtonColors(contentColor = CloudGreen)) { Text(if (createLender) { if (sw) "Nina akaunti tayari — Ingia" else "I already have an account — Sign in" } else { if (sw) "Sina akaunti — Jisajili" else "I do not have an account — Register" }, fontWeight = FontWeight.Bold) }
                        OutlinedButton(onClick = onContinueOffline, modifier = Modifier.fillMaxWidth().height(52.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(15.dp), border = BorderStroke(1.5.dp, CloudNavy), colors = ButtonDefaults.outlinedButtonColors(contentColor = CloudNavy)) { Text(if (sw) "Endelea bila mtandao (tumia taarifa za simu hii)" else "Continue offline (use data on this phone)", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
        if (busy && googleCallback != null) { Spacer(Modifier.height(10.dp)); CircularProgressIndicator(color = CloudGreen) }
        if (message.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
        Spacer(Modifier.height(14.dp))
        Text("BREM Lite v1.0", color = CloudMuted, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(76.dp)) {
            val w = size.width
            val h = size.height
            val goldWave = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, h * 0.12f)
                cubicTo(w * 0.20f, h * 0.48f, w * 0.36f, h * 0.88f, w * 0.52f, h * 0.82f)
                lineTo(w * 0.52f, h * 0.91f)
                cubicTo(w * 0.34f, h * 0.98f, w * 0.16f, h * 0.56f, 0f, h * 0.22f)
                close()
            }
            val greenWave = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.50f, h * 0.82f)
                cubicTo(w * 0.70f, h * 0.88f, w * 0.84f, h * 0.40f, w, h * 0.10f)
                lineTo(w, h * 0.25f)
                cubicTo(w * 0.84f, h * 0.53f, w * 0.69f, h * 0.98f, w * 0.50f, h * 0.91f)
                close()
            }
            val navyWave = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, h * 0.22f)
                cubicTo(w * 0.20f, h * 0.58f, w * 0.36f, h * 0.96f, w * 0.52f, h * 0.91f)
                cubicTo(w * 0.72f, h * 0.98f, w * 0.85f, h * 0.53f, w, h * 0.25f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(goldWave, color = androidx.compose.ui.graphics.Color(0xFFC99A2E))
            drawPath(greenWave, color = CloudGreen)
            drawPath(navyWave, color = CloudNavy)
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
                    if (restoredRole !in listOf("customer", "lender")) {
                        client.signOut()
                    } else if (restoredRole == "customer") {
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
            Text("Kifaa hiki kimefungwa kwa akaunti nyingine ya mtoa huduma.", color = CloudNavy, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Taarifa za ndani za kifaa hiki hazitaonyeshwa kwa akaunti tofauti. Tumia akaunti ya awali ya mtoa huduma kwenye kifaa hiki.", color = CloudMuted)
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
                    Text("Endelea bila mtandao (mtoa huduma pekee)")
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
fun BremCustomerCloudHome(client: BremCloudClient, onSignOut: () -> Unit) {
    val navy = androidx.compose.ui.graphics.Color(0xFF071B3A)
    val ocean = androidx.compose.ui.graphics.Color(0xFF123D78)
    val emerald = androidx.compose.ui.graphics.Color(0xFF0E8A50)
    val gold = androidx.compose.ui.graphics.Color(0xFFD4AF37)
    val milk = androidx.compose.ui.graphics.Color(0xFFF4F7FC)
    val grey = androidx.compose.ui.graphics.Color(0xFFE9EEF5)
    val ink = androidx.compose.ui.graphics.Color(0xFF17263D)
    val muted = androidx.compose.ui.graphics.Color(0xFF64748B)
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var offers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var confirmedByLoan by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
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
            val loaded = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
            offers = loaded
            val totals = mutableMapOf<String, Long>()
            val customerName = account.optString("full_name", "Mteja")
            val customerCode = account.optString("customer_code", "")
            for (offer in loaded) {
                val id = offer.optString("id")
                val terms = offer.optJSONObject("terms_snapshot") ?: JSONObject()
                if (id.isBlank()) continue
                val reports = client.customerLoanRepaymentReports(id)
                var confirmed = 0L
                for (index in 0 until reports.length()) {
                    val report = reports.optJSONObject(index) ?: continue
                    if (report.optString("status") == "CONFIRMED") confirmed += report.optLong("amount_minor", 0L)
                }
                totals[id] = confirmed
                val dueAt = runCatching { java.time.Instant.parse(terms.optString("due_at")).toEpochMilli() }.getOrDefault(0L)
                if (dueAt <= 0L) continue
                if (offer.optString("status") != "ACCEPTED") {
                    LoanReminderScheduler.cancel(context, "customer", id, dueAt)
                } else {
                    val principal = terms.optLong("principal_minor", 0L)
                    val calculatedPayable = runCatching {
                        LoanInterestCalculator.calculate(principal, terms.optInt("monthly_interest_basis_points"),
                            terms.optInt("term_value"), LoanTermUnit.valueOf(terms.optString("term_unit"))).totalPayable
                    }.getOrDefault(principal)
                    val storedPayable = terms.optLong("total_payable_minor", 0L)
                    val payable = storedPayable.takeIf { it > 0L } ?: calculatedPayable
                    if (payable <= 0L || confirmed >= payable) LoanReminderScheduler.cancel(context, "customer", id, dueAt)
                    else LoanReminderScheduler.schedule(context, "customer", id,
                        terms.optString("customer_name").ifBlank { customerName },
                        terms.optString("customer_code").ifBlank { customerCode }, dueAt)
                }
            }
            confirmedByLoan = totals
        } catch (error: Exception) {
            message = error.message ?: "Imeshindikana kupakia taarifa."
        } finally { busy = false }
    }
    LaunchedEffect(Unit) { refresh() }

    val accepted = offers.filter { it.optString("status") == "ACCEPTED" }
    val principalTotal = accepted.sumOf { (it.optJSONObject("terms_snapshot") ?: JSONObject()).optLong("principal_minor", 0L) }
    val payableTotal = accepted.sumOf { offer ->
        val t = offer.optJSONObject("terms_snapshot") ?: JSONObject()
        val principal = t.optLong("principal_minor", 0L)
        val calculated = runCatching { LoanInterestCalculator.calculate(principal, t.optInt("monthly_interest_basis_points"),
            t.optInt("term_value"), LoanTermUnit.valueOf(t.optString("term_unit"))).totalPayable }.getOrDefault(principal)
        t.optLong("total_payable_minor", 0L).takeIf { it > 0L } ?: calculated
    }
    val paidTotal = accepted.sumOf { confirmedByLoan[it.optString("id")] ?: 0L }
    val remaining = (payableTotal - paidTotal).coerceAtLeast(0L)
    val interestTotal = (payableTotal - principalTotal).coerceAtLeast(0L)
    fun money(value: Long) = "TSh " + "%,d".format(value)

    Column(Modifier.fillMaxSize().background(navy).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Image(painter = painterResource(id = R.drawable.brem_logo), contentDescription = "BREM Lite",
                    modifier = Modifier.width(74.dp).height(48.dp), contentScale = ContentScale.Fit)
                Column {
                    Text("BREM LITE", color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("USIMAMIZI WA HUDUMA", color = gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                OutlinedButton(onClick = { scope.launch { refresh() } }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)) {
                    Text(if (busy) "..." else "↻", color = androidx.compose.ui.graphics.Color.White)
                }
                OutlinedButton(onClick = onSignOut, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)) {
                    Text("Toka", color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("KARIBU TENA", color = androidx.compose.ui.graphics.Color(0xFFAFC5E2), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Habari, " + (profile?.optString("full_name")?.takeIf { it.isNotBlank() } ?: "Mteja"),
                color = androidx.compose.ui.graphics.Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("ID: " + (profile?.optString("customer_code")?.takeIf { it.isNotBlank() } ?: "—"), color = gold, fontSize = 11.sp)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(ocean, navy)), androidx.compose.foundation.shape.RoundedCornerShape(23.dp))
            .padding(19.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("SALIO LA HUDUMA YAKO", color = androidx.compose.ui.graphics.Color(0xFFDCE8F8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("◈", color = gold, fontSize = 22.sp)
            }
            Text(money(remaining), color = androidx.compose.ui.graphics.Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text("Kiasi kilichobaki kurejeshwa kwa mtoa huduma", color = androidx.compose.ui.graphics.Color(0xFFC5D8F0), fontSize = 11.sp)
            androidx.compose.material3.HorizontalDivider(color = androidx.compose.ui.graphics.Color(0xFF42618D))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Mtoa huduma", color = androidx.compose.ui.graphics.Color(0xFFC5D8F0), fontSize = 10.sp)
                    Text(accepted.firstOrNull()?.optJSONObject("terms_snapshot")?.optString("service_provider_phone")?.takeIf { it.isNotBlank() } ?: "—",
                        color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Hali ya huduma", color = androidx.compose.ui.graphics.Color(0xFFC5D8F0), fontSize = 10.sp)
                    Text(if (accepted.isEmpty()) "Hakuna deni" else "Inaendelea", color = gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Muhtasari wa taarifa zako", color = androidx.compose.ui.graphics.Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            val metrics = listOf(
                Triple("Kiasi ulichopokea", money(principalTotal), ocean),
                Triple("Jumla uliyorejesha", money(paidTotal), emerald),
                Triple("Riba iliyokubaliwa", money(interestTotal), gold),
                Triple("Malipo yaliyobaki", money(remaining), ocean)
            )
            metrics.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { item ->
                        Card(Modifier.weight(1f), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = milk), elevation = CardDefaults.cardElevation(1.dp)) {
                            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("●", color = item.third, fontSize = 14.sp)
                                Text(item.first, color = muted, fontSize = 10.sp)
                                Text(item.second, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 7.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = emerald)) {
            Row(Modifier.fillMaxWidth().padding(15.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Ripoti malipo", color = androidx.compose.ui.graphics.Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Wasilisha taarifa ya malipo kwa mtoa huduma", color = androidx.compose.ui.graphics.Color(0xFFD9F5E9), fontSize = 10.sp)
                }
                Text("➜", color = gold, fontSize = 22.sp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Huduma za akaunti", color = androidx.compose.ui.graphics.Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = milk)) {
                Column {
                    listOf(
                        Triple("▤", "Makubaliano ya huduma", "Angalia kiasi, riba na masharti"),
                        Triple("▣", "Risiti zangu", "Malipo yaliyothibitishwa"),
                        Triple("◷", "Historia ya marejesho", "Rekodi za malipo yako"),
                        Triple("♙", "Taarifa za mtoa huduma", "Mawasiliano ya anayekuhudumia")
                    ).forEachIndexed { index, item ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            androidx.compose.foundation.layout.Box(Modifier.background(grey, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp)) {
                                Text(item.first, color = ocean, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.second, color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.third, color = muted, fontSize = 10.sp)
                            }
                            Text("›", color = ocean, fontSize = 22.sp)
                        }
                        if (index != 3) androidx.compose.material3.HorizontalDivider(color = grey)
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 7.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = ocean)) {
            Row(Modifier.fillMaxWidth().padding(15.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("◷", color = gold, fontSize = 23.sp)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Kikumbusho cha marejesho", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Utapokea taarifa siku 3 kabla ya tarehe ya marejesho.", color = androidx.compose.ui.graphics.Color(0xFFDCE8F8), fontSize = 10.sp)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Makubaliano yako", color = androidx.compose.ui.graphics.Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (busy) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(color = gold) }
            if (offers.isEmpty() && !busy) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = milk), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("—", color = ocean, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text("Bado hakuna taarifa za huduma", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Mtoa huduma akikuandikisha, makubaliano yako yataonekana hapa.", color = muted, fontSize = 11.sp)
                    }
                }
            }
        }
        offers.forEach { offer ->
            val terms = offer.optJSONObject("terms_snapshot") ?: JSONObject()
            val loanId = offer.optString("id")
            val status = offer.optString("status")
            val principal = terms.optLong("principal_minor")
            val interestBps = terms.optInt("monthly_interest_basis_points")
            val duration = terms.optInt("term_value")
            val unit = terms.optString("term_unit")
            val calculated = runCatching { LoanInterestCalculator.calculate(principal, interestBps, duration, LoanTermUnit.valueOf(unit)).totalPayable }.getOrDefault(principal)
            val total = terms.optLong("total_payable_minor", calculated)
            val interest = terms.optLong("interest_minor", (total - principal).coerceAtLeast(0L))
            Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = milk)) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Makubaliano ya huduma", color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(status.replace('_', ' '), color = emerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Kiasi kilichokubaliwa: " + money(principal), color = ink, fontSize = 12.sp)
                    Text("Riba kwa mwezi: " + "%.2f".format(interestBps / 100.0) + "%", color = muted, fontSize = 11.sp)
                    Text("Riba yote: " + money(interest), color = ink, fontSize = 12.sp)
                    Text("Muda: " + duration + " " + unit, color = muted, fontSize = 11.sp)
                    Text("Jumla ya kurejesha: " + money(total), color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("Mwisho wa malipo: " + terms.optString("due_at", "—").take(10), color = muted, fontSize = 11.sp)
                    Text("Mawasiliano ya mtoa huduma: " + terms.optString("service_provider_phone", "—"), color = muted, fontSize = 11.sp)
                    if (terms.optString("notes").isNotBlank()) Text("Maelezo: " + terms.optString("notes"), color = muted, fontSize = 11.sp)
                    if (status == "PENDING_CUSTOMER") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = loanId in reviewedChecks, onCheckedChange = { checked ->
                                reviewedChecks = if (checked) reviewedChecks + loanId else reviewedChecks - loanId
                            })
                            Text("Nimekagua na kuelewa kiasi, riba, muda na tarehe.", color = ink, fontSize = 11.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = loanId in receivedChecks, onCheckedChange = { checked ->
                                receivedChecks = if (checked) receivedChecks + loanId else receivedChecks - loanId
                            })
                            Text("Nathibitisha kupokea kiasi kilichoonyeshwa.", color = ink, fontSize = 11.sp)
                        }
                        Button(enabled = loanId in reviewedChecks && loanId in receivedChecks, modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                scope.launch {
                                    try {
                                        client.respondToLoanOffer(loanId, true,
                                            "Nimekagua masharti na kuthibitisha kupokea kiasi kilichoonyeshwa.",
                                            offer.optString("terms_hash"), reviewedTerms = true, confirmedReceivedAmount = true)
                                        reviewedChecks = reviewedChecks - loanId
                                        receivedChecks = receivedChecks - loanId
                                        message = "Umekubali makubaliano. Mtoa huduma amepewa taarifa."
                                        refresh()
                                    } catch (error: Exception) { message = error.message ?: "Imeshindikana." }
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = emerald)
                        ) { Text("NAKUBALI MAKUBALIANO") }
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                            scope.launch {
                                try {
                                    client.respondToLoanOffer(loanId, false, "Sikubaliani na makubaliano haya.")
                                    message = "Umekataa makubaliano haya."
                                    refresh()
                                } catch (error: Exception) { message = error.message ?: "Imeshindikana." }
                            }
                        }) { Text("KATAA MAKUBALIANO") }
                    } else if (status == "ACCEPTED") {
                        Text("Umekubali makubaliano haya. Mabadiliko yatahitaji makubaliano mapya.", color = emerald, fontSize = 11.sp)
                    }
                }
            }
        }
        Text("Ripoti na historia ya marejesho", color = androidx.compose.ui.graphics.Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        BremCustomerRepaymentPanel(client = client, offers = offers, onMessage = { message = it }, onRefresh = { scope.launch { refresh() } })
        if (message.isNotBlank()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = grey), shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                Text(message, Modifier.padding(13.dp), color = ink, fontSize = 12.sp)
            }
        }
        Text("BREM LITE hurahisisha usimamizi na ufuatiliaji wa huduma kati yako na mtoa huduma. Haitoi wala kufadhili mikopo.",
            color = androidx.compose.ui.graphics.Color(0xFFAFC5E2), fontSize = 10.sp)
        Text("YOUR SERVICE • YOUR RECORDS • YOUR PRIVACY", Modifier.fillMaxWidth(), color = gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
    }
}
