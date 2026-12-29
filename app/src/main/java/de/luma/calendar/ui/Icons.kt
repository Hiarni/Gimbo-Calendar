package de.luma.calendar.ui

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

object Icons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = name in listOf("Zurück", "Vorheriger Zeitraum", "Nächster Zeitraum"))
        .addPath(PathParser().parsePathString(path).toNodes(), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    private fun filled(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black), stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    private const val STAR = "M12,3L14.8,8.7L21,9.6L16.5,14L17.6,20.2L12,17.3L6.4,20.2L7.5,14L3,9.6L9.2,8.7Z"
    val Star by lazy { icon("Wichtig", STAR) }
    val StarFilled by lazy { filled("Wichtig", STAR) }
    val Later by lazy { icon("Auf morgen verschieben", "M4,12H16M11,7L16,12L11,17M20,5V19") }
    val People by lazy { icon("Gemeinsam", "M14,7A3,3 0,1 1,8,7A3,3 0,1 1,14,7M4,21V18Q4,13 11,13Q18,13 18,18V21M17,4Q21,4 21,8Q21,11 18,11M20,14Q23,15 23,19V21") }
    val Sync by lazy { icon("Synchronisieren", "M4,10A8,8 0,0 1,18,6L21,9M21,4V9H16M20,14A8,8 0,0 1,6,18L3,15M3,20V15H8") }
    val Overview by lazy { icon("Übersicht", "M4,3H10V10H3V4Q3,3 4,3M15,3H20Q21,3 21,4V10H14V3ZM3,14H10V21H4Q3,21 3,20ZM14,14H21V20Q21,21 20,21H14Z") }
    val Tag by lazy { icon("Kategorie", "M3,4H12L22,14L14,22L3,11ZM7,7H7.1") }
    val Bell by lazy { icon("Erinnerung", "M5,17H19L17,14V9A5,5 0,0 0,7,9V14ZM10,21H14M11,2H13") }
    val Calendar by lazy { icon("Kalender", "M5,4H19Q21,4 21,6V20Q21,22 19,22H5Q3,22 3,20V6Q3,4 5,4M7,2V7M17,2V7M3,10H21M7,14H9M15,14H17M7,18H9") }
    val Agenda by lazy { icon("Agenda", "M8,6H21M8,12H21M8,18H16M3,6H3.1M3,12H3.1M3,18H3.1") }
    val Search by lazy { icon("Suche", "M17,10A7,7 0,1 1,3,10A7,7 0,1 1,17,10M15,15L21,21") }
    val Settings by lazy { icon("Einstellungen", "M19.07,9.81L21.74,10.23L21.74,13.77L19.07,14.19L18.55,15.45L20.14,17.63L17.63,20.14L15.45,18.55L14.19,19.07L13.77,21.74L10.23,21.74L9.81,19.07L8.55,18.55L6.37,20.14L3.86,17.63L5.45,15.45L4.93,14.19L2.26,13.77L2.26,10.23L4.93,9.81L5.45,8.55L3.86,6.37L6.37,3.86L8.55,5.45L9.81,4.93L10.23,2.26L13.77,2.26L14.19,4.93L15.45,5.45L17.63,3.86L20.14,6.37L18.55,8.55ZM15,12A3,3 0,1 1,9,12A3,3 0,1 1,15,12") }
    val CalendarBlank by lazy { icon("Heute", "M5,4H19Q21,4 21,6V20Q21,22 19,22H5Q3,22 3,20V6Q3,4 5,4M7,2V6M17,2V6M3,9H21") }
    val Gesture by lazy { icon("Gesten", "M3,8H14M3,8L6,5M3,8L6,11M21,16H10M21,16L18,13M21,16L18,19") }
    val More by lazy { icon("Mehr", "M13,5A1,1 0,1 1,11,5A1,1 0,1 1,13,5M13,12A1,1 0,1 1,11,12A1,1 0,1 1,13,12M13,19A1,1 0,1 1,11,19A1,1 0,1 1,13,19") }
    val Up by lazy { icon("Nach oben", "M6,15L12,9L18,15") }
    val Down by lazy { icon("Nach unten", "M6,9L12,15L18,9") }
    val Notes by lazy { icon("Notizblock", "M6,3H19Q21,3 21,5V19Q21,21 19,21H6Q4,21 4,19V5Q4,3 6,3M8,3V21M11,8H17M11,12H17M11,16H15M2,7H6M2,12H6M2,17H6") }
    val Pin by lazy { icon("Anheften", "M8,3H16L15,9L19,13H5L9,9ZM12,13V22") }
    val Archive by lazy { icon("Archiv", "M3,3H21V7H3ZM5,7V21H19V7M10,11H14") }
    val Share by lazy { icon("Teilen", "M6,13L18,6M6,13L18,20M8,13A3,3 0,1 1,2,13A3,3 0,1 1,8,13M22,5A3,3 0,1 1,16,5A3,3 0,1 1,22,5M22,20A3,3 0,1 1,16,20A3,3 0,1 1,22,20") }
    val Shift by lazy { icon("Schichtplan", "M20,12A8,8 0,1 1,17,5.8M21,3V7H17M12,7V12L15,14") }
    val Palette by lazy { icon("Darstellung", "M12,3A9,9 0,1 0,12,21Q14,21 14,19Q14,17 16,17H18Q21,17 21,13Q21,3 12,3M7.5,11H7.6M10,7H10.1M15,7H15.1M17.5,11H17.6") }
    val Info by lazy { icon("Info", "M21,12A9,9 0,1 1,3,12A9,9 0,1 1,21,12M12,11V16M12,8H12.1") }
    val Add by lazy { icon("Hinzufügen", "M12,5V19M5,12H19") }
    val Back by lazy { icon("Zurück", "M19,12H5M12,5L5,12L12,19") }
    val Left by lazy { icon("Vorheriger Zeitraum", "M15,6L9,12L15,18") }
    val Right by lazy { icon("Nächster Zeitraum", "M9,6L15,12L9,18") }
    val Close by lazy { icon("Schließen", "M6,6L18,18M18,6L6,18") }
    val Clock by lazy { icon("Zeit", "M22,12A10,10 0,1 1,2,12A10,10 0,1 1,22,12M12,6V12L16,15") }
    val Location by lazy { icon("Ort", "M12,22C8,17 4,13 4,9A8,8 0,1 1,20,9C20,13 16,17 12,22M15,9A3,3 0,1 1,9,9A3,3 0,1 1,15,9") }
    val Repeat by lazy { icon("Wiederholung", "M3,8H18L15,5M18,8L15,11M21,16H6L9,13M6,16L9,19") }
    val Delete by lazy { icon("Löschen", "M3,6H21M9,6V3H15V6M5,6L6,21H18L19,6M10,10V17M14,10V17") }
    val Today by lazy { icon("Heute", "M5,4H19Q21,4 21,6V20Q21,22 19,22H5Q3,22 3,20V6Q3,4 5,4M7,2V7M17,2V7M3,10H21M14,15A2,2 0,1 1,10,15A2,2 0,1 1,14,15") }
    val Sort by lazy { icon("Sortieren", "M7,4V20M7,20L3,16M7,20L11,16M17,20V4M17,4L13,8M17,4L21,8") }
    val Drag by lazy { icon("Verschieben", "M5,9H19M5,15H19") }
    val Filter by lazy { icon("Filter", "M3,5H21M6,12H18M10,19H14") }
    val Undo by lazy { icon("Wiederherstellen", "M9,14L4,9L9,4M4,9H14A6,6 0,0 1,14,21H10") }
    val Lock by lazy { icon("Gesperrt", "M6,11H18Q19,11 19,12V20Q19,21 18,21H6Q5,21 5,20V12Q5,11 6,11M8,11V8A4,4 0,0 1,16,8V11M12,15V17") }
    val Picture by lazy { icon("Bild", "M5,4H19Q21,4 21,6V18Q21,20 19,20H5Q3,20 3,18V6Q3,4 5,4M3,16L8,11L13,16L16,13L21,17M16,8.5A1,1 0,1 1,14,8.5A1,1 0,1 1,16,8.5") }
    val Ruler by lazy { icon("Größe", "M4,8H20Q21,8 21,9V15Q21,16 20,16H4Q3,16 3,15V9Q3,8 4,8M7,8V11M11,8V12M15,8V11M18,8V11") }
    val TaskBox by lazy { icon("Aufgaben", "M6,3H18Q21,3 21,6V18Q21,21 18,21H6Q3,21 3,18V6Q3,3 6,3M8,12L11,15L16,9") }
    val Edit by lazy { icon("Bearbeiten", "M4,20L5,15L16,4Q18,2 20,4Q22,6 20,8L9,19ZM14,6L18,10") }
    val Copy by lazy { icon("Duplizieren", "M10,8H19Q21,8 21,10V19Q21,21 19,21H10Q8,21 8,19V10Q8,8 10,8M16,8V5Q16,3 14,3H5Q3,3 3,5V14Q3,16 5,16H8") }
    val Bookmark by lazy { icon("Vorlage", "M7,3H17Q19,3 19,5V21L12,16L5,21V5Q5,3 7,3") }
    val Select by lazy { icon("Auswählen", "M21,12A9,9 0,1 1,3,12A9,9 0,1 1,21,12M8,12L11,15L16,9") }
    val Circle by lazy { icon("Nicht ausgewählt", "M21,12A9,9 0,1 1,3,12A9,9 0,1 1,21,12") }
    val Tune by lazy { icon("Anpassen", "M4,7H13M19,7H20M4,17H5M11,17H20M19,7A3,3 0,1 1,13,7A3,3 0,1 1,19,7M11,17A3,3 0,1 1,5,17A3,3 0,1 1,11,17") }
    val Columns by lazy { icon("Spalten", "M4,3H9Q10,3 10,4V20Q10,21 9,21H4Q3,21 3,20V4Q3,3 4,3M15,3H20Q21,3 21,4V20Q21,21 20,21H15Q14,21 14,20V4Q14,3 15,3") }
    val Check by lazy { icon("Ausgewählt", "M4,12L9,17L20,6") }
}
