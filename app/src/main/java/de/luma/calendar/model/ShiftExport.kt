package de.luma.calendar.model

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

data class ShiftExportLabels(
    val title: String = "Stundennachweis", val plan: String = "Schichtplan", val period: String = "Zeitraum", val created: String = "Erstellt am %1\$s",
    val date: String = "Datum", val weekday: String = "Tag", val shift: String = "Schicht", val start: String = "Beginn", val end: String = "Ende",
    val hours: String = "Stunden", val night: String = "Nacht", val sunday: String = "Sonntag", val holiday: String = "Feiertag",
    val absence: String = "Urlaub/Krank", val credited: String = "Angerechnet", val note: String = "Hinweis", val changed: String = "geändert",
    val sum: String = "Summe", val total: String = "Ist gesamt", val target: String = "Soll", val difference: String = "Differenz",
    val balance: String = "Saldo seit Planbeginn", val holidayShifts: String = "Schichten an Feiertagen", val page: String = "Seite %1\$s von %2\$s",
    val extras: Map<ShiftExtraKind, String> = mapOf(ShiftExtraKind.NIGHT to "Nachtzuschlag", ShiftExtraKind.SUNDAY to "Sonntagszuschlag", ShiftExtraKind.HOLIDAY to "Feiertagszuschlag",
        ShiftExtraKind.DEEP to "Zuschlag tiefe Nacht", ShiftExtraKind.SATURDAY to "Samstagszuschlag", ShiftExtraKind.OVERTIME to "Überstunden"),
    val base: String = "Grundlohn", val gross: String = "Brutto gesamt", val extraHours: String = "Zuschläge gesamt", val currency: String = "EUR", val unit: String = "Std.",
    val pause: String = "Pause %1\$s Min.", val salary: String = "Monatsgehalt", val bonus: String = "Schichtzulage %1\$s", val net: String = "Netto geschätzt",
    val extra: String = "Mehrarbeit", val offset: String = "Ersatzruhe",
    val kinds: Map<PayKind, String> = PayKind.entries.associateWith { it.title }, val cuts: Map<PayCutKind, String> = PayCutKind.entries.associateWith { it.title }, val average: String = "Durchschnitt für Urlaub und Krankheit",
)

data class ShiftExport(val plan: ShiftPlan, val period: ShiftPeriod, val balance: Int?, val holidayNames: Map<LocalDate, String> = emptyMap(), val slips: List<PaySlip> = emptyList(), val payout: ShiftPayout? = ShiftPayroll.payout(plan, period))

object ShiftExports {
    const val MAX_DAYS = 366
    val NUMERIC = setOf(5, 6, 7, 8, 10)

    fun build(plan: ShiftPlan, first: LocalDate, last: LocalDate, holidays: Map<LocalDate, String>, zone: ZoneId = ZoneId.systemDefault(), whole: ShiftPlan = plan): ShiftExport {
        require(last >= first && ChronoUnit.DAYS.between(first, last) < MAX_DAYS) { "Bitte Eingaben prüfen." }
        val dates = holidays.keys; val period = ShiftWork.period(plan, first, last, dates, zone)
        return ShiftExport(plan, period, ShiftWork.balance(whole, last, zone), holidays.filterKeys { it in first..last }, slips(plan, first, last, dates, zone), ShiftPayroll.payout(plan, period, ShiftWork.average(plan, dates, zone)))
    }

    private fun slips(plan: ShiftPlan, first: LocalDate, last: LocalDate, holidays: Set<LocalDate>, zone: ZoneId): List<PaySlip> {
        if (!plan.pay.paid) return emptyList()
        val from = ShiftPayroll.month(first, plan.pay.cut); val to = ShiftPayroll.month(last, plan.pay.cut)
        if (ShiftPayroll.range(from, plan.pay.cut).first != first || ShiftPayroll.range(to, plan.pay.cut).second != last) return emptyList()
        return (from.year..to.year).flatMap { ShiftWork.year(plan, it, holidays, zone) }.filter { it.month in from..to }.mapNotNull { it.slip }
    }

    fun dateFormat(locale: Locale): DateTimeFormatter = if (locale.language == "de") DateTimeFormatter.ofPattern("dd.MM.yyyy", locale) else DateTimeFormatter.ISO_LOCAL_DATE

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    fun number(minutes: Int, locale: Locale, signed: Boolean = false): String {
        val separator = java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator
        val abs = kotlin.math.abs(minutes.toLong())
        val cents = (abs * 100 + 30) / 60
        val text = "${cents / 100}$separator${(cents % 100).toString().padStart(2, '0')}"
        return when {
            minutes < 0 -> if (signed) "−$text" else "-$text"
            minutes > 0 && signed -> "+$text"
            else -> text
        }
    }

    private fun amount(minutes: Int, locale: Locale) = if (minutes == 0) "" else number(minutes, locale)

    fun header(labels: ShiftExportLabels) = listOf(labels.date, labels.weekday, labels.shift, labels.start, labels.end, labels.hours, labels.night, labels.sunday, labels.holiday, labels.absence, labels.credited, labels.note)

    fun rows(export: ShiftExport, labels: ShiftExportLabels, locale: Locale, dates: DateTimeFormatter = dateFormat(locale), clock: DateTimeFormatter = this.clock): List<List<String>> {
        return export.period.days.map { row ->
            val type = row.day.type
            val note = listOfNotNull(export.holidayNames[row.day.date] ?: if (row.holiday) labels.holiday else null, row.day.phase?.name, if (row.day.changed || row.day.timed) labels.changed else null, row.day.extra?.let { if (row.day.record?.offset == true) labels.offset else labels.extra },
                row.day.rest.takeIf { it > 0 }?.let { String.format(locale, labels.pause, it) }, row.day.record?.note?.ifEmpty { null }).joinToString(", ")
            listOf(row.day.date.format(dates), row.day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale), type?.name.orEmpty(),
                row.start?.format(clock).orEmpty(), row.end?.format(clock).orEmpty(), amount(row.minutes.worked, locale), amount(row.minutes.night, locale),
                amount(row.minutes.sunday, locale), amount(row.minutes.holiday, locale), if (type != null && type.off && type.credit) type.name else "",
                amount(row.credited, locale), note)
        }
    }

    fun sumRow(export: ShiftExport, labels: ShiftExportLabels, locale: Locale): List<String> = with(export.period) {
        listOf(labels.sum, "", "", "", "", number(worked, locale), number(night, locale), number(sunday, locale), number(holiday, locale), "", number(credited, locale), "")
    }

    fun range(export: ShiftExport, locale: Locale, dates: DateTimeFormatter = dateFormat(locale)): String = dates.let { "${export.period.first.format(it)} – ${export.period.last.format(it)}" }

    fun summary(export: ShiftExport, labels: ShiftExportLabels, locale: Locale, signed: Boolean = false): List<Pair<String, String>> = with(export.period) {
        listOfNotNull(labels.total to number(total, locale), target?.let { labels.target to number(it, locale) }, difference?.let { labels.difference to number(it, locale, signed) },
            export.balance?.let { labels.balance to number(it, locale, signed) }, labels.holidayShifts to holidayShifts.toString()) + pay(export, labels, locale)
    }

    fun decimal(hundredths: Long, locale: Locale): String =
        "${hundredths / 100}${java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator}${(hundredths % 100).toString().padStart(2, '0')}"

    fun short(minutes: Int, locale: Locale): String = if (minutes % 60 == 0) "${minutes / 60}" else java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(minutes / 60.0)

    fun percent(rate: Int, locale: Locale): String =
        java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(rate / 100.0) + "\u00A0%"

    private fun pay(export: ShiftExport, labels: ShiftExportLabels, locale: Locale): List<Pair<String, String>> = with(export.period) {
        val slips = export.slips
        val payout = export.payout ?: return emptyList()
        val money = payout.base != null
        val unit = if (money) labels.currency else labels.unit
        fun value(number: Long) = if (money) decimal(number, locale) else number(number.toInt(), locale)
        listOfNotNull(payout.base?.let { "${if (payout.monthly) labels.salary else labels.base} ($unit)" to value(it) }) +
            payout.extras.map { "${labels.extras.getValue(it.kind)} ${percent(it.rate, locale)} ($unit)" to value(it.value) } +
            payout.bonuses.map { "${String.format(locale, labels.bonus, it.type.name)} ($unit)" to value(it.value) } +
            payout.allowances.map { "${it.allowance.name} ($unit)" to value(it.value) } +
            if (slips.isEmpty()) listOfNotNull(payout.average.takeIf { it != 0L }?.let { "${labels.average} ($unit)" to value(it) }, "${if (money) labels.gross else labels.extraHours} ($unit)" to value(payout.total), payout.net?.let { "${labels.net} ($unit)" to value(it) }) else settled(slips, payout, labels, unit, locale)
    }

    private fun settled(slips: List<PaySlip>, payout: ShiftPayout, labels: ShiftExportLabels, unit: String, locale: Locale): List<Pair<String, String>> {
        fun line(label: String, value: Long) = "$label ($unit)" to if (value < 0) "-" + decimal(-value, locale) else decimal(value, locale)
        val entries = slips.flatMap { it.entries }.groupBy { it.item.name.ifEmpty { labels.kinds.getValue(it.item.kind) } to it.item.kind }.map { (key, all) -> Triple(key.first, key.second, all.sumOf { it.value }) }
        val average = slips.sumOf { it.pay } - payout.total + payout.average
        val plus = entries.filter { it.second.plus && it.second != PayKind.EXPENSES }.map { line(it.first, it.third) }
        val gross = (if (average != 0L) listOf(line(labels.average, average)) else emptyList()) + plus + line(labels.gross, slips.sumOf { it.gross })
        val rest = entries.filter { !it.second.plus || it.second == PayKind.BENEFIT }.map { line(it.first, -it.third) } + entries.filter { it.second == PayKind.EXPENSES }.map { line(it.first, it.third) }
        val cuts = slips.flatMap { it.cuts }.groupBy { it.kind }.toSortedMap().map { (kind, all) -> line(labels.cuts.getValue(kind), -all.sumOf { it.value }) }
        return gross + rest + cuts + if (rest.isNotEmpty() || cuts.isNotEmpty()) listOf(line(labels.net, slips.sumOf { it.net })) else emptyList()
    }

    fun cell(value: String, text: Boolean = true): String {
        val safe = if (text && value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return if (safe.any { it == ';' || it == '"' || it == '\n' || it == '\r' } || safe != safe.trim()) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private fun line(values: List<String>, numeric: Set<Int> = emptySet()) = values.mapIndexed { i, v -> cell(v, i !in numeric) }.joinToString(";")

    fun csv(export: ShiftExport, labels: ShiftExportLabels, locale: Locale): String {
        val out = StringBuilder("\uFEFF")
        fun add(text: String) { out.append(text).append("\r\n") }
        add(line(header(labels)))
        rows(export, labels, locale).forEach { add(line(it, NUMERIC)) }
        add(line(sumRow(export, labels, locale), NUMERIC))
        add("")
        add(line(listOf(labels.plan, export.plan.name)))
        add(line(listOf(labels.period, range(export, locale))))
        summary(export, labels, locale).forEach { (label, value) -> add(line(listOf(label, value), setOf(1))) }
        return out.toString()
    }

    fun fileName(plan: ShiftPlan, first: LocalDate, last: LocalDate, extension: String): String =
        plan.name.filter { it.isLetterOrDigit() || it in " -_" }.trim().replace(' ', '-').ifEmpty { "Shifts" } + "-$first-$last.$extension"
}
