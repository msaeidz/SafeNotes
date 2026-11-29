package com.example.safenotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** [body] is plain text, or Base64(IV + ciphertext) when [locked] is true. */
data class Note(
    val id: String,
    val title: String,
    val body: String,
    val locked: Boolean,
    val updatedAt: Long,
)

/** Salt for the password key, plus a small encrypted token used to check the password. */
data class VaultMeta(val salt: String, val check: String)

data class StoreData(val vault: VaultMeta?, val notes: List<Note>)

class NoteStore(context: Context) {
    private val dir = context.filesDir
    private val file = File(dir, "notes.json")

    fun load(): StoreData {
        if (!file.exists()) return StoreData(null, emptyList())
        return try {
            val root = JSONObject(file.readText())
            val v = root.optJSONObject("vault")
            val vault = v?.let { VaultMeta(it.getString("salt"), it.getString("check")) }
            val arr = root.optJSONArray("notes") ?: JSONArray()
            val notes = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Note(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    body = o.getString("body"),
                    locked = o.getBoolean("locked"),
                    updatedAt = o.getLong("updatedAt"),
                )
            }
            StoreData(vault, notes)
        } catch (e: Exception) {
            // Keep the unreadable file instead of overwriting it with an empty one.
            file.renameTo(File(dir, "notes.json.corrupt-${System.currentTimeMillis()}"))
            StoreData(null, emptyList())
        }
    }

    fun save(data: StoreData) {
        val root = JSONObject()
        data.vault?.let {
            root.put("vault", JSONObject().put("salt", it.salt).put("check", it.check))
        }
        val arr = JSONArray()
        data.notes.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("body", it.body)
                    .put("locked", it.locked)
                    .put("updatedAt", it.updatedAt)
            )
        }
        root.put("notes", arr)

        val tmp = File(dir, "notes.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
