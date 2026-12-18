package com.jebkhata.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.StatementBuilder
import com.jebkhata.app.domain.StatementDoc
import com.jebkhata.app.share.Sharer
import com.jebkhata.app.share.StatementOptions
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.Segmented
import com.jebkhata.app.ui.components.SwitchRow
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate

/** Share statement screen (design page 5). The preview matches the image and PDF that get sent. */
@Composable
fun StatementScreen(personId: Long) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val data by repo.data.collectAsState()
    val person = data.person(personId)
    if (person == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }

    var showReasons by rememberSaveable { mutableStateOf(true) }
    var showBalance by rememberSaveable { mutableStateOf(true) }
    var pdf by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val doc = remember(data, personId) {
        StatementBuilder.build(person, data.entriesOf(personId), repo.prefs.userName, LocalDate.now())
    }
    val options = StatementOptions(showReasons, showBalance)

    Column(Modifier.fillMaxSize()) {
        BackHeader("Share statement", onBack = { nav.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            AppCard {
                SwitchRow("Show reasons", showReasons) { showReasons = it }
                RowDivider()
                SwitchRow("Show running balance", showBalance) { showBalance = it }
            }
            SectionLabel("SEND AS")
            Segmented(listOf("Image", "PDF"), selected = if (pdf) 1 else 0, onSelect = { pdf = it == 1 })
            SectionLabel("PREVIEW")
            StatementPreview(doc, options)
            Spacer(Modifier.height(12.dp))
            Text(
                "Opens WhatsApp with the file. You pick ${person.name}'s chat and press send.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
        Box(Modifier.padding(16.dp)) {
            PrimaryButton(
                if (pdf) "Share PDF on WhatsApp" else "Share image on WhatsApp",
                enabled = !busy && doc.lines.isNotEmpty(),
                icon = Icons.AutoMirrored.Outlined.Send,
                onClick = {
                    busy = true
                    try {
                        Sharer.shareStatement(context, doc, options, if (pdf) Sharer.Format.PDF else Sharer.Format.IMAGE, person.name)
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(context, "Couldn't make the file. Please try again.", android.widget.Toast.LENGTH_SHORT).show()
                    } finally {
                        busy = false
                    }
                },
            )
        }
    }
}

@Composable
private fun StatementPreview(doc: StatementDoc, o: StatementOptions) {
    val (bg, fg) = when {
        doc.settled -> C.chip to C.ink
        doc.friendOwes -> C.gainBg to C.gain
        else -> C.lossBg to C.loss
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(C.card)
            .border(1.dp, C.line, RoundedCornerShape(18.dp))
            .padding(18.dp),
    ) {
        Text(doc.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.ink)
        Text(doc.dateLabel, fontSize = 14.sp, color = C.muted)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp)) {
            Text(doc.headline, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = fg)
        }
        Spacer(Modifier.height(6.dp))
        doc.lines.forEachIndexed { i, line ->
            if (i > 0) RowDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(line.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.ink)
                    if (o.showReasons && line.reason.isNotBlank()) {
                        Text(line.reason, fontSize = 13.sp, color = C.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Money.plain(line.amount), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = if (line.outgoing) C.lent else C.gain,
                    )
                    if (o.showBalance) Text(StatementBuilder.balanceLabel(line.balanceAfter), fontSize = 12.sp, color = C.muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(doc.footer, fontSize = 12.sp, color = C.faint, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

