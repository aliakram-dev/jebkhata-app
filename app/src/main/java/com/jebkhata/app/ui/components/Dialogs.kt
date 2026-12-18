package com.jebkhata.app.ui.components

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.ui.theme.C
import com.jebkhata.app.ui.theme.Tints

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = if (danger) C.loss else C.brand) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = C.card,
    )
}

/** One text box in a dialog. Used for names, budgets and similar. */
@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    number: Boolean = false,
    allowEmpty: Boolean = false,
    helper: String? = null,
) {
    var text by remember { mutableStateOf(initial) }
    val ok = allowEmpty || text.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text(label) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
                        capitalization = if (number) KeyboardCapitalization.None else KeyboardCapitalization.Words,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (helper != null) Text(helper, color = C.muted, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(text.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = C.card,
    )
}

/** Set or clear a monthly budget. Empty means no budget. */
@Composable
fun BudgetDialog(category: Category, onSave: (Long?) -> Unit, onDismiss: () -> Unit) {
    TextInputDialog(
        title = "Budget for ${category.name}",
        label = "Monthly budget (Rs)",
        initial = category.budget?.toString() ?: "",
        number = true,
        allowEmpty = true,
        helper = "Leave empty for no budget.",
        onSave = { onSave(Money.parse(it)) },
        onDismiss = onDismiss,
    )
}

/** Pick one item from a short list, like the account. */
@Composable
fun <T> PickDialog(title: String, items: List<T>, selected: T?, label: (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                items.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(item); onDismiss() }.heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = item == selected, onClick = { onPick(item); onDismiss() })
                        Text(label(item))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = C.card,
    )
}

/** Add or edit a category: name, icon and colour. */
@Composable
fun CategoryDialog(
    initial: Category?,
    type: TxnType,
    onSave: (Category) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var icon by remember { mutableStateOf(initial?.icon ?: "other") }
    var color by remember { mutableStateOf(initial?.color ?: "teal") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New category" else "Edit category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text("Icon", color = C.muted)
                Spacer(Modifier.height(6.dp))
                CatIcons.all.keys.filter { it != "lost" }.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        row.forEach { key ->
                            Box(Modifier.clip(TileShape).clickable { icon = key }) {
                                CategoryIcon(CatIcons.of(key), color, size = 42.dp, selected = key == icon)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Colour", color = C.muted)
                Spacer(Modifier.height(6.dp))
                Tints.all.keys.filter { it != "brown" }.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        row.forEach { key ->
                            val t = Tints.of(key)
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(t.fg).clickable { color = key },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (key == color) Icon(Icons.Filled.Check, "Selected", tint = Color.White)
                            }
                        }
                    }
                }
                if (onDelete != null) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { onDelete(); onDismiss() }) { Text("Delete category", color = C.loss) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val c = initial?.copy(name = name.trim(), icon = icon, color = color)
                    ?: Category(0, name.trim(), type, icon, color)
                onSave(c)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = C.card,
    )
}

/** Add or edit a person. "Pick from contacts" fills the name and number without asking for contacts permission. */
@Composable
fun PersonDialog(initial: Person?, onSave: (Person) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null, null, null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.let { if (name.isBlank()) name = it }
                        c.getString(1)?.let { phone = it }
                    }
                }
            } catch (_: Exception) {
                // Some phones don't share the contact. The user can type it instead.
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New person" else "Edit person") },
        text = {
            Column {
                OutlinedButton(
                    onClick = {
                        try {
                            picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                        } catch (_: Exception) {
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Contacts, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Pick from contacts")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it }, label = { Text("Phone (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Used for WhatsApp reminders.", color = C.muted, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val p = initial?.copy(name = name.trim(), phone = phone.trim()) ?: Person(0, name.trim(), phone.trim())
                onSave(p)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = C.card,
    )
}
