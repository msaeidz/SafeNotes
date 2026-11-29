package com.example.safenotes

import android.app.Application
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.crypto.SecretKey

class NotesViewModel(app: Application) : AndroidViewModel(app) {
    private val store = NoteStore(app)
    private var vault: VaultMeta? = null

    // The derived key lives only in memory and is dropped by lock().
    private var key: SecretKey? = null

    var notes by mutableStateOf<List<Note>>(emptyList())
        private set
    var vaultExists by mutableStateOf(false)
        private set
    var unlocked by mutableStateOf(false)
        private set

    init {
        val data = store.load()
        vault = data.vault
        vaultExists = data.vault != null
        notes = data.notes.sortedByDescending { it.updatedAt }
    }

    private fun persist() = store.save(StoreData(vault, notes))

    suspend fun createVault(password: CharArray) {
        val salt = Crypto.newSalt()
        val (k, meta) = withContext(Dispatchers.Default) {
            val derived = Crypto.deriveKey(password, salt)
            derived to VaultMeta(
                salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                check = Crypto.encrypt(derived, CHECK_TEXT),
            )
        }
        password.fill('\u0000')
        vault = meta
        key = k
        vaultExists = true
        unlocked = true
        persist()
    }

    /** Returns true when the password is right. */
    suspend fun unlock(password: CharArray): Boolean {
        val meta = vault ?: return false
        val k = withContext(Dispatchers.Default) {
            val candidate = Crypto.deriveKey(password, Base64.decode(meta.salt, Base64.NO_WRAP))
            if (Crypto.decrypt(candidate, meta.check) == CHECK_TEXT) candidate else null
        }
        password.fill('\u0000')
        if (k == null) return false
        key = k
        unlocked = true
        return true
    }

    fun lock() {
        key = null
        unlocked = false
    }

    /** Plain text of the note body, or null when it is locked and the vault is closed. */
    fun decryptBody(note: Note): String? =
        if (!note.locked) note.body else key?.let { Crypto.decrypt(it, note.body) }

    /** Returns false when the note is locked but the vault is closed. */
    fun save(id: String?, title: String, body: String, locked: Boolean): Boolean {
        val stored = if (locked) {
            val k = key ?: return false
            Crypto.encrypt(k, body)
        } else {
            body
        }
        val note = Note(
            id = id ?: UUID.randomUUID().toString(),
            title = title.trim(),
            body = stored,
            locked = locked,
            updatedAt = System.currentTimeMillis(),
        )
        notes = (notes.filter { it.id != note.id } + note).sortedByDescending { it.updatedAt }
        persist()
        return true
    }

    fun delete(id: String) {
        notes = notes.filter { it.id != id }
        persist()
    }

    private companion object {
        const val CHECK_TEXT = "safenotes-vault-ok"
    }
}
