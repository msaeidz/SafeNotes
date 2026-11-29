package com.example.safenotes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- navigation

@Composable
fun App(vm: NotesViewModel) {
    // null = list, "" = new note, anything else = id of the note being edited
    var screen by remember { mutableStateOf<String?>(null) }
    val current = screen
    if (current == null) {
        NoteListScreen(vm, onOpen = { screen = it }, onNew = { screen = "" })
    } else {
        EditorScreen(vm, noteId = current.ifEmpty { null }, onClose = { screen = null })
    }
}

// ---------------------------------------------------------------- list

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(vm: NotesViewModel, onOpen: (String) -> Unit, onNew: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val shown = vm.notes.filter {
        q.isEmpty() ||
            it.title.contains(q, ignoreCase = true) ||
            (!it.locked && it.body.contains(q, ignoreCase = true))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("یادداشت امن") },
                actions = {
                    if (vm.unlocked) {
                        IconButton(onClick = { vm.lock() }) {
                            Icon(Icons.Filled.Lock, contentDescription = "قفل کردن گاوصندوق")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNew) {
                Icon(Icons.Filled.Add, contentDescription = "یادداشت جدید")
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("جستجو") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (vm.notes.isEmpty()) {
                            "هنوز یادداشتی نداری.\nبا دکمه‌ی + اولین یادداشتت را بنویس."
                        } else {
                            "چیزی پیدا نشد."
                        },
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(shown, key = { it.id }) { note ->
                        NoteCard(note, onClick = { onOpen(note.id) })
                    }
                }
            }
        }
    }
}

@Composable
fun NoteCard(note: Note, onClick: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (note.locked) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (note.locked) {
                    "قفل‌شده — با رمز گاوصندوق باز می‌شود"
                } else {
                    note.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(note.updatedAt)),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

// ---------------------------------------------------------------- editor

sealed interface EditorDialog {
    class CreateVault(val then: () -> Unit) : EditorDialog
    class Unlock(val then: () -> Unit, val closeOnCancel: Boolean) : EditorDialog
    object ConfirmDiscard : EditorDialog
    object ConfirmDelete : EditorDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: NotesViewModel, noteId: String?, onClose: () -> Unit) {
    val original = remember(noteId) { vm.notes.firstOrNull { it.id == noteId } }

    var title by remember { mutableStateOf(original?.title ?: "") }
    var locked by remember { mutableStateOf(original?.locked ?: false) }
    var loaded by remember { mutableStateOf(original?.locked != true) }
    var body by remember { mutableStateOf(if (original?.locked == true) "" else original?.body ?: "") }
    var baseBody by remember { mutableStateOf(body) }
    var dialog by remember { mutableStateOf<EditorDialog?>(null) }

    // Opening a locked note: decrypt right away if the vault is open, otherwise ask for the password.
    LaunchedEffect(Unit) {
        if (original != null && original.locked) {
            val plain = vm.decryptBody(original)
            if (plain != null) {
                body = plain
                baseBody = plain
                loaded = true
            } else {
                dialog = EditorDialog.Unlock(
                    then = {
                        val p = vm.decryptBody(original) ?: ""
                        body = p
                        baseBody = p
                        loaded = true
                    },
                    closeOnCancel = true,
                )
            }
        }
    }

    val dirty = loaded && (
        title != (original?.title ?: "") ||
            body != baseBody ||
            locked != (original?.locked ?: false)
        )

    fun requestClose() {
        if (dirty) dialog = EditorDialog.ConfirmDiscard else onClose()
    }

    fun save() {
        val finalTitle = title.ifBlank { "بدون عنوان" }
        if (vm.save(original?.id, finalTitle, body, locked)) {
            onClose()
        } else {
            // The vault was closed while editing (for example the app went to the background).
            dialog = EditorDialog.Unlock(
                then = { if (vm.save(original?.id, finalTitle, body, locked)) onClose() },
                closeOnCancel = false,
            )
        }
    }

    BackHandler { requestClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "یادداشت جدید" else "ویرایش یادداشت") },
                navigationIcon = {
                    IconButton(onClick = { requestClose() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                actions = {
                    if (original != null) {
                        IconButton(onClick = { dialog = EditorDialog.ConfirmDelete }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف")
                        }
                    }
                    IconButton(
                        onClick = { save() },
                        enabled = loaded && (title.isNotBlank() || body.isNotBlank()),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "ذخیره")
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("عنوان") },
                singleLine = true,
                enabled = loaded,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("جزئیات") },
                enabled = loaded,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("قفل با رمز گاوصندوق")
                    Text(
                        "جزئیات این یادداشت رمز می‌شود (AES-256). عنوان رمز نمی‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = locked,
                    enabled = loaded,
                    onCheckedChange = { want ->
                        when {
                            !want -> locked = false
                            !vm.vaultExists -> dialog = EditorDialog.CreateVault { locked = true }
                            !vm.unlocked -> dialog = EditorDialog.Unlock({ locked = true }, false)
                            else -> locked = true
                        }
                    },
                )
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        is EditorDialog.CreateVault -> CreateVaultDialog(
            vm = vm,
            onDismiss = { dialog = null },
            onDone = {
                dialog = null
                d.then()
            },
        )
        is EditorDialog.Unlock -> UnlockDialog(
            vm = vm,
            onDismiss = {
                dialog = null
                if (d.closeOnCancel) onClose()
            },
            onDone = {
                dialog = null
                d.then()
            },
        )
        EditorDialog.ConfirmDiscard -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("تغییرات ذخیره نشده") },
            text = { Text("از تغییرات صرف‌نظر می‌کنی؟") },
            confirmButton = { TextButton(onClick = onClose) { Text("بله، صرف‌نظر") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("ادامه‌ی ویرایش") } },
        )
        EditorDialog.ConfirmDelete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("حذف یادداشت") },
            text = { Text("این یادداشت برای همیشه پاک می‌شود.") },
            confirmButton = {
                TextButton(onClick = {
                    original?.id?.let { vm.delete(it) }
                    onClose()
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("لغو") } },
        )
    }
}

// ---------------------------------------------------------------- password dialogs

@Composable
fun CreateVaultDialog(vm: NotesViewModel, onDismiss: () -> Unit, onDone: () -> Unit) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val error = when {
        p1.isNotEmpty() && p1.length < 8 -> "رمز باید حداقل ۸ کاراکتر باشد."
        p2.isNotEmpty() && p1 != p2 -> "تکرار رمز یکسان نیست."
        else -> null
    }
    val ok = p1.length >= 8 && p1 == p2

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("ساخت گاوصندوق") },
        text = {
            Column {
                Text(
                    "یک رمز اصلی انتخاب کن. اگر آن را فراموش کنی، یادداشت‌های قفل‌شده هیچ راه بازیابی‌ای ندارند.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = p1,
                    onValueChange = { p1 = it },
                    label = { Text("رمز") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = p2,
                    onValueChange = { p2 = it },
                    label = { Text("تکرار رمز") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = ok && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        vm.createVault(p1.toCharArray())
                        busy = false
                        onDone()
                    }
                },
            ) { Text(if (busy) "در حال ساخت…" else "ساخت") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("لغو") }
        },
    )
}

@Composable
fun UnlockDialog(vm: NotesViewModel, onDismiss: () -> Unit, onDone: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("باز کردن گاوصندوق") },
        text = {
            Column {
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        wrong = false
                    },
                    label = { Text("رمز گاوصندوق") },
                    singleLine = true,
                    isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (wrong) {
                    Spacer(Modifier.height(8.dp))
                    Text("رمز اشتباه است.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val ok = vm.unlock(password.toCharArray())
                        busy = false
                        if (ok) onDone() else wrong = true
                    }
                },
            ) { Text(if (busy) "در حال بررسی…" else "باز کن") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("لغو") }
        },
    )
}
