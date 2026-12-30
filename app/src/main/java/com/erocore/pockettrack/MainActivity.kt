package com.erocore.pockettrack

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.util.Currency

private val Purple = Color(0xFF8B78F6)
private val Panel = Color(0xFF201E38)
private val Mint = Color(0xFF65D6B0)
private val Orange = Color(0xFFFFB86B)
private val money = NumberFormat.getCurrencyInstance(Locale("en", "NG")).apply {
    currency = Currency.getInstance("NGN")
}

data class Tx(
    val id: Long,
    val title: String,
    val category: String,
    val amount: Double,
    val income: Boolean,
    val date: Long
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}
        setContent { PocketTrackLaunch(this) }
    }
}

private fun readTx(context: Context): MutableList<Tx> {
    val array = JSONArray(context.getSharedPreferences("pt", 0).getString("tx", "[]"))
    return MutableList(array.length()) { index ->
        val item = array.getJSONObject(index)
        Tx(
            item.getLong("id"),
            item.getString("title"),
            item.getString("category"),
            item.getDouble("amount"),
            item.getBoolean("income"),
            item.getLong("date")
        )
    }
}

private fun writeTx(context: Context, transactions: List<Tx>) {
    val array = JSONArray()
    transactions.forEach { item ->
        array.put(
            JSONObject()
                .put("id", item.id)
                .put("title", item.title)
                .put("category", item.category)
                .put("amount", item.amount)
                .put("income", item.income)
                .put("date", item.date)
        )
    }
    context.getSharedPreferences("pt", 0).edit()
        .putString("tx", array.toString())
        .apply()
}


@Composable
private fun PocketTrackLaunch(ctx: Context) {
    var show by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1900); show = false }
    if (show) {
        val transition = rememberInfiniteTransition(label = "launch")
        val scale by transition.animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "pulse")
        val alpha by transition.animateFloat(0.6f, 1f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "glow")
        MaterialTheme(darkColorScheme(primary = Mint, background = Color(0xFF090D25))) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color(0xFF090D25)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = Mint.copy(alpha = alpha), modifier = Modifier.size(86.dp).scale(scale))
                    Text("PocketTrack", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("Your money, made clearer", color = Mint.copy(alpha = alpha), fontSize = 13.sp)
                }
            }
        }
    } else PocketTrack(ctx)
}

@Composable
fun PocketTrack(ctx: Context) {
    var transactions by remember { mutableStateOf(readTx(ctx)) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var darkTheme by remember { mutableStateOf(true) }

    val incomeTotal = transactions.filter { it.income }.sumOf { it.amount }
    val expenseTotal = transactions.filterNot { it.income }.sumOf { it.amount }

    MaterialTheme(
        colorScheme = if (darkTheme) {
            darkColorScheme(primary = Purple, background = Color(0xFF111124), surface = Panel)
        } else {
            lightColorScheme(primary = Purple)
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val labels = listOf("Overview", "Activity", "Budget", "Reports", "More")
                    labels.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = {
                                Icon(
                                    imageVector = when (index) {
                                        0 -> Icons.Default.Home
                                        1 -> Icons.Default.ReceiptLong
                                        2 -> Icons.Default.PieChart
                                        else -> Icons.Default.BarChart
                                    },
                                    contentDescription = label
                                )
                            },
                            label = { Text(label) }
                        )
                    }
                }
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = Purple
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add transaction")
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PocketTrack", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("Your money, made clearer", color = Color.Gray, fontSize = 12.sp)
                    }
                    IconButton(onClick = { darkTheme = !darkTheme }) {
                        Icon(Icons.Default.Contrast, contentDescription = "Toggle theme")
                    }
                }

                when (selectedTab) {
                    0 -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Panel),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Text("TOTAL BALANCE", color = Color.LightGray, fontSize = 11.sp)
                                Text(
                                    money.format(incomeTotal - expenseTotal),
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                                Row {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Income", color = Color.Gray)
                                        Text(money.format(incomeTotal), color = Mint, fontWeight = FontWeight.Bold)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Expenses", color = Color.Gray)
                                        Text(money.format(expenseTotal), color = Orange, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        Text(
                            "Recent activity",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                        TxList(transactions.takeLast(6).reversed())
                    }

                    1 -> {
                        Text("All transactions", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 12.dp))
                        TxList(transactions.reversed(), onDelete = { id ->
                            transactions = transactions.filterNot { it.id == id }.toMutableList()
                            writeTx(ctx, transactions)
                        })
                    }

                    2 -> {
                        var budgetText by remember {
                            mutableStateOf(
                                ctx.getSharedPreferences("pt", 0)
                                    .getFloat("budget", 50000f).toString()
                            )
                        }
                        Text("Monthly budget", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 12.dp))
                        OutlinedTextField(
                            value = budgetText,
                            onValueChange = { budgetText = it },
                            label = { Text("Budget (₦)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val value = budgetText.toFloatOrNull() ?: 0f
                                ctx.getSharedPreferences("pt", 0).edit().putFloat("budget", value).apply()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Save budget") }
                        val budgetValue = budgetText.toDoubleOrNull() ?: 0.0
                        Text(
                            "${money.format(expenseTotal)} spent of ${money.format(budgetValue)}",
                            modifier = Modifier.padding(top = 20.dp)
                        )
                        LinearProgressIndicator(
                            progress = {
                                if (budgetValue > 0) (expenseTotal / budgetValue).toFloat().coerceIn(0f, 1f)
                                else 0f
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    3 -> {
                        Text("Reports", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 12.dp))
                        Metric("Total income", incomeTotal, Mint)
                        Metric("Total expenses", expenseTotal, Orange)
                        Text("Expenses by category", fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 20.dp))
                        transactions.filterNot { it.income }
                            .groupBy { it.category }
                            .forEach { (category, entries) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(category, modifier = Modifier.weight(1f))
                                    Text(money.format(entries.sumOf { it.amount }))
                                }
                            }
                    }
                    4 -> MoreFeatures(ctx, transactions)
                }

                Spacer(modifier = Modifier.height(8.dp))
                AndroidView(
                    factory = { context ->
                        AdView(context).apply {
                            setAdSize(AdSize.BANNER)
                            adUnitId = "ca-app-pub-3940256099942544/6300978111"
                            loadAd(AdRequest.Builder().build())
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                )
            }
        }

        if (showAddDialog) {
            AddDialog(
                close = { showAddDialog = false },
                save = { transaction ->
                    transactions = (transactions + transaction).toMutableList()
                    writeTx(ctx, transactions)
                    showAddDialog = false
                }
            )
        }
    }
}

@Composable
fun Metric(label: String, value: Double, tint: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Text(money.format(value), color = tint, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TxList(list: List<Tx>, onDelete: ((Long) -> Unit)? = null) {
    if (list.isEmpty()) {
        Text(
            "No transactions yet. Tap + to add one.",
            color = Color.Gray,
            modifier = Modifier.padding(24.dp)
        )
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { transaction ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (transaction.income) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                            contentDescription = null,
                            tint = if (transaction.income) Mint else Orange
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(transaction.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                transaction.category + " • " +
                                    SimpleDateFormat("dd MMM", Locale.getDefault())
                                        .format(Date(transaction.date)),
                                fontSize = 11.sp,
                                color = Color.Gray
                            )
                        }
                        Text(
                            (if (transaction.income) "+" else "−") + money.format(transaction.amount),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        if (onDelete != null) {
                            IconButton(onClick = { onDelete(transaction.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddDialog(close: () -> Unit, save: (Tx) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Food") }
    var income by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("New transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    FilterChip(selected = !income, onClick = { income = false }, label = { Text("Expense") })
                    Spacer(modifier = Modifier.width(8.dp))
                    FilterChip(selected = income, onClick = { income = true }, label = { Text("Income") })
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Description") }
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (₦)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedAmount = amount.toDoubleOrNull()
                if (title.isNotBlank() && parsedAmount != null && parsedAmount > 0) {
                    val now = System.currentTimeMillis()
                    save(Tx(now, title.trim(), category.trim().ifBlank { "Other" }, parsedAmount, income, now))
                }
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = close) { Text("Cancel") }
        }
    )
}

@Composable
private fun MoreFeatures(ctx: Context, transactions: List<Tx>) {
    val p = ctx.getSharedPreferences("pt", 0)
    var currency by remember { mutableStateOf(p.getString("display_currency", "NGN") ?: "NGN") }
    var walletText by remember { mutableStateOf("") }
    var goalName by remember { mutableStateOf("") }
    var goalTarget by remember { mutableStateOf("") }
    var billName by remember { mutableStateOf("") }
    var billDate by remember { mutableStateOf("") }
    var recurringText by remember { mutableStateOf("") }
    var wallets by remember { mutableStateOf(p.getString("wallet_names", "Cash,Bank,Savings") ?: "Cash,Bank,Savings") }
    var goals by remember { mutableStateOf(p.getString("goal_items", "") ?: "") }
    var bills by remember { mutableStateOf(p.getString("bill_items", "") ?: "") }
    var recurring by remember { mutableStateOf(p.getString("recurring_items", "") ?: "") }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val csv = "Date,Title,Category,Type,Amount,Currency\\n" + transactions.joinToString("\\n") {
                "${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it.date))},\"${it.title.replace("\"", "\"\"")}\",${it.category},${if (it.income) "Income" else "Expense"},${it.amount},NGN"
            }
            ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
        }
    }
    Text("More tools", fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
    Text("Display currency", color = Color.Gray)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        listOf("NGN","USD","GBP","EUR","GHS","CAD","ZAR","INR").forEach { code ->
            FilterChip(selected = currency == code, onClick = { currency = code; p.edit().putString("display_currency", code).apply() }, label = { Text(code) }, modifier = Modifier.padding(end = 4.dp))
        }
    }
    Text("Wallets", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
    Text(wallets.replace(",", "  •  "), color = Color.Gray)
    OutlinedTextField(walletText, { walletText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Add wallet name") })
    Button(onClick = { if (walletText.isNotBlank()) { wallets = (wallets.split(",") + walletText.trim()).distinct().joinToString(","); p.edit().putString("wallet_names", wallets).apply(); walletText = "" } }, modifier = Modifier.fillMaxWidth()) { Text("Save wallet") }
    Text("Savings goals", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
    OutlinedTextField(goalName, { goalName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Goal name") })
    OutlinedTextField(goalTarget, { goalTarget = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Target amount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Button(onClick = { val n = goalTarget.toDoubleOrNull(); if (goalName.isNotBlank() && n != null && n > 0) { goals = (goals.split("|").filter { it.isNotBlank() } + "${goalName.trim()}:${n}:0").joinToString("|"); p.edit().putString("goal_items", goals).apply(); goalName = ""; goalTarget = "" } }, modifier = Modifier.fillMaxWidth()) { Text("Create goal") }
    goals.split("|").filter { it.isNotBlank() }.forEach { Text("• " + it.replace(":", " — ")) }
    Text("Bill reminders", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
    OutlinedTextField(billName, { billName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Bill name") })
    OutlinedTextField(billDate, { billDate = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Due date (e.g. 2027-01-15)") })
    Button(onClick = { if (billName.isNotBlank() && billDate.isNotBlank()) { bills = (bills.split("|").filter { it.isNotBlank() } + "${billName.trim()}:${billDate.trim()}").joinToString("|"); p.edit().putString("bill_items", bills).apply(); billName = ""; billDate = "" } }, modifier = Modifier.fillMaxWidth()) { Text("Add reminder") }
    bills.split("|").filter { it.isNotBlank() }.forEach { Text("• " + it.replace(":", " — ")) }
    Text("Recurring transaction templates", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
    OutlinedTextField(recurringText, { recurringText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("e.g. Salary:Income:250000 monthly") })
    Button(onClick = { if (recurringText.isNotBlank()) { recurring = (recurring.split("|").filter { it.isNotBlank() } + recurringText.trim()).joinToString("|"); p.edit().putString("recurring_items", recurring).apply(); recurringText = "" } }, modifier = Modifier.fillMaxWidth()) { Text("Save recurring template") }
    recurring.split("|").filter { it.isNotBlank() }.forEach { Text("• $it") }
    Text("Calendar & monthly summary", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
    val now = Calendar.getInstance()
    val monthItems = transactions.filter { Calendar.getInstance().run { time = Date(it.date); get(Calendar.MONTH) == now.get(Calendar.MONTH) && get(Calendar.YEAR) == now.get(Calendar.YEAR) } }
    Text("${SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())}: ${monthItems.size} transactions", color = Color.Gray)
    Text("Income: ${money.format(monthItems.filter { it.income }.sumOf { it.amount })}  •  Expenses: ${money.format(monthItems.filterNot { it.income }.sumOf { it.amount })}", color = Mint)
    Button(onClick = { exportLauncher.launch("PocketTrack-transactions.csv") }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.FileDownload, null); Text("  Export transactions to CSV") }
    Text("PDF reporting and detailed category analytics are available in Reports.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
}
