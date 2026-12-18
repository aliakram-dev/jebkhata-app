package com.jebkhata.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.data.Repository
import com.jebkhata.app.domain.Money
import com.jebkhata.app.ui.AppLogo
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.theme.C
import kotlinx.coroutines.launch

/**
 * After signing up (or on a build without accounts): the user's name for statements and,
 * if they like, the money they have now.
 */
@Composable
fun ProfileSetupScreen() {
    val repo = LocalRepo.current
    val user = repo.cloud?.user?.collectAsState()?.value
    val data by repo.data.collectAsState()
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(repo.prefs.userName.ifBlank { user?.name.orEmpty() }.take(40)) }
    var money by rememberSaveable { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val parsed = Money.parse(money)
    val moneyOk = money.isBlank() || parsed != null
    // Only ask for starting money when there are no entries yet, so it is never added twice.
    val askMoney = data.txns.isEmpty()

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        AppLogo(size = 72.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            if (user != null) "Set up your profile" else "Welcome to JebKhata",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag("profileTitle"),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Track your spending and your udhaar in one place. Lending to friends is not spending, so the app keeps them apart.",
            style = MaterialTheme.typography.bodyLarge, color = C.muted,
        )
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, singleLine = true,
            label = { Text("Your name") },
            supportingText = { Text("Shows on statements you share, like \"Ahmed will give Ali Rs 2,000\".") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth().testTag("name"),
        )
        if (askMoney) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = money, onValueChange = { money = it.filter { c -> c.isDigit() || c == ',' }.take(15) }, singleLine = true,
                label = { Text("Money you have now (optional)") },
                prefix = { Text("Rs ") },
                isError = !moneyOk,
                supportingText = { Text("Cash plus wallet. You can skip this.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("money"),
            )
        }
        Spacer(Modifier.height(28.dp))
        PrimaryButton("Start using JebKhata", enabled = name.isNotBlank() && moneyOk, onClick = {
            repo.finishSetup(name.trim(), if (askMoney) parsed else null)
        })
        if (user != null) {
            Spacer(Modifier.height(12.dp))
            note?.let { Text(it, color = C.loss, style = MaterialTheme.typography.bodyMedium) }
            TextButton(
                onClick = {
                    scope.launch {
                        if (repo.signOut() == Repository.SignOutResult.NotSaved) {
                            note = "Not everything is saved online yet. Check your internet and try again."
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Signed in as ${user.email.ifBlank { "your account" }} · Use another account", textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * Right after signing in: makes the phone's data belong to the account (downloads it on a new phone,
 * clears another account's data). Asks which copy to keep only for data from before accounts existed.
 */
@Composable
fun LinkingScreen() {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uid = repo.cloud?.user?.collectAsState()?.value?.uid
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var askWhich by remember { mutableStateOf(false) }

    fun handle(result: Repository.LinkResult) {
        when (result) {
            is Repository.LinkResult.Linked ->
                if (result.restored) Toast.makeText(context, "Welcome back! Your data is on this phone.", Toast.LENGTH_LONG).show()
            Repository.LinkResult.NeedsChoice -> askWhich = true
            is Repository.LinkResult.Failed -> error = result.message
        }
        busy = false
    }

    LaunchedEffect(uid, attempt) {
        busy = true
        error = null
        handle(repo.linkAfterSignIn())
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppLogo(size = 72.dp)
        Spacer(Modifier.height(24.dp))
        if (busy) {
            CircularProgressIndicator(Modifier.size(28.dp), color = C.brand, strokeWidth = 3.dp)
            Spacer(Modifier.height(16.dp))
            CenteredNote("Getting your account ready…")
        }
        error?.let {
            CenteredNote(it, C.loss)
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Try again", onClick = { attempt++ })
            TextButton(onClick = { scope.launch { repo.signOut(force = true) } }, modifier = Modifier.padding(top = 8.dp)) {
                Text("Use another account")
            }
        }
    }

    if (askWhich) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Which data should we keep?") },
            text = {
                Text(
                    "This phone has entries from before you had an account, and your account has entries too. Pick one to keep.\n\n" +
                        "Keep account data: this phone's entries are replaced by the ones in your account.\n\n" +
                        "Keep this phone's data: your account is replaced by what's on this phone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askWhich = false
                    busy = true
                    scope.launch { handle(repo.resolveLink(keepOnline = true)) }
                }) { Text("Keep account data") }
            },
            dismissButton = {
                TextButton(onClick = {
                    askWhich = false
                    busy = true
                    scope.launch { handle(repo.resolveLink(keepOnline = false)) }
                }) { Text("Keep this phone's data") }
            },
            containerColor = C.card,
        )
    }
}

/** PIN screen shown when the app lock is on. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val repo = LocalRepo.current
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableIntStateOf(0) }

    fun check() {
        if (repo.prefs.checkPin(pin)) onUnlocked() else { wrong++; pin = "" }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppLogo(size = 64.dp)
        Spacer(Modifier.height(20.dp))
        Text("Enter your PIN", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(6) { i ->
                if (i < 4 || i < pin.length) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pin.length) C.brand else C.chip))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(if (wrong > 0) "Wrong PIN. Try again." else " ", color = C.loss)
        Spacer(Modifier.height(20.dp))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "OK", "0", "<")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                row.forEach { k ->
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(if (k == "OK") C.brand else C.card).clickable {
                            when (k) {
                                "<" -> pin = pin.dropLast(1)
                                "OK" -> if (pin.length >= 4) check()
                                else -> if (pin.length < 6) {
                                    pin += k
                                    // Unlock as soon as the right PIN is typed, without pressing OK.
                                    if (pin.length >= 4 && repo.prefs.checkPin(pin)) onUnlocked()
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (k) {
                            "<" -> Icon(Icons.AutoMirrored.Outlined.Backspace, "Delete")
                            "OK" -> Text("OK", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                            else -> Text(k, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
