package jp.xfv14a.comiclog

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.code.scanner.GmsBarcodeScannerOptions
import com.google.android.gms.code.scanner.GmsBarcodeScanning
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

private data class ComicRecord(
    val id: Long,
    val title: String,
    val ownedVolume: Int,
    val publishedVolume: Int?,
    val isbn: String,
    val note: String,
)

private data class BookLookup(
    val title: String,
    val series: String,
    val scannedVolume: Int?,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ComicLogApp()
        }
    }
}

@Composable
private fun ComicLogApp() {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val records = remember {
        mutableStateListOf<ComicRecord>().apply {
            addAll(loadRecords(context))
        }
    }

    var title by rememberSaveable { mutableStateOf("") }
    var ownedVolumeText by rememberSaveable { mutableStateOf("") }
    var publishedVolumeText by rememberSaveable { mutableStateOf("") }
    var isbn by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var statusMessage by rememberSaveable { mutableStateOf("") }
    var isLookingUp by remember { mutableStateOf(false) }

    fun persist() {
        saveRecords(context, records)
    }

    fun lookupIsbn(scannedIsbn: String) {
        isbn = scannedIsbn
        statusMessage = "書誌情報を検索しています…"
        isLookingUp = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                lookupBook(scannedIsbn)
            }
            isLookingUp = false
            if (result == null) {
                statusMessage = "書誌情報が見つかりませんでした。作品名を入力してください。"
            } else {
                title = result.first.title
                if (result.first.scannedVolume != null) {
                    ownedVolumeText = result.first.scannedVolume.toString()
                }
                publishedVolumeText = result.second?.toString().orEmpty()
                statusMessage = if (result.second == null) {
                    "作品名を取得しました。刊行最新巻は手入力してください。"
                } else {
                    "作品名と、検索で見つかった最新巻を入力しました。"
                }
            }
        }
    }

    fun startIsbnScan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnSuccessListener { barcode ->
                val scanned = barcode.rawValue.orEmpty().filter(Char::isDigit)
                if (scanned.length == 13 && (scanned.startsWith("978") || scanned.startsWith("979"))) {
                    lookupIsbn(scanned)
                } else {
                    statusMessage = "ISBN のバーコードを読み取れませんでした。"
                }
            }
            .addOnFailureListener {
                statusMessage = "スキャナーを起動できませんでした。Google Play 開発者サービスを確認してください。"
            }
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(16.dp),
            ) {
                Text(
                    text = "ComicLog",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "ISBN から作品を登録して、所持巻を記録",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "作品を追加",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Button(
                            onClick = ::startIsbnScan,
                            enabled = !isLookingUp,
                        ) {
                            Text(if (isLookingUp) "検索中…" else "ISBN をカメラで読み取る")
                        }
                        if (isbn.isNotBlank()) {
                            Text("ISBN: $isbn", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("作品名") },
                            singleLine = true,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = publishedVolumeText,
                                onValueChange = { publishedVolumeText = it.filter(Char::isDigit) },
                                modifier = Modifier.weight(1f),
                                label = { Text("刊行最新巻") },
                                suffix = { Text("巻") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = ownedVolumeText,
                                onValueChange = { ownedVolumeText = it.filter(Char::isDigit) },
                                modifier = Modifier.weight(1f),
                                label = { Text("所持巻数") },
                                suffix = { Text("巻") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                            )
                        }
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("感想（任意）") },
                            minLines = 1,
                        )
                        if (statusMessage.isNotBlank()) {
                            Text(
                                text = statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = {
                                val cleanTitle = title.trim()
                                if (cleanTitle.isNotEmpty()) {
                                    records.add(
                                        0,
                                        ComicRecord(
                                            id = System.currentTimeMillis(),
                                            title = cleanTitle,
                                            ownedVolume = ownedVolumeText.toIntOrNull() ?: 0,
                                            publishedVolume = publishedVolumeText.toIntOrNull(),
                                            isbn = isbn,
                                            note = note.trim(),
                                        ),
                                    )
                                    persist()
                                    title = ""
                                    ownedVolumeText = ""
                                    publishedVolumeText = ""
                                    isbn = ""
                                    note = ""
                                    statusMessage = ""
                                }
                            },
                            enabled = title.isNotBlank(),
                        ) {
                            Text("記録を追加")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "記録 ${records.size} 件",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (records.isEmpty()) {
                    Text(
                        text = "まだ記録がありません。ISBN を読み取るか、作品名を入力してください。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(records, key = { it.id }) { record ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = record.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = buildString {
                                            record.publishedVolume?.let { append("刊行: ${it}巻まで  •  ") }
                                            append("所持: ${record.ownedVolume}巻")
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    if (record.isbn.isNotBlank()) {
                                        Text("ISBN: ${record.isbn}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (record.note.isNotBlank()) {
                                        Text(
                                            text = record.note,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                val index = records.indexOfFirst { it.id == record.id }
                                                if (index >= 0) {
                                                    records[index] = record.copy(ownedVolume = record.ownedVolume + 1)
                                                    persist()
                                                }
                                            },
                                            enabled = record.publishedVolume == null ||
                                                record.ownedVolume < record.publishedVolume,
                                        ) {
                                            Text("所持巻 +1")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                records.removeAll { it.id == record.id }
                                                persist()
                                            },
                                        ) {
                                            Text("削除")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun lookupBook(isbn: String): Pair<BookLookup, Int?>? {
    return runCatching {
        val openBd = URL("https://api.openbd.jp/v1/get?isbn=$isbn").readJsonArray()
        val record = openBd.optJSONObject(0) ?: return@runCatching null
        val summary = record.optJSONObject("summary") ?: JSONObject()
        val onixTitle = record.optJSONObject("onix")
            ?.optJSONObject("DescriptiveDetail")
            ?.optJSONObject("TitleDetail")
            ?.optJSONObject("TitleElement")
            ?.optJSONObject("TitleText")
            ?.optString("content")
            .orEmpty()
        val bookTitle = summary.optString("title").ifBlank { onixTitle }
        if (bookTitle.isBlank()) return@runCatching null
        val series = summary.optString("series").ifBlank { bookTitle }
        val scannedVolume = summary.optString("volume").toIntOrNull()
            ?: volumeNumber(bookTitle, series)
        val latestVolume = findLatestGoogleBooksVolume(series)
        BookLookup(bookTitle, series, scannedVolume) to latestVolume
    }.getOrNull()
}

private fun findLatestGoogleBooksVolume(series: String): Int? {
    return runCatching {
        val query = URLEncoder.encode("intitle:$series", Charsets.UTF_8.name())
        val json = URL(
            "https://www.googleapis.com/books/v1/volumes?q=$query&maxResults=40&orderBy=newest",
        ).readJsonObject()
        val items = json.optJSONArray("items") ?: return@runCatching null
        val candidates = (0 until items.length()).mapNotNull { index ->
            val title = items.optJSONObject(index)
                ?.optJSONObject("volumeInfo")
                ?.optString("title")
                .orEmpty()
            volumeNumber(title, series)
        }
        candidates.maxOrNull()
    }.getOrNull()
}

private fun volumeNumber(title: String, series: String): Int? {
    val seriesPrefix = Regex(
        "(?i)^${Regex.escape(series)}[\\s　,，:：#-]*(\\d{1,3})(?:\\b|巻)",
    ).find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (seriesPrefix != null) return seriesPrefix
    val explicitVolume = Regex(
        "(?i)(?:\\bvol(?:ume)?\\.?\\s*|第\\s*)(\\d{1,3})|(?:^|[\\s　])(\\d{1,3})\\s*巻",
    ).find(title) ?: return null
    return (explicitVolume.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
        ?: explicitVolume.groupValues.getOrNull(2))?.toIntOrNull()
}

private fun URL.readJsonArray(): JSONArray =
    (openConnection() as HttpURLConnection).run {
        connectTimeout = 8000
        readTimeout = 8000
        inputStream.bufferedReader().use { JSONArray(it.readText()) }
    }

private fun URL.readJsonObject(): JSONObject =
    (openConnection() as HttpURLConnection).run {
        connectTimeout = 8000
        readTimeout = 8000
        inputStream.bufferedReader().use { JSONObject(it.readText()) }
    }

private fun loadRecords(context: Context): List<ComicRecord> {
    return runCatching {
        val stored = context
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(RECORDS_KEY, "[]")
            ?: "[]"
        val json = JSONArray(stored)
        List(json.length()) { index ->
            val item = json.getJSONObject(index)
            ComicRecord(
                id = item.getLong("id"),
                title = item.getString("title"),
                ownedVolume = item.optInt("ownedVolume", item.optInt("volume", 0)),
                publishedVolume = if (item.isNull("publishedVolume")) null
                    else item.optInt("publishedVolume", 0).takeIf { it > 0 },
                isbn = item.optString("isbn", ""),
                note = item.optString("note", ""),
            )
        }
    }.getOrDefault(emptyList())
}

private fun saveRecords(context: Context, records: List<ComicRecord>) {
    val json = JSONArray()
    records.forEach { record ->
        json.put(
            JSONObject()
                .put("id", record.id)
                .put("title", record.title)
                .put("ownedVolume", record.ownedVolume)
                .put("publishedVolume", record.publishedVolume ?: JSONObject.NULL)
                .put("isbn", record.isbn)
                .put("note", record.note),
        )
    }
    context
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(RECORDS_KEY, json.toString())
        .apply()
}
