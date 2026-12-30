package com.erocore.pockettrack

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Currency

private val Purple = Color(0xFF8B78F6)
private val Panel = Color(0xFF201E38)
private val Mint = Color(0xFF65D6B0)
private val Orange = Color(0xFFFFB86B)
private val ChartColors = listOf(Color(0xFF8B78F6), Color(0xFF65D6B0), Color(0xFFFFB86B), Color(0xFF58A6FF), Color(0xFFFF6B91), Color(0xFFB5A7FF))
private val money = NumberFormat.getCurrencyInstance(Locale("en", "NG")).apply { currency = Currency.getInstance("NGN") }

data class Tx(val id: Long, val title: String, val category: String, val amount: Double, val income: Boolean, val date: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("budget_alerts", "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Monthly spending threshold alerts" }
            )
        }
        MobileAds.initialize(this) {}
        setContent { PocketTrackLaunch(this) }
    }
}

private fun readTx(context: Context): MutableList<Tx> {
    val array = JSONArray(context.getSharedPreferences("pt", 0).getString("tx", "[]"))
    return MutableList(array.length()) { i ->
        val x = array.getJSONObject(i)
        Tx(x.getLong("id"), x.getString("title"), x.getString("category"), x.getDouble("amount"), x.getBoolean("income"), x.getLong("date"))
    }
}
private fun writeTx(context: Context, list: List<Tx>) {
    val a = JSONArray()
    list.forEach { a.put(JSONObject().put("id",it.id).put("title",it.title).put("category",it.category).put("amount",it.amount).put("income",it.income).put("date",it.date)) }
    context.getSharedPreferences("pt",0).edit().putString("tx",a.toString()).apply()
}
private fun currentMonth(t: Long): Boolean {
    val a = java.util.Calendar.getInstance().apply { timeInMillis=t }
    val b = java.util.Calendar.getInstance()
    return a.get(java.util.Calendar.MONTH)==b.get(java.util.Calendar.MONTH) && a.get(java.util.Calendar.YEAR)==b.get(java.util.Calendar.YEAR)
}

private fun monthKey() = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

private fun billPendingIntent(context: Context, id: Long, name: String): PendingIntent {
    val intent = Intent(context, BillReminderReceiver::class.java)
        .putExtra("bill_id", id)
        .putExtra("bill_name", name)
    return PendingIntent.getBroadcast(context, id.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

private fun scheduleBillReminder(context: Context, id: Long, name: String, dateMillis: Long) {
    val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = dateMillis }
    val trigger = java.util.Calendar.getInstance().apply {
        clear()
        set(utc.get(java.util.Calendar.YEAR), utc.get(java.util.Calendar.MONTH),
            utc.get(java.util.Calendar.DAY_OF_MONTH), 9, 0, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
        maxOf(trigger, System.currentTimeMillis() + 1000L), billPendingIntent(context, id, name))
}

private fun cancelBillReminder(context: Context, id: Long, name: String) {
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarm.cancel(billPendingIntent(context, id, name))
}

private fun showBillNotification(context: Context, id: Long, name: String) {
    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= 26) {
        manager.createNotificationChannel(NotificationChannel("bill_reminders", "Bill reminders",
            NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Alerts on the date a saved bill is due" })
    }
    val builder = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context, "bill_reminders")
        else android.app.Notification.Builder(context)
    manager.notify(id.hashCode(), builder.setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("Bill due today").setContentText(name).setAutoCancel(true).build())
}

class BillReminderReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("bill_id", System.currentTimeMillis())
        val name = intent.getStringExtra("bill_name") ?: "Your bill"
        showBillNotification(context, id, name)
    }
}

class BillReminderBootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val array = JSONArray(context.getSharedPreferences("pt", 0).getString("bill_items", "[]") ?: "[]")
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val name = item.optString("name", "Your bill")
            val date = item.optLong("date", 0L)
            val id = item.optLong("id", date xor name.hashCode().toLong())
            if (date > 0L) scheduleBillReminder(context, id, name, date)
        }
    }
}
private fun notifyBudget(context: Context, spent: Double, budget: Double) {
    if (budget <= 0 || spent < budget * .8) return
    val p=context.getSharedPreferences("pt",0)
    if (p.getBoolean("budget_alerts",true).not() || p.getString("budget_alert_month","")==monthKey()) return
    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return
    val notification = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context,"budget_alerts") else android.app.Notification.Builder(context)
    val manager=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.notify(810, notification.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("You've reached 80% of your monthly budget").setContentText("${money.format(spent)} spent out of ${money.format(budget)}. Review your spending.").setAutoCancel(true).build())
    p.edit().putString("budget_alert_month",monthKey()).apply()
}

@Composable private fun PocketTrackLaunch(ctx: Context) {
    var show by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1500); show=false }
    if(show) {
        val t= rememberInfiniteTransition(label="launch")
        val s by t.animateFloat(.94f,1.06f,infiniteRepeatable(tween(750),RepeatMode.Reverse),label="pulse")
        MaterialTheme(darkColorScheme(primary=Mint)) {
            Box(Modifier.fillMaxSize().background(Color(0xFF090D25)),contentAlignment=Alignment.Center) {
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Icon(Icons.Default.AccountBalanceWallet,null,tint=Mint,modifier=Modifier.size(82.dp).scale(s))
                    Text("PocketTrack",color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold)
                    Text("Your money, made clearer",color=Mint,fontSize=13.sp)
                }
            }
        }
    } else PocketTrack(ctx)
}

@Composable fun PocketTrack(ctx: Context) {
    val prefs=ctx.getSharedPreferences("pt",0)
    var transactions by remember { mutableStateOf(readTx(ctx)) }
    LaunchedEffect(Unit) { val updated = applyRecurringTransactions(ctx, transactions); if (updated.size != transactions.size) { transactions = updated; writeTx(ctx, updated) } }
    var tab by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark_theme",true)) }
    var budgetText by remember { mutableStateOf(prefs.getFloat("budget",50000f).toString()) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val monthly=transactions.filter { !it.income && currentMonth(it.date) }
    val monthSpent=monthly.sumOf { it.amount }
    val income=transactions.filter { it.income }.sumOf { it.amount }
    val expenses=transactions.filterNot { it.income }.sumOf { it.amount }
    val budget=budgetText.toDoubleOrNull() ?: prefs.getFloat("budget",50000f).toDouble()
    MaterialTheme(colorScheme=if(dark) darkColorScheme(primary=Purple,background=Color(0xFF111124),surface=Panel) else lightColorScheme(primary=Purple)) {
        Scaffold(containerColor=MaterialTheme.colorScheme.background,bottomBar={
            NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
                listOf("Overview","Activity","Budget","Reports").forEachIndexed { i,label ->
                    NavigationBarItem(selected=tab==i,onClick={tab=i;page=null;menuOpen=false},icon={Icon(when(i){0->Icons.Default.Home;1->Icons.Default.ReceiptLong;2->Icons.Default.PieChart;else->Icons.Default.BarChart},label)},label={Text(label)})
                }
            }
        },floatingActionButton={FloatingActionButton(onClick={add=true},containerColor=Purple){Icon(Icons.Default.Add,"Add transaction")}}) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={menuOpen=true}) { Icon(Icons.Default.Menu,"Open menu") }
                    Column(Modifier.weight(1f).padding(start=8.dp)) {
                        Text("PocketTrack",fontSize=24.sp,fontWeight=FontWeight.Bold)
                        Text("Your money, made clearer",color=Color.Gray,fontSize=12.sp)
                    }
                }
                when(tab) {
                    0 -> {
                        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(22.dp)) {
                            Column(Modifier.padding(20.dp)) {
                                Text("TOTAL BALANCE",color=Color.LightGray,fontSize=11.sp)
                                Text(money.format(income-expenses),fontSize=30.sp,fontWeight=FontWeight.Bold,color=Color.White,modifier=Modifier.padding(vertical=10.dp))
                                Row { Column(Modifier.weight(1f)){Text("Income",color=Color.Gray);Text(money.format(income),color=Mint,fontWeight=FontWeight.Bold)};Column(Modifier.weight(1f)){Text("Expenses",color=Color.Gray);Text(money.format(expenses),color=Orange,fontWeight=FontWeight.Bold)} }
                            }
                        }
                        Text("Recent activity",fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=14.dp))
                        TxList(transactions.takeLast(6).reversed())
                    }
                    1 -> { Text("All transactions",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp)); TxList(transactions.reversed(),onDelete={id->transactions=transactions.filterNot{it.id==id}.toMutableList();writeTx(ctx,transactions)}) }
                    2 -> {
                        Text("Monthly budget",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp))
                        OutlinedTextField(budgetText,{budgetText=it},label={Text("Budget (₦)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                        Button(onClick={val v=budgetText.toFloatOrNull()?:0f;prefs.edit().putFloat("budget",v).apply();notifyBudget(ctx,monthSpent,v.toDouble())},modifier=Modifier.fillMaxWidth()){Text("Save budget")}
                        val pct=if(budget>0)(monthSpent/budget).toFloat().coerceIn(0f,1f) else 0f
                        Text("${money.format(monthSpent)} spent of ${money.format(budget)}",modifier=Modifier.padding(top=18.dp))
                        LinearProgressIndicator(progress={pct},modifier=Modifier.fillMaxWidth())
                        Text("${(pct*100).toInt()}% of monthly budget used",color=if(pct>=.8f)Orange else Color.Gray,modifier=Modifier.padding(top=8.dp))
                        if(pct>=.8f) Text("You're at or above 80% of your budget.",color=Orange)
                    }
                    3 -> {
                        Text("Reports",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp))
                        Metric("Total income",income,Mint);Metric("Total expenses",expenses,Orange)
                        Text("Expenses by category",fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=16.dp))
                        ExpensePie(transactions.filter{!it.income})
                    }
                    4 -> Unit
                }
                Spacer(Modifier.height(8.dp))
                AndroidView(factory={c->AdView(c).apply{setAdSize(AdSize.BANNER);adUnitId="ca-app-pub-3940256099942544/6300978111";loadAd(AdRequest.Builder().build())}},modifier=Modifier.fillMaxWidth().height(50.dp))
            }
            if(menuOpen) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.28f))) {
                    Surface(
                        modifier=Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(.70f),
                        color=MaterialTheme.colorScheme.surface,
                        shape=RoundedCornerShape(topEnd=22.dp,bottomEnd=22.dp),
                        shadowElevation=12.dp
                    ) {
                        MenuHub(transactions,monthSpent,budget,onClose={menuOpen=false},onSelect={selected->menuOpen=false;page=selected;tab=4})
                    }
                }
            }
            if(tab==4 && page!=null && !menuOpen) {
                Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                    FeaturePage(ctx,transactions,page!!,dark,{dark=it;prefs.edit().putBoolean("dark_theme",it).apply()},{page=null;tab=0})
                }
            }
            }
        }
        if(add) AddDialog(close={add=false},save={t->
            transactions=(transactions+t).toMutableList();writeTx(ctx,transactions);add=false
            if(!t.income) {
                val total=transactions.filter{!it.income&&currentMonth(it.date)}.sumOf{it.amount}
                notifyBudget(ctx,total,prefs.getFloat("budget",50000f).toDouble())
                if(Build.VERSION.SDK_INT>=33&&ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        })
    }
}

@Composable private fun Metric(label:String,value:Double,tint:Color) { Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Text(money.format(value),color=tint,fontWeight=FontWeight.Bold)} }

@Composable fun TxList(list:List<Tx>,onDelete:((Long)->Unit)?=null) {
    if(list.isEmpty()) Text("No transactions yet. Tap + to add one.",color=Color.Gray,modifier=Modifier.padding(24.dp))
    else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) { items(list,key={it.id}) { t->
        Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(if(t.income)Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,null,tint=if(t.income)Mint else Orange)
                Column(Modifier.weight(1f).padding(start=10.dp)){Text(t.title,fontWeight=FontWeight.SemiBold);Text(t.category+" • "+SimpleDateFormat("dd MMM",Locale.getDefault()).format(Date(t.date)),fontSize=11.sp,color=Color.Gray)}
                Text((if(t.income)"+" else "−")+money.format(t.amount),fontWeight=FontWeight.Bold,fontSize=12.sp)
                if(onDelete!=null) IconButton(onClick={onDelete(t.id)}){Icon(Icons.Default.DeleteOutline,"Delete")}
            }
        }
    } }
}

@Composable fun AddDialog(close:()->Unit,save:(Tx)->Unit) {
    var title by remember{mutableStateOf("")};var amount by remember{mutableStateOf("")};var category by remember{mutableStateOf("Food")};var income by remember{mutableStateOf(false)}
    AlertDialog(onDismissRequest=close,title={Text("New transaction")},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row { FilterChip(selected=!income,onClick={income=false},label={Text("Expense")});Spacer(Modifier.width(8.dp));FilterChip(selected=income,onClick={income=true},label={Text("Income")}) }
            OutlinedTextField(title,{title=it},label={Text("Description")})
            OutlinedTextField(amount,{amount=it},label={Text("Amount (₦)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
            OutlinedTextField(category,{category=it},label={Text("Category")})
        }
    },confirmButton={TextButton(onClick={val n=amount.toDoubleOrNull();if(title.isNotBlank()&&n!=null&&n>0){val now=System.currentTimeMillis();save(Tx(now,title.trim(),category.trim().ifBlank{"Other"},n,income,now))}}){Text("Save")}},dismissButton={TextButton(onClick=close){Text("Cancel")}})
}

@Composable private fun ExpensePie(items:List<Tx>,compact:Boolean=false) {
    val groups=items.groupBy{it.category}.mapValues{e->e.value.sumOf{it.amount}}.toList().sortedByDescending{it.second}
    if(groups.isEmpty()){Text("No expense data to chart yet.",color=Color.Gray);return}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Canvas(Modifier.size(if(compact)118.dp else 170.dp)) {
            val total=groups.sumOf{it.second}.toFloat().coerceAtLeast(1f);var start=-90f
            groups.forEachIndexed{index,pair->val sweep=pair.second.toFloat()/total*360f;drawArc(ChartColors[index%ChartColors.size],start,sweep,true);start+=sweep}
            drawCircle(color=Color(0xFF111124),radius=size.minDimension*.24f)
        }
        Column(Modifier.weight(1f).padding(start=12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            groups.take(if(compact)4 else 8).forEachIndexed{index,pair->
                Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(8.dp).background(ChartColors[index%ChartColors.size],RoundedCornerShape(4.dp)));Text("  ${pair.first}",Modifier.weight(1f),fontSize=if(compact)10.sp else 12.sp,maxLines=1);Text(money.format(pair.second),fontSize=if(compact)10.sp else 12.sp)}
            }
        }
    }
}

@Composable private fun MenuHub(tx:List<Tx>,spent:Double,budget:Double,onClose:()->Unit,onSelect:(String)->Unit) {
    val choices = listOf(
        Triple("Financial calendar", "", Icons.Default.CalendarMonth),
        Triple("Currency & exports", "", Icons.Default.FileDownload),
        Triple("Bill reminders", "", Icons.Default.Notifications),
        Triple("Settings", "", Icons.Default.Settings),
        Triple("Spending analytics", "", Icons.Default.QueryStats),
        Triple("Recurring transactions", "", Icons.Default.Repeat),
        Triple("Transaction search", "", Icons.Default.Search),
        Triple("Category budgets", "", Icons.Default.AccountBalanceWallet)
    )
    val progress = if (budget > 0) (spent / budget).toFloat().coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(horizontal=18.dp, vertical=14.dp)
        .verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Explore PocketTrack",color=MaterialTheme.colorScheme.onSurface,fontSize=20.sp,fontWeight=FontWeight.Bold)
            }
            IconButton(onClick=onClose){Icon(Icons.Default.Close,"Close menu",tint=Purple)}
        }
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Panel)) {
            Column(Modifier.padding(17.dp)) {
                Text("THIS MONTH",color=Color.LightGray,fontSize=10.sp,fontWeight=FontWeight.Bold)
                Text(money.format(spent),color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=3.dp))
                Text("of ${money.format(budget)} budget",color=Color.LightGray,fontSize=12.sp)
                LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth().padding(top=9.dp),color=Purple,trackColor=Color.DarkGray)
            }
        }
        choices.forEach { (name,description,icon) ->
            Card(onClick={onSelect(name)},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),
                colors=CardDefaults.cardColors(containerColor=Panel)) {
                Row(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=15.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(icon,null,tint=Purple,modifier=Modifier.size(27.dp))
                    Column(Modifier.weight(1f).padding(start=12.dp)) {
                        Text(name,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
                    }
                    Icon(Icons.Default.ChevronRight,null,tint=Color.LightGray,modifier=Modifier.size(22.dp))
                }
            }
        }
        Text("${tx.count { !it.income && currentMonth(it.date) }} expenses recorded this month",color=Color.Gray,fontSize=10.sp)
    }
}

@Composable private fun FeaturePage(ctx:Context,tx:List<Tx>,page:String,dark:Boolean,onTheme:(Boolean)->Unit,back:()->Unit) {
    val p=ctx.getSharedPreferences("pt",0)
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start=4.dp,end=16.dp,top=8.dp,bottom=10.dp),
            verticalAlignment=Alignment.CenterVertically
        ) {
            IconButton(onClick=back){Icon(Icons.Default.ArrowBack,"Back")}
            Text(page,fontSize=20.sp,fontWeight=FontWeight.Bold,maxLines=1)
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal=16.dp)) {
            when(page) {
                "Financial calendar" -> DailySpendingPage(tx)
                "Bill reminders" -> BillRemindersPage(ctx,p)
                "Currency & exports" -> ExportTools(ctx,p,tx)
                "Settings" -> SettingsPage(ctx,p,dark,onTheme)
                "Spending analytics" -> SpendingAnalyticsPage(tx)
                "Recurring transactions" -> RecurringTransactionsPage(ctx)
                "Transaction search" -> TransactionSearchPage(tx)
                "Category budgets" -> CategoryBudgetsPage(ctx,tx)
            }
        }
    }
}

@Composable private fun DailySpendingPage(tx:List<Tx>) {
    val daily = tx.filter{!it.income}.groupBy { SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date(it.date)) }
        .map { (key,items) -> Triple(key,items.sumOf{it.amount},items.size) }
        .sortedByDescending { it.first }
    val todayKey = SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
    val todayTotal = daily.firstOrNull { it.first==todayKey }?.second ?: 0.0
    Column(Modifier.fillMaxSize()) {
        Card(Modifier.fillMaxWidth().padding(top=10.dp,bottom=14.dp),shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Panel)) {
            Column(Modifier.padding(18.dp)) {
                Text("SPENT TODAY",color=Color.LightGray,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
                Text(money.format(todayTotal),color=Color.White,fontSize=28.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=5.dp))
                Text("Daily totals only • no individual transactions",color=Color.LightGray,fontSize=12.sp,modifier=Modifier.padding(top=4.dp))
            }
        }
        Text("Daily spending",fontWeight=FontWeight.Bold,fontSize=17.sp,modifier=Modifier.padding(bottom=9.dp))
        if(daily.isEmpty()) {
            Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Panel)) {
                Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CalendarMonth,null,tint=Purple,modifier=Modifier.size(34.dp))
                    Text("No spending recorded yet",fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=8.dp))
                    Text("Your daily totals will appear here when you add expenses.",color=Color.Gray,fontSize=12.sp)
                }
            }
        } else LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)) {
            items(daily) { item ->
                val date = SimpleDateFormat("EEEE, dd MMM yyyy",Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(item.first)!!)
                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(15.dp),colors=CardDefaults.cardColors(containerColor=Panel)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).background(Purple.copy(alpha=.16f),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center) { Icon(Icons.Default.CalendarToday,null,tint=Purple) }
                        Column(Modifier.weight(1f).padding(start=12.dp)) {
                            Text(date,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
                            Text("${item.third} expense${if(item.third==1) "" else "s"}",color=Color.Gray,fontSize=11.sp)
                        }
                        Text(money.format(item.second),fontWeight=FontWeight.Bold,color=Orange,fontSize=13.sp)
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable private fun BillRemindersPage(ctx:Context,p:android.content.SharedPreferences) {
    var billName by remember{mutableStateOf("")}
    var selectedDate by remember{mutableStateOf<Long?>(null)}
    var showPicker by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    val entries = remember(refresh) {
        val array = JSONArray(p.getString("bill_items","[]") ?: "[]")
        List(array.length()) { i -> array.getJSONObject(i).let { it.getString("name") to it.getLong("date") } }.sortedBy { it.second }
    }
    Column(Modifier.fillMaxSize()) {
        Text("Keep track of upcoming bills.",color=Color.Gray,fontSize=12.sp,modifier=Modifier.padding(top=4.dp,bottom=12.dp))
        OutlinedTextField(value=billName,onValueChange={billName=it},label={Text("Bill name")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedButton(onClick={showPicker=true},modifier=Modifier.fillMaxWidth().padding(top=8.dp)) {
            Icon(Icons.Default.CalendarMonth,null)
            Text(selectedDate?.let { "  "+SimpleDateFormat("dd MMMM yyyy",Locale.getDefault()).format(Date(it)) } ?: "  Select bill date")
        }
        Button(onClick={
            val date=selectedDate
            if(billName.isNotBlank() && date!=null) {
                val array=JSONArray(p.getString("bill_items","[]") ?: "[]")
                val id = System.currentTimeMillis()
                val name = billName.trim()
                array.put(JSONObject().put("id",id).put("name",name).put("date",date))
                p.edit().putString("bill_items",array.toString()).apply()
                scheduleBillReminder(ctx,id,name,date)
                if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    (ctx as? ComponentActivity)?.let { activity ->
                        androidx.core.app.ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 8201)
                    }
                }
                billName="";selectedDate=null;refresh++
            }
        },enabled=billName.isNotBlank()&&selectedDate!=null,modifier=Modifier.fillMaxWidth().padding(top=8.dp)) { Icon(Icons.Default.Add,null);Text("  Add bill reminder") }
        Text("Saved reminders",fontWeight=FontWeight.Bold,fontSize=17.sp,modifier=Modifier.padding(top=20.dp,bottom=8.dp))
        if(entries.isEmpty()) {
            Card(Modifier.fillMaxWidth().padding(top=4.dp),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Panel)) {
                Column(Modifier.fillMaxWidth().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Icon(Icons.Default.NotificationsActive,null,tint=Purple,modifier=Modifier.size(30.dp))
                    Text("No bill reminders yet",fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=8.dp))
                    Text("Add a bill above to schedule a reminder.",fontSize=12.sp,color=Color.Gray)
                }
            }
        } else LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            items(entries) { entry ->
                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Panel)) {
                    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=7.dp,top=12.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.Event,null,tint=Purple)
                        Column(Modifier.weight(1f).padding(start=10.dp)) {
                            Text(entry.first,fontWeight=FontWeight.SemiBold)
                            Text(SimpleDateFormat("EEE, dd MMM yyyy",Locale.getDefault()).format(Date(entry.second)),fontSize=11.sp,color=Color.Gray)
                        }
                        IconButton(onClick={
                            val array=JSONArray(p.getString("bill_items","[]") ?: "[]")
                            val kept=JSONArray()
                            for(i in 0 until array.length()) {
                                val obj=array.getJSONObject(i)
                                if(obj.getString("name")==entry.first && obj.getLong("date")==entry.second) {
                                    cancelBillReminder(ctx,obj.optLong("id",entry.second xor entry.first.hashCode().toLong()),entry.first)
                                } else kept.put(obj)
                            }
                            p.edit().putString("bill_items",kept.toString()).apply();refresh++
                        }) { Icon(Icons.Default.DeleteOutline,"Delete reminder") }
                    }
                }
            }
        }
    }
    if(showPicker) {
        val dateState=rememberDatePickerState(initialSelectedDateMillis=selectedDate)
        DatePickerDialog(onDismissRequest={showPicker=false},confirmButton={
            TextButton(onClick={selectedDate=dateState.selectedDateMillis;showPicker=false}){Text("Select")}
        },dismissButton={TextButton(onClick={showPicker=false}){Text("Cancel")}}) { DatePicker(state=dateState) }
    }
}

@Composable private fun ExportTools(ctx:Context,p:android.content.SharedPreferences,tx:List<Tx>) {
    var currency by remember{mutableStateOf(p.getString("display_currency","NGN")?:"NGN")}
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->
        if(uri!=null){
            val csv = buildString {
                append("Date,Title,Category,Type,Amount\n")
                tx.forEach { t ->
                    val safeTitle = t.title.replace("\"", "\"\"")
                    val safeCategory = t.category.replace("\"", "\"\"")
                    append("${t.date},\"$safeTitle\",\"$safeCategory\",${if(t.income) "Income" else "Expense"},${t.amount}\n")
                }
            }
            ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Display currency",fontWeight=FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState())){listOf("NGN","USD","GBP","EUR","GHS","CAD","ZAR","INR").forEach{code->FilterChip(selected=currency==code,onClick={currency=code;p.edit().putString("display_currency",code).apply()},label={Text(code)},modifier=Modifier.padding(end=4.dp))}}
        Text("Currency is a display preference. Transactions remain stored in their original entered amounts; no exchange conversion is applied.",color=Color.Gray,fontSize=12.sp)
        Button(onClick={launcher.launch("PocketTrack-transactions.csv")},modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.FileDownload,null);Text("  Export transactions to CSV")}
    }
}


private fun applyRecurringTransactions(ctx:Context, current:List<Tx>):MutableList<Tx> {
    val prefs=ctx.getSharedPreferences("pt",0)
    val rules=JSONArray(prefs.getString("recurring_rules","[]") ?: "[]")
    val result=current.toMutableList()
    val month=monthKey()
    for(i in 0 until rules.length()) {
        val rule=rules.optJSONObject(i) ?: continue
        if(rule.optString("last_month")==month) continue
        val amount=rule.optDouble("amount",0.0)
        val title=rule.optString("title")
        if(amount<=0 || title.isBlank()) continue
        val now=System.currentTimeMillis()
        result.add(Tx(now+i,title,rule.optString("category","Other"),amount,rule.optBoolean("income",false),now))
        rule.put("last_month",month)
    }
    prefs.edit().putString("recurring_rules",rules.toString()).apply()
    return result
}

@Composable private fun SpendingAnalyticsPage(tx:List<Tx>) {
    val now=java.util.Calendar.getInstance()
    val thisMonth=tx.filter { val c=java.util.Calendar.getInstance().apply{timeInMillis=it.date}; c.get(java.util.Calendar.MONTH)==now.get(java.util.Calendar.MONTH) && c.get(java.util.Calendar.YEAR)==now.get(java.util.Calendar.YEAR) }
    val previous=tx.filter { val c=java.util.Calendar.getInstance().apply{timeInMillis=it.date}; c.add(java.util.Calendar.MONTH,1); c.get(java.util.Calendar.MONTH)==now.get(java.util.Calendar.MONTH) && c.get(java.util.Calendar.YEAR)==now.get(java.util.Calendar.YEAR) }
    val spent=thisMonth.filter{!it.income}.sumOf{it.amount}
    val prev=previous.filter{!it.income}.sumOf{it.amount}
    val diff=spent-prev
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("This month",fontWeight=FontWeight.Bold,fontSize=18.sp)
        Metric("Income",thisMonth.filter{it.income}.sumOf{it.amount},Mint)
        Metric("Expenses",spent,Orange)
        Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Compared with last month",color=Color.Gray,fontSize=12.sp)
                Text(if(prev==0.0) "No previous-month data" else (if(diff>0) "+" else "")+money.format(diff),fontSize=22.sp,fontWeight=FontWeight.Bold,color=if(diff>0)Orange else Mint)
                if(prev>0) Text(if(diff>0) "You spent more this month." else if(diff<0) "You spent less this month." else "Spending is unchanged.",fontSize=12.sp,color=Color.Gray)
            }
        }
        Text("Category breakdown",fontWeight=FontWeight.Bold,fontSize=17.sp)
        ExpensePie(thisMonth.filter{!it.income})
    }
}

@Composable private fun TransactionSearchPage(tx:List<Tx>) {
    var query by remember{mutableStateOf("")}
    var type by remember{mutableStateOf("All")}
    var category by remember{mutableStateOf("All")}
    val categories=listOf("All")+tx.map{it.category}.distinct().sorted()
    val results=tx.filter { t ->
        val q=query.trim().lowercase()
        (q.isBlank() || t.title.lowercase().contains(q) || t.category.lowercase().contains(q) || t.amount.toString().contains(q)) &&
        (type=="All" || (type=="Income" && t.income) || (type=="Expense" && !t.income)) &&
        (category=="All" || t.category==category)
    }.sortedByDescending{it.date}
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Search description, category or amount")},leadingIcon={Icon(Icons.Default.Search,null)})
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("All","Income","Expense").forEach { FilterChip(selected=type==it,onClick={type=it},label={Text(it)}) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            categories.forEach { FilterChip(selected=category==it,onClick={category=it},label={Text(it)}) }
        }
        Text("${results.size} matching transactions",color=Color.Gray,fontSize=12.sp,modifier=Modifier.padding(vertical=8.dp))
        if(results.isEmpty()) Text("No matching transactions.",color=Color.Gray,modifier=Modifier.padding(20.dp))
        else TxList(results)
    }
}

@Composable private fun RecurringTransactionsPage(ctx:Context) {
    val p=ctx.getSharedPreferences("pt",0)
    var title by remember{mutableStateOf("")}
    var amount by remember{mutableStateOf("")}
    var category by remember{mutableStateOf("Bills")}
    var income by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    val rules=remember(refresh) { val a=JSONArray(p.getString("recurring_rules","[]") ?: "[]"); List(a.length()){i->a.getJSONObject(i)} }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Text("Add a monthly recurring item",fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=!income,onClick={income=false},label={Text("Expense")});FilterChip(selected=income,onClick={income=true},label={Text("Income")})}
        OutlinedTextField(title,{title=it},label={Text("Description")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(amount,{amount=it},label={Text("Amount (₦)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
        OutlinedTextField(category,{category=it},label={Text("Category")},modifier=Modifier.fillMaxWidth())
        Button(onClick={
            val n=amount.toDoubleOrNull()
            if(title.isNotBlank() && n!=null && n>0) {
                val a=JSONArray(p.getString("recurring_rules","[]") ?: "[]")
                a.put(JSONObject().put("id",System.currentTimeMillis()).put("title",title.trim()).put("amount",n).put("category",category.trim().ifBlank{"Other"}).put("income",income).put("last_month",""))
                p.edit().putString("recurring_rules",a.toString()).apply();title="";amount="";refresh++
            }
        },enabled=title.isNotBlank()&&(amount.toDoubleOrNull()?:0.0)>0,modifier=Modifier.fillMaxWidth()){Text("Save monthly rule")}
        Text("Saved monthly rules",fontWeight=FontWeight.Bold,fontSize=17.sp,modifier=Modifier.padding(top=10.dp))
        if(rules.isEmpty()) Text("No recurring transactions set up.",color=Color.Gray)
        rules.forEach { rule ->
            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(rule.optString("title"),fontWeight=FontWeight.SemiBold);Text("${rule.optString("category")} • Monthly ${if(rule.optBoolean("income")) "income" else "expense"}",fontSize=11.sp,color=Color.Gray);Text(money.format(rule.optDouble("amount")),fontWeight=FontWeight.Bold) }
                    IconButton(onClick={val a=JSONArray(p.getString("recurring_rules","[]") ?: "[]");val kept=JSONArray();for(i in 0 until a.length()){val item=a.getJSONObject(i);if(item.optLong("id")!=rule.optLong("id"))kept.put(item)};p.edit().putString("recurring_rules",kept.toString()).apply();refresh++}){Icon(Icons.Default.DeleteOutline,"Delete rule")}
                }
            }
        }
        Text("Rules are added once per calendar month when PocketTrack is opened.",fontSize=11.sp,color=Color.Gray)
    }
}

@Composable private fun CategoryBudgetsPage(ctx:Context,tx:List<Tx>) {
    val p=ctx.getSharedPreferences("pt",0)
    var refresh by remember{mutableIntStateOf(0)}
    val categories=tx.filter{!it.income && currentMonth(it.date)}.map{it.category}.distinct().sorted()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("Set monthly limits for each spending category.",color=Color.Gray,fontSize=12.sp)
        if(categories.isEmpty()) Text("Add an expense to start setting category budgets.",color=Color.Gray)
        categories.forEach { cat ->
            var value by remember(cat,refresh){mutableStateOf(p.getString("cat_budget_"+cat,"") ?: "")}
            val spent=tx.filter{!it.income && it.category==cat && currentMonth(it.date)}.sumOf{it.amount}
            val limit=value.toDoubleOrNull() ?: 0.0
            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Text(cat,fontWeight=FontWeight.Bold)
                    Text("Spent ${money.format(spent)}"+if(limit>0) " of ${money.format(limit)}" else "",fontSize=12.sp,color=Color.Gray)
                    OutlinedTextField(value,{value=it},label={Text("Monthly limit (₦)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
                    if(limit>0) LinearProgressIndicator(progress={(spent/limit).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth(),color=if(spent>=limit)Orange else Purple)
                    Button(onClick={p.edit().putString("cat_budget_"+cat,value).apply();refresh++},modifier=Modifier.fillMaxWidth()){Text("Save ${cat} budget")}
                }
            }
        }
    }
}

@Composable private fun SettingsPage(ctx:Context,p:android.content.SharedPreferences,dark:Boolean,onTheme:(Boolean)->Unit) {
    var alerts by remember{mutableStateOf(p.getBoolean("budget_alerts",true))}
    var confirmClear by remember{mutableStateOf(false)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)p.edit().putBoolean("notification_permission_requested",true).apply()}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text("Appearance",fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Dark theme");Text("Use the darker PocketTrack appearance",fontSize=11.sp,color=Color.Gray)};Switch(checked=dark,onCheckedChange=onTheme)}
        Divider()
        Text("Notifications",fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("80% monthly budget alert");Text("Notify once each month when expenses reach 80% of your budget.",fontSize=11.sp,color=Color.Gray)};Switch(checked=alerts,onCheckedChange={alerts=it;p.edit().putBoolean("budget_alerts",it).apply()})}
        OutlinedButton(onClick={if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS)}){Icon(Icons.Default.Notifications,null);Text("  Enable notification permission")}
        Divider()
        Text("Privacy & data",fontWeight=FontWeight.Bold)
        Text("Your transactions and preferences are stored locally on this device. Export a CSV backup before clearing app data.",fontSize=12.sp,color=Color.Gray)
        OutlinedButton(onClick={confirmClear=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFFF7777))){Icon(Icons.Default.DeleteForever,null);Text("  Clear all app data")}
        Divider()
        Text("About PocketTrack",fontWeight=FontWeight.Bold)
        Text("PocketTrack • Version 1.0.0",fontSize=12.sp,color=Color.Gray)
        Text("Developed by Erocore Technologies",fontSize=12.sp,color=Color.Gray)
        Text("Budget alerts are based on expenses recorded in the current calendar month.",fontSize=11.sp,color=Color.Gray)
    }
    if(confirmClear) AlertDialog(onDismissRequest={confirmClear=false},title={Text("Clear all data?")},text={Text("This permanently deletes transactions, budget settings, bill reminders and preferences stored by PocketTrack.")},confirmButton={TextButton(onClick={p.edit().clear().apply();confirmClear=false}){Text("Clear data")}},dismissButton={TextButton(onClick={confirmClear=false}){Text("Cancel")}})
}
