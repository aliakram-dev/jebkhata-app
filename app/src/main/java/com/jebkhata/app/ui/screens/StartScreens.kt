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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.Money
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.theme.C

/** First launch: the user's name (for statements) and, if they like, the money they have now. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val repo = LocalRepo.current
    var name by rememberSaveable { mutableStateOf("") }
    var money by rememberSaveable { mutableStateOf("") }
    val parsed = Money.parse(money)
    val moneyOk = money.isBlank() || parsed != null
    var signingIn by rememberSaveable { mutableStateOf(false) }

    // A new or reset phone: sign in first to bring the data back.
    if (signingIn) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            AccountScreen(onBack = { signingIn = false }, onRestored = onDone)
        }
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(48.dp))
        Box(Modifier.size(64.dp).clip(CircleShape).background(C.brand), contentAlignment = Alignment.Center) {
            Text("JK", color = androidx.compose.ui.graphics.Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
        Text("Welcome to JebKhata", style = MaterialTheme.typography.headlineMedium)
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
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = money, onValueChange = { money = it.filter { c -> c.isDigit() || c == ',' } }, singleLine = true,
            label = { Text("Money you have now (optional)") },
            prefix = { Text("Rs ") },
            isError = !moneyOk,
            supportingText = { Text("Cash plus wallet. You can skip this.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(28.dp))
        PrimaryButton("Start", enabled = name.isNotBlank() && moneyOk, onClick = {
            repo.finishSetup(name.trim(), parsed)
            onDone()
        })
        if (repo.cloud != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = { signingIn = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Already use JebKhata? Sign in to get your data back")
            }
        }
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
