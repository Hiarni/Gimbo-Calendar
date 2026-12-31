package de.luma.calendar.ui

import de.luma.calendar.data.openWritable
import de.luma.calendar.data.saving
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.luma.calendar.data.ShiftExportPdf
import de.luma.calendar.i18n.Formats
import de.luma.calendar.i18n.Texts
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.ShiftExtraKind
import de.luma.calendar.model.ShiftExportLabels
import de.luma.calendar.model.ShiftExports
import de.luma.calendar.model.ShiftPlan
import de.luma.calendar.model.PayCutKind
import de.luma.calendar.model.PayKind
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

fun shiftExportLabels(t: Texts) = ShiftExportLabels(
    title = t("Stundennachweis"), plan = t("Schichtplan"), period = t("Zeitraum"), created = t("Erstellt am %1\$s", "%1\$s"),
    date = t("Datum"), weekday = t("Tag"), shift = t("Schicht"), start = t("Beginn"), end = t("Ende"), hours = t("Stunden"), night = t("Nacht"),
    sunday = t("Sonntag"), holiday = t("Feiertag"), absence = t("Urlaub/Krank"), credited = t("Angerechnet"), note = t("Hinweis"), changed = t("geändert"),
    sum = t("Summe"), total = t("Ist gesamt"), target = t("Soll"), difference = t("Differenz"), balance = t("Saldo seit Planbeginn"),
    holidayShifts = t("Schichten an Feiertagen"), page = t("Seite %1\$s von %2\$s", "%1\$s", "%2\$s"),
    extras = ShiftExtraKind.entries.associateWith { t(it.title) }, base = t("Grundlohn"), gross = t("Brutto gesamt"), extraHours = t("Zuschläge gesamt"), currency = payCurrency(t).currencyCode, unit = t("Std."),
    pause = t("Pause %1\$s Min.", "%1\$s"), salary = t("Monatsgehalt"), bonus = t("Schichtzulage %1\$s", "%1\$s"), net = t("Netto geschätzt"), extra = t("Mehrarbeit"), offset = t("Ersatzruhe"),
    kinds = PayKind.entries.associateWith { t(it.title) }, cuts = PayCutKind.entries.associateWith { t(it.title) }, average = t("Durchschnitt für Urlaub und Krankheit"),
)

object ShiftExportFiles {
    fun bytes(plan: ShiftPlan, first: LocalDate, last: LocalDate, holidays: Map<LocalDate, String>, labels: ShiftExportLabels, locale: Locale, pdf: Boolean, is24Hour: Boolean = true, paid: Boolean = true): ByteArray {
        val export = ShiftExports.build(if (paid) plan else plan.copy(pay = plan.pay.withoutAmounts()), first, last, holidays, whole = plan)
        return if (pdf) ByteArrayOutputStream().also { ShiftExportPdf.write(export, labels, locale, it, is24Hour = is24Hour) }.toByteArray() else ShiftExports.csv(export, labels, locale).toByteArray(Charsets.UTF_8)
    }

    fun save(context: Context, uri: Uri, data: ByteArray) {
        context.contentResolver.saving(uri) { context.contentResolver.openWritable(uri).use { it.write(data) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ShiftExportDialog(plan: ShiftPlan, holidays: Map<LocalDate, String>, initial: YearMonth, known: suspend () -> Map<LocalDate, String> = { holidays }, onDismiss: () -> Unit) {
    val t = texts(); val locale = t.locale
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val is24Hour = remember(context) { de.luma.calendar.i18n.Formats.is24Hour(context) }
    var monthly by rememberSaveable { mutableStateOf(true) }
    var month by rememberSaveable { mutableStateOf(initial.toString()) }
    val range = de.luma.calendar.model.ShiftPayroll.range(initial, plan.pay.cut)
    var fromText by rememberSaveable { mutableStateOf(range.first.toString()) }
    var untilText by rememberSaveable { mutableStateOf(range.second.toString()) }
    var pdf by rememberSaveable { mutableStateOf(false) }
    var paid by rememberSaveable { mutableStateOf(true) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val shown = YearMonth.parse(month)
    val (monthFirst, monthLast) = de.luma.calendar.model.ShiftPayroll.range(shown, plan.pay.cut)
    val first = if (monthly) monthFirst else LocalDate.parse(fromText)
    val last = if (monthly) monthLast else LocalDate.parse(untilText)
    val valid = last >= first && ChronoUnit.DAYS.between(first, last) < ShiftExports.MAX_DAYS
    val labels = shiftExportLabels(t)
    val name = ShiftExports.fileName(plan, first, last, if (pdf) "pdf" else "csv")
    fun produce(finish: Boolean = false, block: suspend (ByteArray) -> Unit) {
        working = true; status = null; failed = false
        val target = Triple(first, last, pdf); val withPay = paid
        scope.launch(start = if (finish) CoroutineStart.ATOMIC else CoroutineStart.DEFAULT) {
            try {
                withContext(if (finish) NonCancellable else kotlin.coroutines.EmptyCoroutineContext) {
                    val days = known()
                    block(withContext(Dispatchers.Default) { ShiftExportFiles.bytes(plan, target.first, target.second, days, labels, locale, target.third, is24Hour, withPay) })
                }
            } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) {
                android.util.Log.e("GimboCalendar", "Cannot export shift hours", error); failed = true; status = t("Export fehlgeschlagen.")
            } finally { working = false }
        }
    }
    fun saved(uri: Uri?) { if (uri != null) produce(finish = true) { data -> withContext(Dispatchers.IO) { ShiftExportFiles.save(context, uri, data) }; status = t("Gespeichert.") } }
    val csvSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { saved(it) }
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { saved(it) }
    fun share() = produce { data ->
        shareFile(context, name, if (pdf) "application/pdf" else "text/csv", data, "${labels.title} · ${plan.name}", t("Stunden teilen"))
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("Stunden exportieren")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag("shift-export-dialog"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t("Je Tag Beginn, Ende, Stunden, Nacht-, Sonntags- und Feiertagsstunden sowie Urlaub und Krank, dazu Summen, Soll und Saldo wie im Stundenkonto."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(monthly, { monthly = true }, { Text(t("Monat")) }, Modifier.testTag("shift-export-month"))
                ChoiceChip(!monthly, { monthly = false }, { Text(t("Von – bis")) }, Modifier.testTag("shift-export-range"))
            }
            if (monthly) Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ month = shown.minusMonths(1).toString() }) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
                Text(shiftPeriodTitle(plan, shown), Modifier.weight(1f).testTag("shift-export-title"), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                IconButton({ month = shown.plusMonths(1).toString() }) { Icon(Icons.Right, t("Nächster Zeitraum")) }
            } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ picking = "from" }, { Text(t("Von %1\$s", first.format(Formats.mediumDate(locale)))) }, Modifier.testTag("shift-export-from"))
                AssistChip({ picking = "until" }, { Text(t("Bis %1\$s", last.format(Formats.mediumDate(locale)))) }, Modifier.testTag("shift-export-until"))
            }
            if (!valid) Text(t("Bitte einen Zeitraum von höchstens einem Jahr wählen."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(!pdf, { pdf = false }, { Text(t("CSV für Excel")) }, Modifier.testTag("shift-export-csv"))
                ChoiceChip(pdf, { pdf = true }, { Text("PDF") }, Modifier.testTag("shift-export-pdf"))
            }
            if (paid && valid && remember(plan, first, last, holidays) { de.luma.calendar.model.ShiftWork.holidayGap(plan, first, last, holidays.keys) }) HolidayNote()
            if (plan.pay.active) ChoiceChip(paid, { paid = !paid }, { Text(t("Zuschläge und Lohn mitgeben")) }, Modifier.testTag("shift-export-pay"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ status = null; if (pdf) pdfSaver.launch(name) else csvSaver.launch(name) }, Modifier.weight(1f).testTag("shift-export-save"), enabled = valid && !working) { Text(t("Speichern")) }
                OutlinedButton({ share() }, Modifier.weight(1f).testTag("shift-export-share"), enabled = valid && !working) { Text(t("Teilen")) }
            }
            if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it, Modifier.testTag("shift-export-status"), color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        }
    }, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text(t("Schließen")) } })
    picking?.let { field ->
        DatePickerDialog(if (field == "from") first else last, { picking = null }) { d ->
            if (field == "from") { fromText = d.toString(); if (d > LocalDate.parse(untilText)) untilText = d.toString() } else { untilText = d.toString(); if (d < LocalDate.parse(fromText)) fromText = d.toString() }
            picking = null
        }
    }
}

internal suspend fun shareFile(context: Context, name: String, mime: String, bytes: ByteArray, subject: String, title: String) {
    val file = withContext(Dispatchers.IO) { java.io.File(context.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }.resolve(name).apply { writeBytes(bytes) } }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, subject).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(name, uri)
    context.startActivity(Intent.createChooser(send, title))
}
