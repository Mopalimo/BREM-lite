package com.mopalimo.bremlite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.mopalimo.bremlite.data.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = BremDatabase.get(this).dao()
        setContent { MaterialTheme { BremApp(dao) } }
    }
}

private enum class Page { HOME, CUSTOMERS, ADD_CUSTOMER, NEW_LOAN, REPAYMENT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BremApp(dao: BremDao) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(Page.HOME) }
    var customers by remember { mutableStateOf(emptyList<CustomerEntity>()) }
    var loans by remember { mutableStateOf(emptyList<LoanEntity>()) }
    var selectedLoan by remember { mutableStateOf<LoanEntity?>(null) }
    var message by remember { mutableStateOf("") }

    suspend fun refresh() {
        customers = dao.customers()
        loans = dao.loans()
    }
    LaunchedEffect(Unit) { refresh() }

    Scaffold(
        topBar = { TopAppBar(title = { Text("BREM Lite") }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = page == Page.HOME, onClick = { page = Page.HOME }, icon = {}, label = { Text("Nyumbani") })
                NavigationBarItem(selected = page == Page.CUSTOMERS, onClick = { page = Page.CUSTOMERS }, icon = {}, label = { Text("Wateja") })
                NavigationBarItem(selected = page == Page.NEW_LOAN, onClick = { page = Page.NEW_LOAN }, icon = {}, label = { Text("Mkopo") })
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (message.isNotBlank()) {
                Text(message, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
            }
            when (page) {
                Page.HOME -> {
                    Text("Dashboard ya Mkopeshaji", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryCard("Wateja", customers.size.toString(), Modifier.weight(1f))
                        SummaryCard("Mikopo", loans.size.toString(), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    SummaryCard("Salio lote", money(loans.sumOf { (it.totalPayable - it.totalPaid).coerceAtLeast(0) }), Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { page = Page.ADD_CUSTOMER }, modifier = Modifier.fillMaxWidth()) { Text("Sajili Mteja") }
                    Button(onClick = { page = Page.NEW_LOAN }, modifier = Modifier.fillMaxWidth()) { Text("Mkopo Mpya") }
                    Text("Mikopo ya hivi karibuni", style = MaterialTheme.typography.titleMedium)
                    LazyColumn { items(loans) { loan ->
                        val customer = customers.firstOrNull { it.id == loan.customerId }
                        LoanRow(loan, customer?.fullName ?: "Mteja", onPay = { selectedLoan = loan; page = Page.REPAYMENT })
                    } }
                }
                Page.CUSTOMERS -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Wateja", style = MaterialTheme.typography.headlineSmall)
                        Button(onClick = { page = Page.ADD_CUSTOMER }) { Text("Ongeza") }
                    }
                    if (customers.isEmpty()) Text("Bado hujasajili mteja.")
                    LazyColumn { items(customers) { c ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(c.fullName, style = MaterialTheme.typography.titleMedium)
                                Text("ID: ${c.customerCode}")
                                Text("Simu: ${c.phone}")
                                Text("NIDA: ••••••••${c.nida.takeLast(4)}")
                            }
                        }
                    } }
                }
                Page.ADD_CUSTOMER -> CustomerForm(
                    onCancel = { page = Page.CUSTOMERS },
                    onSave = { name, phone, nida ->
                        scope.launch {
                            val normalized = phone.trim()
                            val cleanNida = nida.filter(Char::isDigit)
                            if (name.isBlank() || normalized.filter(Char::isDigit).length < 9 || cleanNida.length < 8) {
                                message = "Jaza jina, simu sahihi na NIDA."
                            } else if (dao.customerByNida(cleanNida) != null) {
                                message = "Namba hii ya NIDA tayari imesajiliwa."
                            } else {
                                val code = "BRM-" + UUID.randomUUID().toString().take(8).uppercase()
                                dao.addCustomer(CustomerEntity(UUID.randomUUID().toString(), code, name.trim(), normalized, cleanNida, System.currentTimeMillis()))
                                refresh(); message = "Mteja amesajiliwa. ID: $code"; page = Page.CUSTOMERS
                            }
                        }
                    }
                )
                Page.NEW_LOAN -> LoanForm(
                    customers = customers,
                    onCancel = { page = Page.HOME },
                    onSave = { customerId, principal, rate, months, servicePhone ->
                        scope.launch {
                            val interest = (principal * rate / 100.0 * months).toLong()
                            val total = principal + interest
                            dao.addLoan(LoanEntity(UUID.randomUUID().toString(), customerId, principal, rate, months, interest, total, 0, servicePhone, System.currentTimeMillis()))
                            refresh(); message = "Mkopo umehifadhiwa ukisubiri uthibitisho wa mteja."; page = Page.HOME
                        }
                    }
                )
                Page.REPAYMENT -> selectedLoan?.let { loan ->
                    RepaymentForm(loan, onCancel = { page = Page.HOME }, onSave = { amount, method, note ->
                        scope.launch {
                            val current = dao.loan(loan.id)
                            if (current == null) message = "Mkopo haujapatikana."
                            else if (amount <= 0 || amount > current.totalPayable - current.totalPaid) message = "Kiasi si sahihi. Salio ni ${money(current.totalPayable-current.totalPaid)}."
                            else {
                                val saved = dao.recordRepayment(RepaymentEntity(UUID.randomUUID().toString(), current.id, amount, method, note, System.currentTimeMillis()))
                                if (saved) {
                                    message = "Malipo yamehifadhiwa. Salio jipya: ${money(current.totalPayable-current.totalPaid-amount)}."
                                } else message = "Malipo hayajahifadhiwa; hakiki salio."
                                refresh(); page = Page.HOME
                            }
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) { Column(Modifier.padding(16.dp)) { Text(title); Text(value, style = MaterialTheme.typography.titleLarge) } }
}

@Composable
private fun LoanRow(loan: LoanEntity, customerName: String, onPay: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(customerName, style = MaterialTheme.typography.titleMedium)
            Text("Mkopo: ${money(loan.principal)} | Jumla: ${money(loan.totalPayable)}")
            Text("Amelipa: ${money(loan.totalPaid)} | Salio: ${money((loan.totalPayable-loan.totalPaid).coerceAtLeast(0))}")
            Text("Hali: ${loan.status}")
            if (loan.status != "PAID" && loan.status != "PENDING_CUSTOMER_CONFIRMATION") {
                TextButton(onClick = onPay) { Text("Rekodi Malipo") }
            } else if (loan.status == "PENDING_CUSTOMER_CONFIRMATION") {
                Text("Inasubiri mteja akubali masharti.")
            }
        }
    }
}

@Composable
private fun CustomerForm(onCancel: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var nida by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Sajili Mteja", style = MaterialTheme.typography.headlineSmall)
        Field("Jina kamili", name) { name = it }
        Field("Namba ya simu", phone, KeyboardType.Phone) { phone = it }
        Field("Namba ya NIDA", nida, KeyboardType.Number) { nida = it }
        Text("NIDA itaonyeshwa kwa sehemu tu kwenye orodha ya wateja.")
        Button(onClick = { onSave(name, phone, nida) }, modifier = Modifier.fillMaxWidth()) { Text("Hifadhi Mteja") }
        TextButton(onClick = onCancel) { Text("Rudi") }
    }
}

@Composable
private fun LoanForm(customers: List<CustomerEntity>, onCancel: () -> Unit, onSave: (String, Long, Double, Int, String) -> Unit) {
    var customerId by remember { mutableStateOf(customers.firstOrNull()?.id ?: "") }
    var principal by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("10") }
    var months by remember { mutableStateOf("3") }
    var servicePhone by remember { mutableStateOf("") }
    val p = principal.toLongOrNull() ?: 0L
    val r = rate.toDoubleOrNull() ?: 0.0
    val m = months.toIntOrNull() ?: 0
    val interest = (p * r / 100.0 * m).toLong()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Mkopo Mpya", style = MaterialTheme.typography.headlineSmall)
        if (customers.isEmpty()) Text("Sajili mteja kwanza kabla ya kuunda mkopo.")
        else {
            Text("Chagua mteja")
            customers.forEach { c ->
                Row { RadioButton(selected = customerId == c.id, onClick = { customerId = c.id }); Text("${c.fullName} • ${c.customerCode}", Modifier.padding(top = 12.dp)) }
            }
            Field("Kiasi cha mkopo (TZS)", principal, KeyboardType.Number) { principal = it }
            Field("Riba kwa mwezi (%)", rate, KeyboardType.Decimal) { rate = it }
            Field("Muda (miezi)", months, KeyboardType.Number) { months = it }
            Field("Namba ya simu ya mtoa huduma", servicePhone, KeyboardType.Phone) { servicePhone = it }
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Muhtasari wa mkopo")
                    Text("Riba yote: ${money(interest)}")
                    Text("Jumla ya marejesho: ${money(p + interest)}")
                    Text("Kila mwezi: ${money(if (m > 0) (p + interest) / m else 0)}")
                }
            }
            Button(onClick = { if (customerId.isNotBlank() && p > 0 && r >= 0 && m > 0 && servicePhone.length >= 9) onSave(customerId, p, r, m, servicePhone) }, modifier = Modifier.fillMaxWidth()) { Text("Hifadhi na Tuma kwa Uthibitisho") }
        }
        TextButton(onClick = onCancel) { Text("Rudi") }
    }
}

@Composable
private fun RepaymentForm(loan: LoanEntity, onCancel: () -> Unit, onSave: (Long, String, String) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("Pesa taslimu") }
    var note by remember { mutableStateOf("") }
    val balance = loan.totalPayable - loan.totalPaid
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Rekodi Malipo", style = MaterialTheme.typography.headlineSmall)
        Text("Salio: ${money(balance)}")
        Field("Kiasi alicholipa (TZS)", amount, KeyboardType.Number) { amount = it }
        Field("Njia ya malipo", method) { method = it }
        Field("Maelezo / namba ya kumbukumbu", note) { note = it }
        Button(onClick = { amount.toLongOrNull()?.let { onSave(it, method, note) } }, modifier = Modifier.fillMaxWidth()) { Text("Hifadhi Malipo") }
        TextButton(onClick = onCancel) { Text("Ghairi") }
    }
}

@Composable
private fun Field(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onValue: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onValue, label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), singleLine = true)
}

private fun money(amount: Long): String = "TZS " + NumberFormat.getNumberInstance(Locale.US).format(amount)
