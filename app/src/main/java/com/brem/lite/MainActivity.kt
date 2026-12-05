package com.brem.lite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF10243A)
private val Emerald = Color(0xFF159B70)
private val Canvas = Color(0xFFF4F6F8)
private val Muted = Color(0xFF687789)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = Canvas) { BremLiteStartScreen() }
            }
        }
    }
}

@Composable
private fun BremLiteStartScreen() {
    var language by rememberSaveable { mutableStateOf("sw") }
    var dashboard by rememberSaveable { mutableStateOf("admin") }
    var customerName by rememberSaveable { mutableStateOf("") }
    val sw = language == "sw"
    Column(
        Modifier.fillMaxSize().background(Canvas).verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("BREM LITE", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(if (sw) "Usimamizi wa mikopo" else "Loan management", color = Muted, fontSize = 13.sp)
            }
            TextButton(onClick = { language = if (sw) "en" else "sw" }) {
                Text(if (sw) "EN" else "SW", color = Emerald, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(if (sw) "Karibu kwenye BREM Lite" else "Welcome to BREM Lite", color = Navy, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(if (sw) "Chagua aina ya dashibodi ya kuangalia." else "Choose a dashboard to preview.", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DashboardChoice(if (sw) "Mkopeshaji" else "Lender", dashboard == "admin", Modifier.weight(1f)) { dashboard = "admin" }
            DashboardChoice(if (sw) "Mteja" else "Customer", dashboard == "customer", Modifier.weight(1f)) { dashboard = "customer" }
        }
        Spacer(Modifier.height(18.dp))
        if (dashboard == "admin") {
            DashboardCard(if (sw) "Dashibodi ya mkopeshaji" else "Lender dashboard", if (sw) "Muhtasari wa biashara yako ya mikopo" else "Your lending overview", listOf(
                (if (sw) "Wateja" else "Customers") to "—",
                (if (sw) "Mikopo iliyotolewa" else "Loans issued") to "TZS —",
                (if (sw) "Deni lililobaki" else "Outstanding") to "TZS —",
                (if (sw) "Marejesho yaliyopokelewa" else "Repayments received") to "TZS —"
            ))
        } else {
            Text(
                if (customerName.isBlank()) {
                    if (sw) "Habari, jina la mteja!" else "Hello, customer!"
                } else {
                    if (sw) "Habari, ${customerName.trim()}!" else "Hello, ${customerName.trim()}!"
                },
                color = Navy,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = customerName,
                onValueChange = { customerName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(if (sw) "Jina la mteja" else "Customer name") },
                placeholder = { Text(if (sw) "Andika jina lililosajiliwa" else "Enter registered name") }
            )
            Spacer(Modifier.height(14.dp))
            DashboardCard(if (sw) "Dashibodi yangu" else "My dashboard", if (sw) "Taarifa zako binafsi za mkopo" else "Your private loan information", listOf(
                (if (sw) "Mkopo wa awali" else "Original loan") to "TZS —",
                (if (sw) "Jumla ya kulipa" else "Total payable") to "TZS —",
                (if (sw) "Uliyolipa" else "Total paid") to "TZS —",
                (if (sw) "Salio" else "Balance") to "TZS —"
            ))
            Spacer(Modifier.height(10.dp))
            Text(if (sw) "Ufikiaji wa mteja utatumia mwaliko wa mkopeshaji pekee." else "Customer access will be invitation-only.", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(22.dp))
        Text("YOUR BUSINESS • YOUR DATA • YOUR PRIVACY", color = Navy, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Spacer(Modifier.height(6.dp))
        Text(if (sw) "Msingi wa awali. Hakuna taarifa za mfano zilizowekwa." else "Initial foundation. No sample records are included.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun DashboardChoice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.height(48.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (selected) Navy else Color.White, contentColor = if (selected) Color.White else Navy)) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DashboardCard(title: String, subtitle: String, items: List<Pair<String, String>>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(2.dp)) {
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
