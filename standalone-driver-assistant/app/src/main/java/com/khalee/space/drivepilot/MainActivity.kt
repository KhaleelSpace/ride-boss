package com.khalee.space.drivepilot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF111827)
private val Accent = Color(0xFF16A3A1)
private val Canvas = Color(0xFFF3F6FA)
private enum class Tab { HOME, AREAS, FILTERS, HISTORY, MORE }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DrivePilotApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrivePilotApp() {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var goTo by rememberSaveable { mutableStateOf("") }
    var noGo by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("Standard") }
    var minFare by rememberSaveable { mutableStateOf("100") }
    var maxPickup by rememberSaveable { mutableStateOf("4") }
    var minPerKm by rememberSaveable { mutableStateOf("12") }
    MaterialTheme(colorScheme = lightColorScheme(primary = Accent, background = Canvas)) {
        Scaffold(
            containerColor = Canvas,
            topBar = { TopAppBar(title = { Column { Text("DrivePilot", fontWeight = FontWeight.Bold, color = Ink); Text("Driver decision assistant", fontSize = 11.sp, color = Color.Gray) } }, actions = { Icon(Icons.Default.DirectionsCar, null, tint = Accent, modifier = Modifier.padding(end = 18.dp)) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)) },
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    Tab.entries.forEach { item ->
                        val icon = when (item) { Tab.HOME -> Icons.Default.Home; Tab.AREAS -> Icons.Default.Place; Tab.FILTERS -> Icons.Default.Tune; Tab.HISTORY -> Icons.Default.History; Tab.MORE -> Icons.Default.MoreHoriz }
                        NavigationBarItem(selected = tab == item, onClick = { tab = item }, icon = { Icon(icon, null) }, label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 10.sp) })
                    }
                }
            }
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    when (tab) {
                        Tab.HOME -> HomeScreen(mode, goTo, noGo) { tab = it }
                        Tab.AREAS -> AreasScreen(goTo, { goTo = it }, noGo, { noGo = it })
                        Tab.FILTERS -> FiltersScreen(mode, { mode = it }, minFare, { minFare = it }, maxPickup, { maxPickup = it }, minPerKm, { minPerKm = it })
                        Tab.HISTORY -> SimpleScreen("Decision history", "Reviewed offers and trip decisions will appear here in a future build.")
                        Tab.MORE -> SimpleScreen("More", "DrivePilot is a standalone app. No Ride Boss account, backend, or cloud connection is used.")
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(mode: String, goTo: String, noGo: String, navigate: (Tab) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(color = Ink, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("YOUR DRIVE, YOUR RULES", color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Make smarter\nride decisions.", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp)
                Text("ASSISTANCE READY  •  REVIEW FIRST", color = Color(0xFF7DE0D2), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Review recommendations before taking action in your driver app.", color = Color(0xFFD1D5DB), fontSize = 13.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MetricCard("MODE", mode, Modifier.weight(1f)); MetricCard("GO TO", goTo.lines().count { it.isNotBlank() }.toString(), Modifier.weight(1f)); MetricCard("NO GO", noGo.lines().count { it.isNotBlank() }.toString(), Modifier.weight(1f)) }
        Text("Quick access", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
        ActionCard("Area preferences", "Choose where you want to go or avoid", Icons.Default.Place) { navigate(Tab.AREAS) }
        ActionCard("Smart filters", "Set fare, distance and earning rules", Icons.Default.Tune) { navigate(Tab.FILTERS) }
        InfoCard("Safety first", "DrivePilot provides decision support only. It does not tap, accept, or reject rides in another app.")
    }
}

@Composable
private fun AreasScreen(goTo: String, onGoTo: (String) -> Unit, noGo: String, onNoGo: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Area preferences", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Add one area per line. GO TO and NO GO lists are separate.", color = Color.Gray, fontSize = 13.sp)
        OutlinedTextField(value = goTo, onValueChange = onGoTo, modifier = Modifier.fillMaxWidth(), label = { Text("GO TO areas") }, placeholder = { Text("Ameerpet\nMadhapur\nGachibowli") }, minLines = 4)
        OutlinedTextField(value = noGo, onValueChange = onNoGo, modifier = Modifier.fillMaxWidth(), label = { Text("NO GO areas") }, placeholder = { Text("Areas you prefer to avoid") }, minLines = 4)
        InfoCard("Tip: use clear locality names. You can edit these lists any time.")
    }
}

@Composable
private fun FiltersScreen(mode: String, onMode: (String) -> Unit, fare: String, onFare: (String) -> Unit, pickup: String, onPickup: (String) -> Unit, perKm: String, onPerKm: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Smart filter modes", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Choose how DrivePilot evaluates an offer.", color = Color.Gray, fontSize = 13.sp)
        listOf("Standard", "Fare Match", "Distance Match", "KM Earnings", "Minimum ₹ / Hour").forEach { option ->
            Surface(onClick = { onMode(option) }, color = if (mode == option) Color(0xFFE0F4F2) else Color.White, shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, if (mode == option) Accent else Color(0xFFE5E7EB)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(option, color = Ink, fontWeight = FontWeight.SemiBold); Text(description(option), color = Color.Gray, fontSize = 11.sp) }; RadioButton(selected = mode == option, onClick = { onMode(option) }) }
            }
        }
        Text("Rule thresholds", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        OutlinedTextField(value = fare, onValueChange = onFare, label = { Text("Minimum fare (₹)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = pickup, onValueChange = onPickup, label = { Text("Maximum pickup distance (km)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = perKm, onValueChange = onPerKm, label = { Text("Minimum earning per km (₹)") }, modifier = Modifier.fillMaxWidth())
        InfoCard("Rules are recommendations only. No ride is accepted or rejected automatically.")
    }
}

@Composable private fun SimpleScreen(title: String, body: String) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink); InfoCard(body) } }
@Composable private fun MetricCard(title: String, value: String, modifier: Modifier) { Surface(modifier, color = Color.White, shape = RoundedCornerShape(15.dp)) { Column(Modifier.padding(10.dp)) { Text(title, fontSize = 9.sp, color = Color.Gray, fontWeight = FontWeight.Bold); Text(value, fontSize = 14.sp, color = Ink, fontWeight = FontWeight.Bold) } } }
@Composable private fun ActionCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) { Surface(onClick = onClick, color = Color.White, shape = RoundedCornerShape(18.dp)) { Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = Accent); Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(title, color = Ink, fontWeight = FontWeight.SemiBold); Text(subtitle, color = Color.Gray, fontSize = 11.sp) }; Icon(Icons.Default.ChevronRight, null, tint = Color.Gray) } } }
@Composable private fun InfoCard(body: String) { Surface(color = Color(0xFFEAF3F7), shape = RoundedCornerShape(16.dp)) { Text(body, modifier = Modifier.fillMaxWidth().padding(16.dp), color = Color(0xFF4B5563), fontSize = 12.sp) } }
private fun description(mode: String) = when (mode) { "Fare Match" -> "Prioritise offers within your fare range"; "Distance Match" -> "Limit pickup and drop distances"; "KM Earnings" -> "Compare fare against trip distance"; "Minimum ₹ / Hour" -> "Estimate hourly earning potential"; else -> "Use your standard area and filter rules" }
