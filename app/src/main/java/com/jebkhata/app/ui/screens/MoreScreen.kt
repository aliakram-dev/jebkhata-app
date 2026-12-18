package com.jebkhata.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jebkhata.app.BuildConfig
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.SwitchRow
import com.jebkhata.app.ui.components.TextInputDialog
import com.jebkhata.app.ui.components.ValueRow
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate

/** More tab: name, categories, accounts, app lock, backup and a plain explanation of the numbers. */
@Composable
fun MoreScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val context = LocalContext.current

    var name by remember { mutableStateOf(repo.prefs.userName) }
    var hasPin by remember { mutableStateOf(repo.prefs.hasPin) }
    var editName by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    var showHow by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<String?>(null) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(repo.exportJson().toByteArray()) }
            toast("Backup saved.")
        } catch (e: Exception) {
            toast("Couldn't save the backup.")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            pendingImport = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        } catch (e: Exception) {
            toast("Couldn't open that file.")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text("More", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 4.dp))

        repo.cloud?.let { cloud ->
            val user by cloud.user.collectAsState()
            val linked by cloud.linked.collectAsState()
            SectionLabel("ACCOUNT")
            AppCard {
                ValueRow(
                    label = user?.email?.ifBlank { null } ?: if (user != null) "Your account" else "Sign in",
                    value = when {
                        user == null -> "Off"
                        linked -> "Saved online"
                        else -> "Not connected"
                    },
                    onClick = { nav.go(Screen.Account) },
                )
            }
            Text(
                if (linked) "Your data is also saved in your account. On a new phone, sign in to get it back."
                else "Sign in with Google or email to keep a copy online, so a new phone gets your history back.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp),
            )
        }

        SectionLabel("YOU")
        AppCard {
            ValueRow("Your name", name.ifBlank { "Not set" }, onClick = { editName = true })
        }
        Text(
            "Your name shows on shared statements and reminders.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp),
        )

        SectionLabel("SET UP")
        AppCard {
            ValueRow("Categories", "", onClick = { nav.go(Screen.Categories) })
            RowDivider()
            ValueRow("Accounts", "", onClick = { nav.go(Screen.Accounts) })
        }

        SectionLabel("PRIVACY")
        AppCard {
            SwitchRow("Lock with a PIN", hasPin) { on ->
                if (on) settingPin = true else { repo.prefs.clearPin(); hasPin = false }
            }
        }

        SectionLabel("BACKUP")
        AppCard {
            ValueRow("Save a backup file", "", onClick = { exportLauncher.launch("jebkhata-backup-${LocalDate.now()}.json") })
            RowDivider()
            ValueRow("Restore from a backup", "", onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) })
        }
        Text(
            "Your data stays on this phone only. Save a backup now and then, and keep it in Drive or WhatsApp to yourself.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp),
        )

        SectionLabel("HELP")
        AppCard {
            ValueRow("How spendable money works", "", onClick = { showHow = true })
            RowDivider()
            ValueRow("Version", BuildConfig.VERSION_NAME, onClick = null)
        }
        Spacer(Modifier.height(24.dp))
    }

    if (editName) {
        TextInputDialog("Your name", "Name", name, onSave = { repo.setUserName(it); name = it }, onDismiss = { editName = false })
    }
    if (settingPin) {
        PinSetupDialog(
            onSave = { repo.prefs.setPin(it); hasPin = true },
            onDismiss = { settingPin = false },
        )
    }
    pendingImport?.let { text ->
        ConfirmDialog(
            title = "Replace all data?",
            text = "Everything in the app now will be replaced by the backup. This can't be undone.",
            confirm = "Replace", danger = true,
            onConfirm = {
                repo.importJson(text) { err -> toast(err ?: "Backup restored.") }
            },
            onDismiss = { pendingImport = null },
        )
    }
    if (showHow) {
        AlertDialog(
            onDismissRequest = { showHow = false },
            title = { Text("How spendable works") },
            text = {
                Text(
                    "Spendable = money you got − money you spent − udhaar friends still owe you + udhaar you still owe.\n\n" +
                        "Lending to a friend is not spending, but that cash is gone until they pay back, so it lowers spendable.\n\n" +
                        "Borrowing is not income, but you can use that cash, so it raises spendable until you pay back.\n\n" +
                        "If udhaar won't come back, write it off on the friend's page. It then counts as spending under Lost udhaar."
                )
            },
            confirmButton = { TextButton(onClick = { showHow = false }) { Text("Got it") } },
            containerColor = C.card,
        )
    }
}

/** Asks for a 4 to 6 digit PIN twice. */
@Composable
private fun PinSetupDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = first.length in 4..6
    val match = valid && first == second
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set a PIN") },
        text = {
            Column {
                OutlinedTextField(
                    value = first, onValueChange = { first = it.filter(Char::isDigit).take(6) },
                    label = { Text("PIN (4 to 6 digits)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = second, onValueChange = { second = it.filter(Char::isDigit).take(6) },
                    label = { Text("Same PIN again") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = second.length >= first.length && valid && !match,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "If you forget it, you'll need to clear the app's data, which deletes your entries.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = match, onClick = { onSave(first); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = C.card,
    )
}
