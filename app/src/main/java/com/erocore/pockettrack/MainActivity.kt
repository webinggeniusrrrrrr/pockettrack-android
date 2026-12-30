package com.erocore.pockettrack

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

private val Purple=Color(0xFF8B78F6); private val Panel=Color(0xFF201E38); private val Mint=Color(0xFF65D6B0); private val Orange=Color(0xFFFFB86B)
private val money=NumberFormat.getCurrencyInstance(Locale("en","NG")).apply{currency=Currency.getInstance("NGN")}
data class Tx(val id:Long,val title:String,val category:String,val amount:Double,val income:Boolean,val date:Long)

class MainActivity:ComponentActivity(){ override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);MobileAds.initialize(this){};setContent{PocketTrack(this)}} }

private fun readTx(c:Context):MutableList<Tx>{
 val a=JSONArray(c.getSharedPreferences("pt",0).getString("tx","[]"))
 return MutableList(a.length()){i->val o=a.getJSONObject(i);Tx(o.getLong("id"),o.getString("title"),o.getString("category"),o.getDouble("amount"),o.getBoolean("income"),o.getLong("date"))}
}
private fun writeTx(c:Context,l:List<Tx>){val a=JSONArray();l.forEach{a.put(JSONObject().put("id",it.id).put("title",it.title).put("category",it.category).put("amount",it.amount).put("income",it.income).put("date",it.date))};c.getSharedPreferences("pt",0).edit().putString("tx",a.toString()).apply()}

@Composable fun PocketTrack(ctx:Context){
 var tx by remember{mutableStateOf(readTx(ctx))};var tab by remember{mutableIntStateOf(0)};var add by remember{mutableStateOf(false)};var dark by remember{mutableStateOf(true)}
 val inc=tx.filter{it.income}.sumOf{it.amount};val exp=tx.filterNot{it.income}.sumOf{it.amount}
 MaterialTheme(colorScheme=if(dark)darkColorScheme(primary=Purple,background=Color(0xFF111124),surface=Panel)else lightColorScheme(primary=Purple)){
 Scaffold(containerColor=MaterialTheme.colorScheme.background,bottomBar={NavigationBar(containerColor=Panel){listOf("Overview","Activity","Budget","Reports").forEachIndexed{i,s->NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Icon(when(i){0->Icons.Default.Home;1->Icons.Default.ReceiptLong;2->Icons.Default.PieChart;else->Icons.Default.BarChart},null)},label={Text(s)})}}},floatingActionButton={FloatingActionButton(onClick={add=true},containerColor=Purple){Icon(Icons.Default.Add,null)}}){p->
 Column(Modifier.fillMaxSize().padding(p).padding(horizontal=16.dp)){
 Row(Modifier.fillMaxWidth().padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("PocketTrack",fontSize=25.sp,fontWeight=FontWeight.Bold);Text("Your money, made clearer",color=Color.Gray,fontSize=12.sp)};IconButton(onClick={dark=!dark}){Icon(Icons.Default.Contrast,"Theme")}}
 when(tab){
 0->{Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(20.dp)){Text("TOTAL BALANCE",color=Color.LightGray,fontSize=11.sp);Text(money.format(inc-exp),fontSize=30.sp,fontWeight=FontWeight.Bold,color=Color.White,modifier=Modifier.padding(vertical=12.dp));Row{Column(Modifier.weight(1f)){Text("Income",color=Color.Gray);Text(money.format(inc),color=Mint,fontWeight=FontWeight.Bold)};Column(Modifier.weight(1f)){Text("Expenses",color=Color.Gray);Text(money.format(exp),color=Orange,fontWeight=FontWeight.Bold)}}}};Text("Recent activity",fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=16.dp));TxList(tx.takeLast(6).reversed())}
 1->{Text("All transactions",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp));TxList(tx.reversed(),onDelete={id->tx=tx.filterNot{it.id==id}.toMutableList();writeTx(ctx,tx)})}
 2->{var budget by remember{mutableStateOf(ctx.getSharedPreferences("pt",0).getFloat("budget",50000f).toString())};Text("Monthly budget",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp));OutlinedTextField(budget,{budget=it},label={Text("Budget (₦)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth());Button(onClick={ctx.getSharedPreferences("pt",0).edit().putFloat("budget",budget.toFloatOrNull()?:0f).apply()},modifier=Modifier.fillMaxWidth()){Text("Save budget")};val b=budget.toDoubleOrNull()?:0.0;Text("${money.format(exp)} spent of ${money.format(b)}",modifier=Modifier.padding(top=20.dp));LinearProgressIndicator(progress={if(b>0)(exp/b).toFloat().coerceIn(0f,1f)else 0f},modifier=Modifier.fillMaxWidth())}
 3->{Text("Reports",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp));Metric("Total income",inc,Mint);Metric("Total expenses",exp,Orange);Text("Expenses by category",fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=20.dp));tx.filterNot{it.income}.groupBy{it.category}.forEach{(k,v)->Row(Modifier.fillMaxWidth().padding(8.dp)){Text(k,Modifier.weight(1f));Text(money.format(v.sumOf{it.amount}))}}}
 }
 Spacer(Modifier.height(8.dp));AndroidView(factory={c->AdView(c).apply{setAdSize(AdSize.BANNER);adUnitId="ca-app-pub-3940256099942544/6300978111";loadAd(AdRequest.Builder().build())}},modifier=Modifier.fillMaxWidth().height(50.dp))
 }
}}
 if(add)AddDialog({add=false}){t->tx=(tx+t).toMutableList();writeTx(ctx,tx);add=false}
 }
}
@Composable fun Metric(s:String,v:Double,c:Color){Row(Modifier.fillMaxWidth().padding(vertical=8.dp)){Text(s,Modifier.weight(1f));Text(money.format(v),color=c,fontWeight=FontWeight.Bold)}}
@Composable fun TxList(list:List<Tx>,onDelete:((Long)->Unit)?=null){if(list.isEmpty())Text("No transactions yet. Tap + to add one.",color=Color.Gray,modifier=Modifier.padding(24.dp))else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){items(list){t->Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)){Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){Icon(if(t.income)Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,null,tint=if(t.income)Mint else Orange);Column(Modifier.weight(1f).padding(start=10.dp)){Text(t.title,fontWeight=FontWeight.SemiBold);Text(t.category+" • "+SimpleDateFormat("dd MMM",Locale.getDefault()).format(Date(t.date)),fontSize=11.sp,color=Color.Gray)};Text((if(t.income)"+" else "−")+money.format(t.amount),fontWeight=FontWeight.Bold,fontSize=12.sp);if(onDelete!=null)IconButton(onClick={onDelete(t.id)}){Icon(Icons.Default.DeleteOutline,"Delete")}}}}}}
@Composable fun AddDialog(close:()->Unit,save:(Tx)->Unit){var title by remember{mutableStateOf("")};var amount by remember{mutableStateOf("")};var category by remember{mutableStateOf("Food")};var income by remember{mutableStateOf(false)};AlertDialog(onDismissRequest=close,title={Text("New transaction")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Row{FilterChip(!income,{income=false},label={Text("Expense")});Spacer(Modifier.width(8.dp));FilterChip(income,{income=true},label={Text("Income")})};OutlinedTextField(title,{title=it},label={Text("Description")});OutlinedTextField(amount,{amount=it},label={Text("Amount (₦)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal));OutlinedTextField(category,{category=it},label={Text("Category")})}},confirmButton={TextButton(onClick={val n=amount.toDoubleOrNull();if(title.isNotBlank()&&n!=null&&n>0)save(Tx(System.currentTimeMillis(),title,category,n,income,System.currentTimeMillis()))}){Text("Save")}},dismissButton={TextButton(onClick=close){Text("Cancel")}})}
