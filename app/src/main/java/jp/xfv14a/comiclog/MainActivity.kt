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
import androidx.compose.foundation.layout.weight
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
import org.json.JSONArray
import org.json.JSONObject

private const val PREFERENCES_NAME = "comiclog"
private const val RECORDS_KEY = "records"

private data class ComicRecord(
    val id: Long,
    val title: String,
    val volume: Int,
    val note: String,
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
    val records = remember {
        mutableStateListOf<ComicRecord>().apply {
            addAll(loadRecords(context))
        }
    }

    var title by rememberSaveable { mutableStateOf("") }
    var volumeText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }

    fun persist() {
        saveRecords(context, records)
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
                    text = "読んだ巻数と感想を、まとめて記録",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "作品を追加",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("作品名") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = volumeText,
                            onValueChange = { volumeText = it.filter(Char::isDigit) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("読んだ巻数") },
                            suffix = { Text("巻") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("感想（任意）") },
                            minLines = 2,
                        )
                        Button(
                            onClick = {
                                val cleanTitle = title.trim()
                                if (cleanTitle.isNotEmpty()) {
                                    records.add(
                                        0,
                                        ComicRecord(
                                            id = System.currentTimeMillis(),
                                            title = cleanTitle,
                                            volume = volumeText.toIntOrNull() ?: 0,
                                            note = note.trim(),
                                        ),
                                    )
                                    persist()
                                    title = ""
                                    volumeText = ""
                                    note = ""
                                }
                            },
                            enabled = title.isNotBlank(),
                        ) {
                            Text("記録を追加")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "記録 ${records.size} 件",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (records.isEmpty()) {
                    Text(
                        text = "まだ記録がありません。上のフォームから作品を追加できます。",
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
                                        text = "読了：${record.volume}巻まで",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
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
                                                    records[index] = record.copy(volume = record.volume + 1)
                                                    persist()
                                                }
                                            },
                                        ) {
                                            Text("+1巻")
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
                volume = item.optInt("volume", 0),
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
                .put("volume", record.volume)
                .put("note", record.note),
        )
    }
    context
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(RECORDS_KEY, json.toString())
        .apply()
}
