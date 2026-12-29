package jp.xfv14a.comiclog

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val PREFERENCES_NAME = "comiclog"
private const val RECORDS_KEY = "records"
private val PURCHASE_STATES = listOf("未購入", "紙で購入", "電子で購入")

private data class ComicRecord(
    val id: Long, val title: String, val ownedVolume: Int, val publishedVolume: Int?,
    val isbn: String, val note: String, val readVolumes: Set<Int> = emptySet(),
    val purchases: Map<Int, String> = emptyMap(), val folders: List<String> = emptyList(),
    val wanted: Boolean = false,
)
private data class BookLookup(val title: String, val series: String, val scannedVolume: Int?)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ComicLogApp() }
    }
}

@Composable
private fun ComicLogApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records = remember { mutableStateListOf<ComicRecord>().apply { addAll(loadRecords(context)) } }
    var title by rememberSaveable { mutableStateOf("") }
    var ownedText by rememberSaveable { mutableStateOf("") }
    var publishedText by rememberSaveable { mutableStateOf("") }
    var isbn by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var folderText by rememberSaveable { mutableStateOf("") }
    var wanted by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var onlyWanted by rememberSaveable { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }
    var lookingUp by remember { mutableStateOf(false) }

    fun persist() = saveRecords(context, records)
    fun update(record: ComicRecord) {
        val index = records.indexOfFirst { it.id == record.id }
        if (index >= 0) {
            records[index] = record.copy(ownedVolume = record.purchases.count { it.value != "未購入" })
            persist()
        }
    }
    fun lookup(scanned: String) {
        isbn = scanned; status = "書誌情報を検索しています…"; lookingUp = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { lookupBook(scanned) }
            lookingUp = false
            if (result == null) status = "書誌情報が見つかりませんでした。作品名を入力してください。"
            else {
                title = result.first.title
                result.first.scannedVolume?.let { ownedText = it.toString() }
                publishedText = result.second?.toString().orEmpty()
                status = if (result.second == null) "作品名を取得しました。刊行最新巻は手入力してください。" else "作品名と検索で見つかった最新巻を入力しました。"
            }
        }
    }
    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).enableAutoZoom().build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                val code = barcode.rawValue.orEmpty().filter(Char::isDigit)
                if (code.length == 13 && (code.startsWith("978") || code.startsWith("979"))) lookup(code)
                else status = "ISBN のバーコードを読み取れませんでした。"
            }.addOnFailureListener { status = "スキャナーを起動できませんでした。Google Play 開発者サービスを確認してください。" }
    }
    val shown = records.filter { r ->
        (!onlyWanted || r.wanted) && (search.isBlank() || r.title.contains(search, true) || r.folders.any { it.contains(search, true) })
    }

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("ComicLog", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("ISBN登録 · 巻ごとの所持と読了", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("作品を追加", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Button(::scan, enabled = !lookingUp) { Text(if (lookingUp) "検索中…" else "ISBN をカメラで読み取る") }
                        if (isbn.isNotBlank()) Text("ISBN: " + isbn, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("作品名") }, singleLine = true)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(publishedText, { publishedText = it.filter(Char::isDigit) }, Modifier.weight(1f),
                                label = { Text("刊行最新巻") }, suffix = { Text("巻") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                            OutlinedTextField(ownedText, { ownedText = it.filter(Char::isDigit) }, Modifier.weight(1f),
                                label = { Text("所持巻数（1巻から）") }, suffix = { Text("巻") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        }
                        OutlinedTextField(folderText, { folderText = it }, Modifier.fillMaxWidth(), label = { Text("フォルダ（カンマ区切り）") }, singleLine = true)
                        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("作品メモ（任意）") }, minLines = 1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(wanted, { wanted = it }); Text("読みたいリストに追加")
                        }
                        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = {
                            val clean = title.trim()
                            if (clean.isNotEmpty()) {
                                val owned = (ownedText.toIntOrNull() ?: 0).coerceIn(0, 200)
                                records.add(0, ComicRecord(System.currentTimeMillis(), clean, owned, publishedText.toIntOrNull(),
                                    isbn, note.trim(), purchases = (1..owned).associateWith { "紙で購入" },
                                    folders = folderText.split(",", "、").map(String::trim).filter(String::isNotBlank).distinct(), wanted = wanted))
                                persist()
                                title = ""; ownedText = ""; publishedText = ""; isbn = ""; note = ""; folderText = ""; wanted = false; status = ""
                            }
                        }, enabled = title.isNotBlank()) { Text("記録を追加") }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("作品名・フォルダを検索") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(onlyWanted, { onlyWanted = it }); Text("読みたい作品だけ")
                    Spacer(Modifier.weight(1f)); Text("${shown.size} / ${records.size} 件", style = MaterialTheme.typography.bodySmall)
                }
                if (shown.isEmpty()) Text(if (records.isEmpty()) "まだ記録がありません。ISBN を読み取るか、作品名を入力してください。" else "一致する作品がありません。")
                else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { r ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                val ownedCount = r.purchases.count { it.value != "未購入" }
                                val publishedCount = r.publishedVolume
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        publishedCount?.let { "${ownedCount} / ${it}巻" } ?: "${ownedCount}巻 所持",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (publishedCount != null && ownedCount >= publishedCount) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (publishedCount != null && ownedCount >= publishedCount) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                                }
                                Text("読了 ${r.readVolumes.size}巻", style = MaterialTheme.typography.bodySmall)
                                if (r.folders.isNotEmpty()) Text("フォルダ: " + r.folders.joinToString(" / "), style = MaterialTheme.typography.bodySmall)
                                if (r.wanted) Text("読みたい", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                                if (r.isbn.isNotBlank()) Text("ISBN: " + r.isbn, style = MaterialTheme.typography.bodySmall)
                                if (r.note.isNotBlank()) Text(r.note)
                                val total = (r.publishedVolume ?: maxOf(r.ownedVolume, r.purchases.keys.maxOrNull() ?: 1)).coerceIn(1, 100)
                                (1..total).forEach { v ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${v}巻")
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(v in r.readVolumes, { checked ->
                                                update(r.copy(readVolumes = if (checked) r.readVolumes + v else r.readVolumes - v))
                                            })
                                            Text("読了", style = MaterialTheme.typography.labelSmall)
                                            OutlinedButton(onClick = {
                                                val current = r.purchases[v] ?: "未購入"
                                                val next = PURCHASE_STATES[(PURCHASE_STATES.indexOf(current) + 1) % PURCHASE_STATES.size]
                                                val purchases = r.purchases.toMutableMap()
                                                if (next == "未購入") purchases.remove(v) else purchases[v] = next
                                                update(r.copy(purchases = purchases))
                                            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                                Text(r.purchases[v] ?: "未購入", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton({ update(r.copy(wanted = !r.wanted)) }) { Text(if (r.wanted) "読みたい解除" else "読みたいに追加") }
                                    OutlinedButton({ records.removeAll { it.id == r.id }; persist() }) { Text("削除") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun lookupBook(isbn: String): Pair<BookLookup, Int?>? = runCatching {
    val record = URL("https://api.openbd.jp/v1/get?isbn=$isbn").readJsonArray().optJSONObject(0) ?: return@runCatching null
    val summary = record.optJSONObject("summary") ?: JSONObject()
    val onixTitle = record.optJSONObject("onix")?.optJSONObject("DescriptiveDetail")?.optJSONObject("TitleDetail")
        ?.optJSONObject("TitleElement")?.optJSONObject("TitleText")?.optString("content").orEmpty()
    val bookTitle = summary.optString("title").ifBlank { onixTitle }
    if (bookTitle.isBlank()) return@runCatching null
    val series = summary.optString("series").ifBlank { bookTitle }
    val volume = summary.optString("volume").toIntOrNull() ?: volumeNumber(bookTitle, series)
    BookLookup(bookTitle, series, volume) to findLatestGoogleBooksVolume(series)
}.getOrNull()

private fun findLatestGoogleBooksVolume(series: String): Int? = runCatching {
    val query = URLEncoder.encode("intitle:$series", Charsets.UTF_8.name())
    val items = URL("https://www.googleapis.com/books/v1/volumes?q=$query&maxResults=40&orderBy=newest").readJsonObject().optJSONArray("items")
        ?: return@runCatching null
    (0 until items.length()).mapNotNull { i ->
        volumeNumber(items.optJSONObject(i)?.optJSONObject("volumeInfo")?.optString("title").orEmpty(), series)
    }.maxOrNull()
}.getOrNull()

private fun volumeNumber(title: String, series: String): Int? {
    val prefix = Regex("(?i)^" + Regex.escape(series) + "[\\s　,，:：#-]*(\\d{1,3})(?:\\b|巻)").find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (prefix != null) return prefix
    val match = Regex("(?i)(?:\\bvol(?:ume)?\\.?\\s*|第\\s*)(\\d{1,3})|(?:^|[\\s　])(\\d{1,3})\\s*巻").find(title) ?: return null
    return (match.groupValues.getOrNull(1)?.takeIf(String::isNotBlank) ?: match.groupValues.getOrNull(2))?.toIntOrNull()
}
private fun URL.readJsonArray(): JSONArray = (openConnection() as HttpURLConnection).run {
    connectTimeout = 8000; readTimeout = 8000; inputStream.bufferedReader().use { JSONArray(it.readText()) }
}
private fun URL.readJsonObject(): JSONObject = (openConnection() as HttpURLConnection).run {
    connectTimeout = 8000; readTimeout = 8000; inputStream.bufferedReader().use { JSONObject(it.readText()) }
}

private fun loadRecords(context: Context): List<ComicRecord> = runCatching {
    val text = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).getString(RECORDS_KEY, "[]") ?: "[]"
    val json = JSONArray(text)
    List(json.length()) { i ->
        val item = json.getJSONObject(i)
        val legacyOwned = item.optInt("ownedVolume", item.optInt("volume", 0)).coerceAtLeast(0)
        val storedPurchases = item.optJSONObject("purchases")
        val purchases = if (storedPurchases != null) buildMap {
            storedPurchases.keys().forEach { key -> key.toIntOrNull()?.let { put(it, storedPurchases.optString(key)) } }
        } else (1..legacyOwned.coerceAtMost(200)).associateWith { "紙で購入" }
        val reads = item.optJSONArray("readVolumes")
        val folders = item.optJSONArray("folders")
        ComicRecord(
            id = item.getLong("id"), title = item.getString("title"),
            ownedVolume = purchases.count { it.value != "未購入" },
            publishedVolume = if (item.isNull("publishedVolume")) null else item.optInt("publishedVolume", 0).takeIf { it > 0 },
            isbn = item.optString("isbn", ""), note = item.optString("note", ""),
            readVolumes = if (reads == null) emptySet() else (0 until reads.length()).map { reads.optInt(it) }.filter { it > 0 }.toSet(),
            purchases = purchases,
            folders = if (folders == null) emptyList() else (0 until folders.length()).map { folders.optString(it) }.filter(String::isNotBlank),
            wanted = item.optBoolean("wanted", false),
        )
    }
}.getOrDefault(emptyList())

private fun saveRecords(context: Context, records: List<ComicRecord>) {
    val json = JSONArray()
    records.forEach { r ->
        val purchases = JSONObject(); r.purchases.forEach { (v, state) -> purchases.put(v.toString(), state) }
        val reads = JSONArray(); r.readVolumes.sorted().forEach { reads.put(it) }
        val folders = JSONArray(); r.folders.forEach { folders.put(it) }
        json.put(JSONObject().put("id", r.id).put("title", r.title)
            .put("ownedVolume", r.purchases.count { it.value != "未購入" })
            .put("publishedVolume", r.publishedVolume ?: JSONObject.NULL).put("isbn", r.isbn).put("note", r.note)
            .put("purchases", purchases).put("readVolumes", reads).put("folders", folders).put("wanted", r.wanted))
    }
    context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).edit().putString(RECORDS_KEY, json.toString()).apply()
}
