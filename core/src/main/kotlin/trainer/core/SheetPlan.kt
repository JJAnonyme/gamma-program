package trainer.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * The same write rules as apps-script/Code.gs, for when the app talks to the Google Sheets API directly
 * (Sign in with Google): an upsert overwrites the row with the same key (only the columns it carries)
 * or appends one, a delete removes the row. Works on the grids as read, and returns the edits in order.
 */
object SheetPlan {

    sealed class Edit {
        abstract val tab: String

        /** [row] and [col] are 0-based sheet positions (row 0 is the header). */
        data class SetCell(override val tab: String, val row: Int, val col: Int, val header: String, val value: String) : Edit()
        data class AppendRow(override val tab: String, val headers: List<String>, val values: List<String>) : Edit()
        data class DeleteRow(override val tab: String, val row: Int) : Edit()
    }

    data class Result(val edits: List<Edit>, val applied: Set<Long>, val failed: Map<Long, String>)

    /** [grids]: every tab as read (first row = header). Tabs missing from it make their ops fail. */
    fun plan(grids: Map<String, List<List<String>>>, ops: List<Op>): Result {
        val edits = mutableListOf<Edit>()
        val applied = mutableSetOf<Long>()
        val failed = mutableMapOf<Long, String>()
        val work = mutableMapOf<String, Pair<List<String>, MutableList<MutableList<String>>>>()

        for (op in ops) {
            val cols = Keys.columns[op.tab]
            if (cols == null) { failed[op.id] = "The app may not write to ${op.tab}"; continue }
            val grid = grids[op.tab]
            if (grid == null) { failed[op.id] = "No tab named ${op.tab}"; continue }
            val (header, rows) = work.getOrPut(op.tab) {
                (grid.firstOrNull() ?: emptyList()).map { it.trim().lowercase() } to grid.drop(1).map { it.toMutableList() }.toMutableList()
            }
            fun keyOf(get: (String) -> String) = cols.joinToString("|") { normalize(get(it)) }
            val want = keyOf { op.row[it] ?: "" }
            if (want.replace("|", "").isEmpty()) { failed[op.id] = "Missing key"; continue }
            val idx = rows.indexOfFirst { r -> keyOf { c -> header.indexOf(c).let { i -> if (i >= 0) r.getOrNull(i) ?: "" else "" } } == want }

            if (op.kind == Op.DELETE) {
                if (idx >= 0) {
                    edits += Edit.DeleteRow(op.tab, idx + 1)
                    rows.removeAt(idx)
                }
            } else if (idx >= 0) {
                header.forEachIndexed { c, h ->
                    if (h.isNotEmpty() && op.row.containsKey(h)) {
                        val v = op.row[h] ?: ""
                        edits += Edit.SetCell(op.tab, idx + 1, c, h, v)
                        while (rows[idx].size <= c) rows[idx].add("")
                        rows[idx][c] = v
                    }
                }
            } else {
                val values = header.map { h -> if (h.isNotEmpty()) op.row[h] ?: "" else "" }
                edits += Edit.AppendRow(op.tab, header, values)
                rows += values.toMutableList()
            }
            applied += op.id
        }
        return Result(edits, applied, failed)
    }

    /** "3" and "3.0" match; so do " a " and "a". */
    fun normalize(v: String): String {
        val s = v.trim()
        return s.toDoubleOrNull()?.let { plain(it) } ?: s
    }

    /** 40.0 -> "40", 45.486894 -> "45.486894" (full precision, unlike [fmtNum]). */
    fun plain(d: Double): String =
        if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) < 1e15) d.toLong().toString() else d.toBigDecimal().stripTrailingZeros().toPlainString()

    // ------------------------------------------------------------------ cells

    val DATE_COLUMNS = setOf("date", "active_from", "next_check", "last_updated")
    val TIME_COLUMNS = setOf("start_time", "end_time")
    private val EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private val NUMBER = Regex("-?\\d+(\\.\\d+)?")

    /** What to store for a value: a number (with a display format for dates and times) or text. */
    sealed class Cell {
        data class Num(val value: Double, val format: String? = null) : Cell()
        data class Text(val value: String) : Cell()
    }

    fun cellFor(header: String, value: String): Cell {
        val v = value.trim()
        if (header in DATE_COLUMNS) runCatching { LocalDate.parse(v) }.getOrNull()?.let {
            return Cell.Num(ChronoUnit.DAYS.between(EPOCH, it).toDouble(), "yyyy-mm-dd")
        }
        if (header in TIME_COLUMNS && Regex("\\d{1,2}:\\d{2}").matches(v)) runCatching { LocalTime.parse(v.padStart(5, '0')) }.getOrNull()?.let {
            return Cell.Num(it.toSecondOfDay() / 86400.0, "hh:mm")
        }
        if (NUMBER.matches(v) && !(v.length > 1 && v.startsWith("0") && !v.startsWith("0."))) return Cell.Num(v.toDouble())
        return Cell.Text(value)
    }

    /**
     * A cell as read with valueRenderOption=UNFORMATTED_VALUE and dateTimeRenderOption=SERIAL_NUMBER,
     * turned into the text the app expects (dates yyyy-MM-dd, times HH:mm), like Code.gs does.
     */
    fun cellText(header: String, raw: Any?): String = when (raw) {
        null -> ""
        is Boolean -> raw.toString()
        is Number -> {
            val d = raw.toDouble()
            when {
                header in DATE_COLUMNS && d >= 1 -> EPOCH.plusDays(d.toLong()).toString()
                header in TIME_COLUMNS && d >= 0 && d < 1 -> LocalTime.ofSecondOfDay(Math.round(d * 86400) % 86400).toString().take(5)
                else -> plain(d)
            }
        }
        else -> raw.toString().trim()
    }
}
