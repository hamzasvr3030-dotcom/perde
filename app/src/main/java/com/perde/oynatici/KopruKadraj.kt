package com.perde.oynatici

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kopru.sync.Kopru
import kopru.sync.Kopru.isDeleted
import kopru.sync.Kopru.str
import kopru.sync.Kopru.upd
import kopru.sync.Table
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** Claude'un (ya da kullanıcının) eklediği "sonra izle/dinle" öğesi. */
data class LaterItem(val id: String, val url: String, val title: String, val note: String, val kind: String, val done: Boolean, val created: Long, val updated: Long)

/** "Sonra" listesi: Köprü ile eşitlenir, telefonda Prefs'te tutulur. */
object Later {
    val items = mutableStateListOf<LaterItem>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val a = JSONArray(Prefs.sp.getString("kopru_later", "[]"))
            for (i in 0 until a.length()) a.getJSONObject(i).let { o ->
                items += LaterItem(o.getString("id"), o.optString("url"), o.optString("title"), o.optString("note"), o.optString("kind", "izle"),
                    o.optBoolean("done"), o.optLong("created"), o.optLong("updated"))
            }
        }
    }

    private fun save() {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("url", it.url).put("title", it.title).put("note", it.note).put("kind", it.kind).put("done", it.done).put("created", it.created).put("updated", it.updated)) }
        Prefs.sp.edit().putString("kopru_later", a.toString()).apply()
    }

    fun put(x: LaterItem) { val i = items.indexOfFirst { it.id == x.id }; if (i >= 0) items[i] = x else items.add(0, x); save() }
    fun remove(id: String) { items.removeAll { it.id == id }; save() }
    fun setDone(ctx: Context, id: String, done: Boolean) {
        items.firstOrNull { it.id == id }?.let { put(it.copy(done = done, updated = System.currentTimeMillis())) }
        Kopru.poke(ctx, 1500)
    }
    fun delete(ctx: Context, id: String) { remove(id); Kopru.poke(ctx, 1500) }
    val pending get() = items.filter { !it.done }
}

object KopruLater : Table {
    override val path = "kadraj/queue"

    override suspend fun local(): List<JSONObject> { Later.load(); return Later.items.map {
        JSONObject().put("id", it.id).put("created", it.created).put("updated", it.updated).put("url", it.url).put("title", it.title)
            .put("note", it.note).put("kind", it.kind).put("done", if (it.done) 1 else 0).put("source", "kadraj")
    } }

    override suspend fun apply(rows: List<JSONObject>) {
        Later.load()
        for (r in rows) {
            val id = r.getString("id")
            val cur = Later.items.firstOrNull { it.id == id }
            if (r.isDeleted()) { if (cur != null && cur.updated <= r.upd()) Later.remove(id); continue }
            if (cur != null && cur.updated >= r.upd()) continue
            Later.put(LaterItem(id, r.str("url").orEmpty(), r.str("title").orEmpty(), r.str("note").orEmpty(), r.str("kind") ?: "izle",
                r.optInt("done") == 1, r.optLong("created").takeIf { it > 0 } ?: r.upd(), r.upd()))
        }
    }
}

/** Son 60 günün dinleme/izleme özeti (gün + parça başına kaç kez). Yalnızca gönderilir. */
class KopruPlays(private val ctx: Context) : Table {
    override val path = "kadraj/plays"
    override val pushOnly = true
    override val sendDeletes = false

    override suspend fun local(): List<JSONObject> {
        if (ListenLog.all().isEmpty()) ListenLog.loadNow(ctx)
        val zone = ZoneId.systemDefault()
        val from = System.currentTimeMillis() - 60L * 86_400_000L
        return ListenLog.all().filter { it.at >= from }
            .groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().toString() to it.key }
            .map { (k, l) ->
                val (day, key) = k
                val f = l.first()
                JSONObject().put("id", "p:$day:${Integer.toHexString(key.hashCode())}").put("day", day)
                    .put("created", l.minOf { it.at }).put("updated", l.maxOf { it.at })
                    .put("title", f.title.ifBlank { File(key).nameWithoutExtension }.take(500)).put("artist", f.artist.take(300))
                    .put("kind", if (f.video) "video" else "muzik").put("plays", l.size).put("minutes", 0).put("source", "kadraj")
            }
    }

    override suspend fun apply(rows: List<JSONObject>) {}
}

/** Bekleyen "sonra" öğeleri (Claude'dan gelenler). Boşsa hiç görünmez. */
@Composable
fun LaterCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Later.load() }
    val list = Later.pending
    if (list.isEmpty()) return
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sonra izle / dinle · ${list.size}", fontWeight = FontWeight.SemiBold)
            Text("Claude'la konuşurken eklenenler", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            list.take(8).forEach { x ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((if (x.kind == "dinle") "♪ " else "▶ ") + x.title.ifBlank { x.url }, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                        if (x.note.isNotBlank()) Text(x.note, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (x.url.isNotBlank()) TextButton(onClick = { AppState.sharedUrl = x.url; AppState.openNet++ }) { Text("Aç") }
                    TextButton(onClick = { Later.setDone(ctx, x.id, true) }) { Text("✓") }
                    TextButton(onClick = { Later.delete(ctx, x.id) }) { Text("✕") }
                }
            }
        }
    }
}
