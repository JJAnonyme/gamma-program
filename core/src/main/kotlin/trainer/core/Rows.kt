package trainer.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** One spreadsheet row, keyed by lower-case header name. Every value is a string, as the sheet shows it. */
typealias Row = Map<String, String>

/** Turns a raw grid (first row = headers) into rows keyed by header. Blank rows are dropped. */
fun tableToRows(grid: List<List<String>>): List<Row> {
    if (grid.isEmpty()) return emptyList()
    val header = grid[0].map { it.trim().lowercase() }
    return grid.drop(1)
        .filter { r -> r.any { it.isNotBlank() } }
        .map { r -> header.indices.filter { header[it].isNotEmpty() }.associate { header[it] to (r.getOrNull(it)?.trim() ?: "") } }
}

fun Row.str(key: String): String = this[key]?.trim() ?: ""
fun Row.dbl(key: String): Double? = str(key).replace(",", "").toDoubleOrNull()
fun Row.int(key: String): Int? = dbl(key)?.toInt()
fun Row.date(key: String): LocalDate? = parseDate(str(key))

private val usDate = DateTimeFormatter.ofPattern("M/d/yyyy")

fun parseDate(s: String): LocalDate? {
    val t = s.trim()
    if (t.isEmpty()) return null
    return runCatching { LocalDate.parse(t.take(10)) }.getOrNull()
        ?: runCatching { LocalDate.parse(t, usDate) }.getOrNull()
}

fun parseDay(s: String): DayOfWeek? {
    val t = s.trim().lowercase()
    if (t.length < 3) return null
    return DayOfWeek.entries.firstOrNull { it.name.lowercase().startsWith(t.take(3)) }
}

/** 35.0 -> "35", 2.5 -> "2.5" */
fun fmtNum(d: Double?): String {
    if (d == null) return ""
    return if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else "%.2f".format(java.util.Locale.US, d).trimEnd('0').trimEnd('.')
}
