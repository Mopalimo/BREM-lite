package com.brem.lite

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import com.brem.lite.BremLiteApplication
import com.brem.lite.data.cloud.BremCloudClient
import com.brem.lite.data.cloud.BremCloudException
import com.brem.lite.data.cloud.RepaymentOutboxScheduler
import com.brem.lite.data.cloud.RepaymentOutboxWorker
import com.brem.lite.data.local.RepaymentOutboxEntity
import com.brem.lite.data.local.BremDatabase
import com.brem.lite.data.cloud.syncCloudRepaymentReports
import com.brem.lite.data.local.LoanInterestCalculator
import com.brem.lite.data.local.LoanTermUnit
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.io.IOException

private val RepayMethods = listOf("CASH", "MPESA", "AIRTEL_MONEY", "TIGO_PESA", "HALOPESA", "OTHER")

private fun JSONArray.toObjectList(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }

private fun isRetryableCloudFailure(error: Exception): Boolean =
    error is IOException || ((error as? BremCloudException)?.httpCode?.let {
        it >= 500 || it == 408 || it == 425 || it == 429
    } == true)

private suspend fun enqueueRepaymentForSync(
    context: Context,
    ownerUserId: String,
    requestId: String,
    operation: String,
    payload: JSONObject
) {
    val database = (context.applicationContext as BremLiteApplication).database
    database.repaymentOutboxDao().enqueue(
        RepaymentOutboxEntity(
            requestId = requestId,
            operation = operation,
            ownerUserId = ownerUserId,
            payloadJson = payload.toString()
        )
    )
    RepaymentOutboxScheduler.enqueue(context)
}

@Composable
fun BremCustomerRepaymentPanel(
    client: BremCloudClient,
    offers: List<JSONObject>,
    onMessage: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val accepted = offers.filter { it.optString("status") == "ACCEPTED" }
    var selectedLoan by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("CASH") }
    var reference by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var requestId by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var requestFingerprint by rememberSaveable { mutableStateOf("") }
    var requestPaidAtIso by rememberSaveable { mutableStateOf("") }
    var history by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var historyLoanId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(accepted) {
        if (accepted.none { it.optString("id") == selectedLoan }) {
            selectedLoan = accepted.firstOrNull()?.optString("id").orEmpty()
        }
    }
    LaunchedEffect(selectedLoan) {
        val loanId = selectedLoan
        history = emptyList()
        historyLoanId = loanId
        if (loanId.isNotBlank()) {
            runCatching { client.repaymentHistoryForLoan(loanId).toObjectList() }
                .onSuccess { rows ->
                    if (selectedLoan == loanId) {
                        history = rows
                        historyLoanId = loanId
                    }
                }
                .onFailure {
                    if (selectedLoan == loanId) {
                        history = emptyList()
                        onMessage(it.message ?: "Imeshindikana kupakia historia ya malipo.")
                    }
                }
        }
    }

    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Ripoti malipo yangu", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (accepted.isEmpty()) {
                Text("Utawasilisha ripoti baada ya kukubali ofa ya mkopo.")
            } else {
                accepted.forEach { offer ->
                    val terms = offer.optJSONObject("terms_snapshot") ?: JSONObject()
                    FilterChip(
                        selected = selectedLoan == offer.optString("id"),
                        onClick = { selectedLoan = offer.optString("id") },
                        label = { Text("${terms.optString("customer_code", "Mkopo")} • TZS ${"%,d".format(terms.optLong("principal_minor"))}") }
                    )
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it.filter(Char::isDigit) },
                    label = { Text("Kiasi ulicholipa (TZS)") }, modifier = Modifier.fillMaxWidth()
                )
                Text("Njia ya malipo", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    RepayMethods.take(3).forEach { value ->
                        FilterChip(selected = method == value, onClick = { method = value }, label = { Text(value, fontSize = 10.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    RepayMethods.drop(3).forEach { value ->
                        FilterChip(selected = method == value, onClick = { method = value }, label = { Text(value, fontSize = 10.sp) })
                    }
                }
                OutlinedTextField(
                    value = reference, onValueChange = { reference = it },
                    label = { Text("Namba ya muamala (kwa malipo ya simu)") }, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("Maelezo / ushahidi wa malipo") }, modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !busy && amount.toLongOrNull()?.let { it > 0 } == true &&
                        (method == "CASH" || reference.isNotBlank()),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        scope.launch {
                            var ownerUserId = ""
                            try {
                                ownerUserId = client.cachedSessionUserId().orEmpty()
                                val loanId = selectedLoan
                                val submittedAmount = amount.toLong()
                                val fingerprint = listOf(loanId, submittedAmount.toString(), method, reference.trim(), note.trim()).joinToString("|")
                                if (fingerprint != requestFingerprint) {
                                    requestId = java.util.UUID.randomUUID().toString()
                                    requestFingerprint = fingerprint
                                    requestPaidAtIso = Instant.now().toString()
                                }
                                client.submitRepaymentReport(
                                    loanId = loanId,
                                    amountMinor = submittedAmount,
                                    paidAtIso = requestPaidAtIso,
                                    paymentMethod = method,
                                    transactionReference = reference.trim(),
                                    note = note.trim(),
                                    clientRequestId = requestId
                                )
                                amount = ""; reference = ""; note = ""
                                requestId = java.util.UUID.randomUUID().toString()
                                requestFingerprint = ""
                                requestPaidAtIso = ""
                                runCatching { client.repaymentHistoryForLoan(loanId).toObjectList() }
                                    .onSuccess { rows ->
                                        if (selectedLoan == loanId) {
                                            history = rows
                                            historyLoanId = loanId
                                        }
                                    }
                                onRefresh()
                                onMessage("Ripoti ya malipo imetumwa. Salio halitapungua hadi mtoa huduma athibitishe.")
                            } catch (error: Exception) {
                                if (ownerUserId.isNotBlank() && isRetryableCloudFailure(error)) {
                                    val loanId = selectedLoan
                                    val submittedAmount = amount.toLongOrNull()
                                    if (submittedAmount != null && submittedAmount > 0L && requestPaidAtIso.isNotBlank()) {
                                        enqueueRepaymentForSync(
                                            context = context,
                                            ownerUserId = ownerUserId,
                                            requestId = requestId,
                                            operation = RepaymentOutboxWorker.OP_CUSTOMER_REPORT,
                                            payload = JSONObject()
                                                .put("loan_id", loanId)
                                                .put("amount_minor", submittedAmount)
                                                .put("paid_at", requestPaidAtIso)
                                                .put("payment_method", method)
                                                .put("transaction_reference", reference.trim())
                                                .put("note", note.trim())
                                        )
                                        amount = ""; reference = ""; note = ""
                                        requestId = java.util.UUID.randomUUID().toString()
                                        requestFingerprint = ""
                                        requestPaidAtIso = ""
                                        onMessage("Mtandao haupatikani. Ripoti imehifadhiwa kwenye simu na itatumwa mtandao utakaporudi.")
                                    } else {
                                        onMessage(error.message ?: "Imeshindikana kutuma ripoti.")
                                    }
                                } else {
                                    onMessage(error.message ?: "Imeshindikana kutuma ripoti.")
                                }
                            } finally { busy = false }
                        }
                    }
                ) { Text(if (busy) "Inatuma..." else "Wasilisha ripoti ya malipo") }
            }
            val selectedOffer = accepted.firstOrNull { it.optString("id") == selectedLoan }
            val terms = selectedOffer?.optJSONObject("terms_snapshot") ?: JSONObject()
            val principal = terms.optLong("principal_minor")
            val calculatedTotal = runCatching {
                LoanInterestCalculator.calculate(
                    principal,
                    terms.optInt("monthly_interest_basis_points"),
                    terms.optInt("term_value"),
                    LoanTermUnit.valueOf(terms.optString("term_unit"))
                ).totalPayable
            }.getOrDefault(0L)
            // Older or incomplete snapshots may omit the stored total or contain zero.
            val storedTotal = terms.optLong("total_payable_minor", 0L)
            val totalPayable = storedTotal.takeIf { it > 0L } ?: calculatedTotal
            // Never apply rows from a previously selected loan to this loan's balance.
            val selectedHistory = if (historyLoanId == selectedLoan) history else emptyList()
            val confirmedPaid = selectedHistory.filter { it.optString("status") == "CONFIRMED" }
                .sumOf { it.optLong("amount_minor") }
            val remaining = (totalPayable - confirmedPaid).coerceAtLeast(0L)
            if (selectedOffer != null) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Muhtasari wa deni", fontWeight = FontWeight.Bold)
                        Text("Jumla ya kulipa: TZS ${"%,d".format(totalPayable)}")
                        Text("Malipo yaliyothibitishwa: TZS ${"%,d".format(confirmedPaid)}")
                        Text("Salio lililobaki: TZS ${"%,d".format(remaining)}", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Historia ya malipo", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val loanId = selectedLoan
                                history = emptyList()
                                historyLoanId = loanId
                                val refreshedHistory = if (loanId.isNotBlank()) client.repaymentHistoryForLoan(loanId).toObjectList() else emptyList()
                                if (selectedLoan == loanId) {
                                    history = refreshedHistory
                                    historyLoanId = loanId
                                }
                                onRefresh()
                                onMessage("Taarifa za malipo zimesasishwa.")
                            } catch (error: Exception) {
                                onMessage(error.message ?: "Imeshindikana kusasisha historia.")
                            } finally { busy = false }
                        }
                    }
                ) { Text("Sasisha") }
            }
            if (selectedHistory.isEmpty()) Text("Bado hakuna ripoti za malipo.")
            selectedHistory.forEach { row ->
                val status = row.optString("status")
                val statusLabel = when (status) {
                    "PENDING" -> "Inasubiri uthibitisho"
                    "CONFIRMED" -> "Imethibitishwa"
                    "DECLINED" -> "Imekataliwa"
                    else -> status
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("TZS ${"%,d".format(row.optLong("amount_minor"))} • $statusLabel", fontWeight = FontWeight.Bold)
                        Text("Tarehe ya malipo: ${row.optString("reported_paid_at").take(10)}")
                        Text("Njia: ${row.optString("payment_method")}")
                        if (row.optString("transaction_reference").isNotBlank()) {
                            Text("Namba ya muamala: ${row.optString("transaction_reference")}")
                        }
                        if (status == "CONFIRMED") {
                            Text("RISITI YA BREM • #${row.optString("id").take(8).uppercase()}", fontWeight = FontWeight.Bold)
                            Text("Malipo haya yamekubaliwa na mtoa huduma.", fontSize = 12.sp)
                        }
                        if (row.optString("reviewer_note").isNotBlank()) Text("Maelezo: ${row.optString("reviewer_note")}", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun BremCloudLenderRepaymentPanel(database: BremDatabase, client: BremCloudClient?) {
    val context = LocalContext.current
    if (client == null) {
        Text("Unganisha BREM Cloud ili kusawazisha marejesho.")
        return
    }
    var offers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var pending by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var history by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var historyLoanId by remember { mutableStateOf("") }
    var selectedLoan by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("CASH") }
    var reference by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var requestId by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var requestFingerprint by rememberSaveable { mutableStateOf("") }
    var requestPaidAtIso by rememberSaveable { mutableStateOf("") }
    var reviewerNotes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    suspend fun refresh() {
        busy = true
        try {
            offers = client.lenderLoanOffers().toObjectList()
            pending = client.lenderPendingRepaymentReports().toObjectList()
            syncCloudRepaymentReports(database, client)
            if (offers.none { it.optString("id") == selectedLoan }) {
                selectedLoan = offers.firstOrNull { it.optString("status") == "ACCEPTED" }?.optString("id").orEmpty()
            }
            val loanId = selectedLoan
            history = emptyList()
            historyLoanId = loanId
            val loadedHistory = if (loanId.isNotBlank()) client.repaymentHistoryForLoan(loanId).toObjectList() else emptyList()
            if (selectedLoan == loanId) {
                history = loadedHistory
                historyLoanId = loanId
            }
            message = ""
        } catch (error: Exception) {
            message = error.message ?: "Imeshindikana kupakia marejesho ya cloud."
        } finally { busy = false }
    }
    LaunchedEffect(client) { refresh() }
    LaunchedEffect(selectedLoan) {
        val loanId = selectedLoan
        history = emptyList()
        historyLoanId = loanId
        if (loanId.isNotBlank()) {
            runCatching { client.repaymentHistoryForLoan(loanId).toObjectList() }
                .onSuccess { rows ->
                    if (selectedLoan == loanId) {
                        history = rows
                        historyLoanId = loanId
                    }
                }
                .onFailure {
                    if (selectedLoan == loanId) {
                        history = emptyList()
                        message = it.message ?: "Imeshindikana kupakia historia."
                    }
                }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Marejesho ya Cloud", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = { scope.launch { refresh() } }, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Inasasisha..." else "Sasisha taarifa")
        }
        Text("Ripoti za wateja zinazosubiri", fontWeight = FontWeight.Bold)
        if (pending.isEmpty()) Text("Hakuna ripoti zinazosubiri.")
        pending.forEach { report ->
            val offer = offers.firstOrNull { it.optString("id") == report.optString("loan_id") }
            val terms = offer?.optJSONObject("terms_snapshot") ?: JSONObject()
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(terms.optString("customer_name", "Mteja"), fontWeight = FontWeight.Bold)
                    Text("TZS ${"%,d".format(report.optLong("amount_minor"))} • ${report.optString("payment_method")}")
                    Text("Tarehe: ${report.optString("reported_paid_at").take(10)}")
                    if (report.optString("transaction_reference").isNotBlank()) Text("Ref: ${report.optString("transaction_reference")}")
                    if (report.optString("note").isNotBlank()) Text(report.optString("note"))
                    OutlinedTextField(
                        value = reviewerNotes[report.optString("id")].orEmpty(),
                        onValueChange = { reviewerNotes = reviewerNotes + (report.optString("id") to it) },
                        label = { Text("Maelezo ya mtoa huduma") }, modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        client.reviewRepaymentReport(report.optString("id"), true, reviewerNotes[report.optString("id")].orEmpty())
                                        message = "Malipo yamethibitishwa na salio limesasishwa."
                                        refresh()
                                    } catch (error: Exception) { message = error.message ?: "Imeshindikana kuthibitisha." }
                                    finally { busy = false }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Thibitisha") }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        client.reviewRepaymentReport(report.optString("id"), false, reviewerNotes[report.optString("id")].orEmpty())
                                        message = "Ripoti imekataliwa; salio halijabadilika."
                                        refresh()
                                    } catch (error: Exception) { message = error.message ?: "Imeshindikana kukataa." }
                                    finally { busy = false }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Kataa") }
                    }
                }
            }
        }

        Text("Rekodi malipo yaliyopokelewa", fontWeight = FontWeight.Bold)
        val accepted = offers.filter { it.optString("status") == "ACCEPTED" }
        if (accepted.isEmpty()) Text("Hakuna mkopo uliokubaliwa kwenye cloud.")
        accepted.forEach { offer ->
            val terms = offer.optJSONObject("terms_snapshot") ?: JSONObject()
            FilterChip(
                selected = selectedLoan == offer.optString("id"),
                onClick = { selectedLoan = offer.optString("id") },
                label = { Text("${terms.optString("customer_name", "Mteja")} • #${offer.optString("id").take(8)}") }
            )
        }
        val selectedHistory = if (historyLoanId == selectedLoan) history else emptyList()
        val confirmedPaid = selectedHistory.filter { it.optString("status") == "CONFIRMED" }.sumOf { it.optLong("amount_minor") }
        val selectedOffer = accepted.firstOrNull { it.optString("id") == selectedLoan }
        val selectedTerms = selectedOffer?.optJSONObject("terms_snapshot") ?: JSONObject()
        val principal = selectedTerms.optLong("principal_minor", 0L)
        val calculatedTotal = runCatching {
            LoanInterestCalculator.calculate(principal, selectedTerms.optInt("monthly_interest_basis_points"),
                selectedTerms.optInt("term_value"), LoanTermUnit.valueOf(selectedTerms.optString("term_unit"))).totalPayable
        }.getOrDefault(principal)
        val storedTotal = selectedTerms.optLong("total_payable_minor", 0L)
        val totalPayable = storedTotal.takeIf { it > 0L } ?: calculatedTotal
        Text("Salio la cloud: TZS ${"%,d".format((totalPayable - confirmedPaid).coerceAtLeast(0L))}", fontWeight = FontWeight.Bold)
        OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("Kiasi kilichopokelewa (TZS)") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            RepayMethods.forEach { value ->
                FilterChip(selected = method == value, onClick = { method = value }, label = { Text(value, fontSize = 10.sp) })
            }
        }
        OutlinedTextField(reference, { reference = it }, label = { Text("Namba ya muamala (ikiwa ipo)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(note, { note = it }, label = { Text("Maelezo") }, modifier = Modifier.fillMaxWidth())
        Button(
            enabled = !busy && selectedLoan.isNotBlank() && amount.toLongOrNull()?.let { it > 0 && it <= (totalPayable - confirmedPaid) } == true &&
                (method == "CASH" || reference.isNotBlank()),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                scope.launch {
                    busy = true
                    var ownerUserId = ""
                    try {
                        ownerUserId = client.cachedSessionUserId().orEmpty()
                        val loanId = selectedLoan
                        val amountToRecord = amount.toLong()
                        val fingerprint = listOf(loanId, amountToRecord.toString(), method, reference.trim(), note.trim()).joinToString("|")
                        if (fingerprint != requestFingerprint) {
                            requestId = java.util.UUID.randomUUID().toString()
                            requestFingerprint = fingerprint
                            requestPaidAtIso = Instant.now().toString()
                        }
                        client.recordLenderRepayment(
                            loanId = loanId,
                            amountMinor = amountToRecord,
                            paidAtIso = requestPaidAtIso,
                            paymentMethod = method,
                            transactionReference = reference.trim(),
                            note = note.trim(),
                            clientRequestId = requestId
                        )
                        message = "Malipo yamehifadhiwa kwenye cloud."
                        if (selectedLoan == loanId) {
                            amount = ""; reference = ""; note = ""
                        }
                        requestId = java.util.UUID.randomUUID().toString()
                        requestFingerprint = ""
                        requestPaidAtIso = ""
                        refresh()
                    } catch (error: Exception) {
                        if (ownerUserId.isNotBlank() && isRetryableCloudFailure(error)) {
                            val loanId = selectedLoan
                            val amountToRecord = amount.toLongOrNull()
                            if (amountToRecord != null && amountToRecord > 0L && requestPaidAtIso.isNotBlank()) {
                                enqueueRepaymentForSync(
                                    context = context,
                                    ownerUserId = ownerUserId,
                                    requestId = requestId,
                                    operation = RepaymentOutboxWorker.OP_LENDER_REPAYMENT,
                                    payload = JSONObject()
                                        .put("loan_id", loanId)
                                        .put("amount_minor", amountToRecord)
                                        .put("paid_at", requestPaidAtIso)
                                        .put("payment_method", method)
                                        .put("transaction_reference", reference.trim())
                                        .put("note", note.trim())
                                )
                                amount = ""; reference = ""; note = ""
                                requestId = java.util.UUID.randomUUID().toString()
                                requestFingerprint = ""
                                requestPaidAtIso = ""
                                message = "Mtandao haupatikani. Malipo yamehifadhiwa kwenye simu na yatasawazishwa mtandao utakaporudi."
                            } else {
                                message = error.message ?: "Imeshindikana kurekodi malipo."
                            }
                        } else {
                            message = error.message ?: "Imeshindikana kurekodi malipo."
                        }
                    }
                    finally { busy = false }
                }
            }
        ) { Text("Hifadhi malipo") }
        Text("Historia ya malipo", fontWeight = FontWeight.Bold)
        if (history.isEmpty()) Text("Bado hakuna malipo.")
        history.forEach { row ->
            Text("TZS ${"%,d".format(row.optLong("amount_minor"))} • ${row.optString("status")} • ${row.optString("reported_paid_at").take(10)}")
        }
        if (message.isNotBlank()) Text(message, fontSize = 13.sp)
    }
}
