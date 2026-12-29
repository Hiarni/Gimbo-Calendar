package de.luma.calendar.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.CalendarState
import de.luma.calendar.data.HolidayStore
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.LocalDate
import java.util.Locale

@Composable
fun HolidaySettings(state: CalendarState, onSettings: (AppSettings) -> Unit, onImport: () -> Unit,
    onFetch: (Int) -> Unit, onRemoveImport: () -> Unit, onLoad: () -> Unit) {
    val t = texts()
    val settings = state.settings
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = rememberToday()
    val load = state.holidayLoad
    val device = remember(state.settings) { DeviceCountry.find(context) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf(false) }
    var yearText by rememberSaveable { mutableStateOf(LocalDate.now().year.toString()) }
    val year = yearText.toIntOrNull()?.takeIf { it in 1900..2100 }
    val countryName = countryName(settings.holidayCountry, t.locale)
    val regions = state.holidays.regions(settings.holidayCountry)
    val years = state.holidays.years(settings.holidayCountry)
    val imported = state.holidays.holidays.count { it.imported }
    val shown = state.holidays.visible(settings.copy(holidays = true, importedHolidays = false))
    val holidays = shown.filter { it.date.year == year }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingSwitch(t("Feiertage anzeigen"), settings.holidays, Modifier.testTag("holiday-on")) { onSettings(settings.copy(holidays = it)) }
        if (!settings.holidays) { if (settings.holidayAuto) SettingNote(t("Einschalten, die Feiertage lädt die App von selbst.")) } else {
            ChoiceRow(t("Land"), countryName, "holiday-country") { picker = "country" }
            if (device != null) {
                if (settings.holidayCountry != device || settings.schoolCountry != device) FilledTonalButton({ onSettings(settings.withCountry(device)) }, Modifier.testTag("holiday-device")) { Text(t("Geräteland übernehmen: %1\$s", countryName(device, t.locale))) }
                else SettingNote(t("Entspricht dem Geräteland. Gilt auch für die Schulferien."))
            }
            if (regions.isNotEmpty()) ChoiceRow(t("Bundesland oder Region"), if (settings.holidayRegion.isEmpty()) t("Nur landesweite Feiertage") else regionName(settings.holidayRegion), "holiday-region") { picker = "region" }
            SettingSwitch(t("Dieses und nächstes Jahr automatisch laden"), settings.holidayAuto, Modifier.testTag("holiday-auto")) { onSettings(settings.copy(holidayAuto = it)) }
            Surface(Modifier.fillMaxWidth().testTag("holiday-status"), shape = RoundedCornerShape(16.dp), color = if (load.problem != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
                Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(when {
                            load.busy -> t("Feiertage werden geladen …")
                            load.problem != null -> t("Laden hat nicht geklappt: %1\$s", load.problem)
                            years.isEmpty() -> t("Noch keine Feiertage geladen.")
                            else -> t("Geladen: %1\$s", years.joinToString(", "))
                        }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        if (load.busy) CircularProgressIndicator(Modifier.padding(end = 10.dp).size(22.dp), strokeWidth = 2.5.dp)
                        else if (load.problem == null) IconButton(onLoad, Modifier.testTag("holiday-refresh")) { Icon(Icons.Sync, t("Neu laden"), Modifier.size(20.dp)) }
                    }
                    if (load.problem != null && !load.busy && settings.holidayCountry in HolidayStore.COUNTRIES) FilledTonalButton(onLoad, Modifier.testTag("holiday-retry")) { Text(t("Nochmal versuchen")) }
                    shown.filter { it.date >= today }.sortedBy { it.date }.take(4).forEach { holiday ->
                        Row(Modifier.padding(end = 8.dp), Arrangement.spacedBy(10.dp)) {
                            Text(holiday.event(t.locale).title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(mediumDate(holiday.date.toString(), t.locale), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            SettingNote(t("Gemeindespezifische Feiertage und Sonderregeln können fehlen."))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(yearText, { yearText = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), singleLine = true,
                    label = { Text(t("Jahr")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Button({ year?.let(onFetch) }, enabled = year != null && settings.holidayCountry in HolidayStore.COUNTRIES && !state.busy) { Text(t(if (state.busy) "Lädt…" else "Feiertage abrufen")) }
            }
            if (holidays.isNotEmpty()) OutlinedButton({ preview = true }) { Text(t.plural("%1\$s Feiertage", holidays.size) + " · " + year) }
            SettingNote(t("Nager.Date erhält Land, Jahr und deine IP-Adresse, keine Termine. Geladenes bleibt offline verfügbar."))
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        OutlinedButton(onImport, Modifier.fillMaxWidth(), enabled = !state.busy) { Text(t("Feiertagsdatei importieren (.ics)")) }
        SettingNote(t("Für jedes Land nutzbar. Ersetzt nur die Feiertagsdatei, keine eigenen Termine."))
        if (imported > 0) {
            Text(t("Importierte Einträge: %1\$s", imported), style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(t("Importierte Feiertage anzeigen"), Modifier.weight(1f)); Switch(settings.importedHolidays, { onSettings(settings.copy(importedHolidays = it)) })
            }
            var confirmRemove by rememberSaveable { mutableStateOf(false) }
            TextButton({ confirmRemove = true }, enabled = !state.busy) { Text(t("Importierte Feiertage entfernen")) }
            if (confirmRemove) AlertDialog(onDismissRequest = { confirmRemove = false }, title = { Text(t("Importierte Feiertage entfernen?")) },
                text = { Text(t("Die importierte Feiertagsdatei wird gelöscht. Das lässt sich nicht rückgängig machen.")) },
                confirmButton = { TextButton({ confirmRemove = false; onRemoveImport() }, enabled = !state.busy) { Text(t("Entfernen")) } },
                dismissButton = { TextButton({ confirmRemove = false }) { Text(t("Abbrechen")) } })
        }
    }
    when (picker) {
        "country" -> ChoiceDialog(t("Land wählen"), remember(settings.holidayCountry, device, t.locale) { (HolidayStore.COUNTRIES + listOfNotNull(settings.holidayCountry, device)).map { it to countryName(it, t.locale) }.sortedWith(compareBy(java.text.Collator.getInstance(t.locale)) { it.second }) },
            settings.holidayCountry, { picker = null }) { if (it != settings.holidayCountry) onSettings(settings.copy(holidayCountry = it, holidayRegion = "")) }
        "region" -> ChoiceDialog(t("Bundesland / Region wählen"), listOf("" to t("Nur landesweite Feiertage")) + regions.map { it to regionName(it) }.sortedBy { it.second }, settings.holidayRegion, { picker = null }) { code ->
            onSettings(settings.copy(holidayRegion = code, schoolRegion = if (settings.schoolRegion.isEmpty() && settings.schoolCountry == settings.holidayCountry && state.school.regions.any { it.code == code }) code else settings.schoolRegion))
        }
    }
    if (preview) AlertDialog(onDismissRequest = { preview = false }, title = { Text(t("Vorschau") + " · $countryName · $yearText") }, text = {
        LazyColumn(Modifier.heightIn(max = 320.dp)) { items(holidays.sortedBy { it.date }, key = { it.uid }) { holiday ->
            Column(Modifier.padding(vertical = 8.dp)) { Text(holiday.date.pretty(t.locale)); Text(holiday.event(t.locale).title, style = MaterialTheme.typography.bodySmall) }
        } }
    }, confirmButton = { TextButton({ preview = false }) { Text(t("Schließen")) } })
}
fun countryName(code: String, locale: Locale): String = Locale.Builder().setRegion(code).build().getDisplayCountry(locale).ifBlank { code }
fun regionName(code: String): String = (regionNames[code]?.let { "$it · " } ?: "") + code
private val regionNames = mapOf(
    "DE-BW" to "Baden-Württemberg", "DE-BY" to "Bayern", "DE-BE" to "Berlin", "DE-BB" to "Brandenburg",
    "DE-HB" to "Bremen", "DE-HH" to "Hamburg", "DE-HE" to "Hessen", "DE-MV" to "Mecklenburg-Vorpommern",
    "DE-NI" to "Niedersachsen", "DE-NW" to "Nordrhein-Westfalen", "DE-RP" to "Rheinland-Pfalz", "DE-SL" to "Saarland",
    "DE-SN" to "Sachsen", "DE-ST" to "Sachsen-Anhalt", "DE-SH" to "Schleswig-Holstein", "DE-TH" to "Thüringen",
    "AT-1" to "Burgenland", "AT-2" to "Kärnten", "AT-3" to "Niederösterreich", "AT-4" to "Oberösterreich",
    "AT-5" to "Salzburg", "AT-6" to "Steiermark", "AT-7" to "Tirol", "AT-8" to "Vorarlberg", "AT-9" to "Wien",
    "CH-AG" to "Aargau", "CH-AI" to "Appenzell Innerrhoden", "CH-AR" to "Appenzell Ausserrhoden", "CH-BE" to "Bern",
    "CH-BL" to "Basel-Landschaft", "CH-BS" to "Basel-Stadt", "CH-FR" to "Fribourg / Freiburg", "CH-GE" to "Genève",
    "CH-GL" to "Glarus", "CH-GR" to "Graubünden", "CH-JU" to "Jura", "CH-LU" to "Luzern", "CH-NE" to "Neuchâtel",
    "CH-NW" to "Nidwalden", "CH-OW" to "Obwalden", "CH-SG" to "St. Gallen", "CH-SH" to "Schaffhausen",
    "CH-SO" to "Solothurn", "CH-SZ" to "Schwyz", "CH-TG" to "Thurgau", "CH-TI" to "Ticino", "CH-UR" to "Uri",
    "CH-VD" to "Vaud", "CH-VS" to "Valais / Wallis", "CH-ZG" to "Zug", "CH-ZH" to "Zürich",
    "AU-ACT" to "Australian Capital Territory", "AU-NSW" to "New South Wales", "AU-NT" to "Northern Territory", "AU-QLD" to "Queensland", "AU-SA" to "South Australia",
    "AU-TAS" to "Tasmania", "AU-VIC" to "Victoria", "AU-WA" to "Western Australia",
    "CA-AB" to "Alberta", "CA-BC" to "British Columbia", "CA-MB" to "Manitoba", "CA-NB" to "New Brunswick", "CA-NL" to "Newfoundland and Labrador",
    "CA-NS" to "Nova Scotia", "CA-NT" to "Northwest Territories", "CA-NU" to "Nunavut", "CA-ON" to "Ontario", "CA-PE" to "Prince Edward Island",
    "CA-QC" to "Québec", "CA-SK" to "Saskatchewan", "CA-YT" to "Yukon",
    "ES-AN" to "Andalucía", "ES-AR" to "Aragón", "ES-AS" to "Asturias", "ES-CB" to "Cantabria", "ES-CL" to "Castilla y León",
    "ES-CM" to "Castilla-La Mancha", "ES-CN" to "Canarias", "ES-CT" to "Catalunya", "ES-EX" to "Extremadura", "ES-GA" to "Galicia",
    "ES-IB" to "Illes Balears", "ES-MC" to "Murcia", "ES-MD" to "Madrid", "ES-NC" to "Navarra", "ES-PV" to "Euskadi",
    "ES-RI" to "La Rioja", "ES-VC" to "Comunitat Valenciana",
    "NZ-AUK" to "Auckland", "NZ-BOP" to "Bay of Plenty", "NZ-CAN" to "Canterbury", "NZ-CIT" to "Chatham Islands", "NZ-GIS" to "Gisborne",
    "NZ-HKB" to "Hawke's Bay", "NZ-MBH" to "Marlborough", "NZ-MWT" to "Manawatū-Whanganui", "NZ-NSN" to "Nelson", "NZ-NTL" to "Northland",
    "NZ-OTA" to "Otago", "NZ-STL" to "Southland", "NZ-TKI" to "Taranaki", "NZ-WGN" to "Wellington", "NZ-WKO" to "Waikato",
    "NZ-WTC" to "West Coast",
    "PT-20" to "Açores", "PT-30" to "Madeira",
    "IT-32" to "Südtirol / Trentino",
    "BR-SP" to "São Paulo",
    "CL-AP" to "Arica y Parinacota", "CL-NB" to "Ñuble",
    "BQ-BO" to "Bonaire", "BQ-SA" to "Saba", "BQ-SE" to "Sint Eustatius",
    "SH-AC" to "Ascension", "SH-HL" to "Saint Helena", "SH-TA" to "Tristan da Cunha",
    "FM-KSA" to "Kosrae", "FM-PNI" to "Pohnpei", "FM-TRK" to "Chuuk", "FM-YAP" to "Yap",
    "SV-SS" to "San Salvador",
    "BA-BIH" to "Federacija BiH", "BA-SRP" to "Republika Srpska",
    "US-AK" to "Alaska", "US-AL" to "Alabama", "US-AZ" to "Arizona", "US-CA" to "California", "US-CO" to "Colorado",
    "US-CT" to "Connecticut", "US-DE" to "Delaware", "US-GA" to "Georgia", "US-HI" to "Hawaii", "US-IA" to "Iowa",
    "US-ID" to "Idaho", "US-IL" to "Illinois", "US-IN" to "Indiana", "US-KS" to "Kansas", "US-KY" to "Kentucky",
    "US-LA" to "Louisiana", "US-MA" to "Massachusetts", "US-MD" to "Maryland", "US-ME" to "Maine", "US-MI" to "Michigan",
    "US-MN" to "Minnesota", "US-MO" to "Missouri", "US-MS" to "Mississippi", "US-MT" to "Montana", "US-NC" to "North Carolina",
    "US-ND" to "North Dakota", "US-NE" to "Nebraska", "US-NH" to "New Hampshire", "US-NJ" to "New Jersey", "US-NM" to "New Mexico",
    "US-NY" to "New York", "US-OH" to "Ohio", "US-OK" to "Oklahoma", "US-OR" to "Oregon", "US-PA" to "Pennsylvania",
    "US-RI" to "Rhode Island", "US-SC" to "South Carolina", "US-SD" to "South Dakota", "US-TN" to "Tennessee", "US-TX" to "Texas",
    "US-UT" to "Utah", "US-VA" to "Virginia", "US-VT" to "Vermont", "US-WI" to "Wisconsin", "US-WV" to "West Virginia",
    "GB-ENG" to "England", "GB-SCT" to "Scotland", "GB-WLS" to "Wales", "GB-NIR" to "Northern Ireland",
)
