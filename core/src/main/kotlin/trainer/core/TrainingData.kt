package trainer.core

/**
 * A change waiting to be written to the sheet. The sheet applies the same rules:
 * an upsert replaces the row with the same key (or appends), a delete removes it.
 */
data class Op(val id: Long, val tab: String, val kind: String, val row: Row) {
    companion object {
        const val UPSERT = "upsert"
        const val DELETE = "delete"
    }
}

object Keys {
    /** Key columns per tab, matching apps-script/Code.gs. Tabs without keys are read-only for the app. */
    val columns: Map<String, List<String>> = mapOf(
        Tabs.SESSIONS to listOf("session_id"),
        Tabs.LOG to listOf("session_id", "exercise", "set"),
        Tabs.ACTIVITIES to listOf("id"),
        Tabs.GYMS to listOf("gym"),
        Tabs.BODY_WEIGHT to listOf("date"),
    )

    fun of(tab: String, row: Row): String? {
        val cols = columns[tab] ?: return null
        return cols.joinToString("|") { normalize(row.str(it)) }
    }

    /** "3" and "3.0" are the same set number. */
    private fun normalize(v: String): String = v.toDoubleOrNull()?.let { fmtNum(it) } ?: v
}

/** Everything the app knows: the last copy of the sheet plus local changes not yet confirmed by it. */
data class TrainingData(
    val tables: Map<String, List<Row>> = emptyMap(),
    val pending: List<Op> = emptyList(),
) {
    /** The tab as the app should see it: sheet rows with pending ops applied on top. */
    fun view(tab: String): List<Row> {
        val ops = pending.filter { it.tab == tab }
        val base = tables[tab].orEmpty()
        if (ops.isEmpty()) return base
        val out = base.toMutableList()
        for (op in ops) {
            val key = Keys.of(tab, op.row)
            val idx = if (key == null) -1 else out.indexOfFirst { Keys.of(tab, it) == key }
            when (op.kind) {
                Op.DELETE -> if (idx >= 0) out.removeAt(idx)
                else -> if (idx >= 0) out[idx] = out[idx] + op.row else out.add(op.row)
            }
        }
        return out
    }

    fun withOp(op: Op) = copy(pending = pending + op)

    val exercises: List<Exercise> by lazy { view(Tabs.EXERCISES).map(Exercise::from).filter { it.name.isNotEmpty() } }
    val program: List<ProgramRow> by lazy { view(Tabs.PROGRAM).map(ProgramRow::from).filter { it.exercise.isNotEmpty() } }
    val schedule: List<ScheduleRow> by lazy { view(Tabs.SCHEDULE).mapNotNull(ScheduleRow::from) }
    val gyms: List<Gym> by lazy { view(Tabs.GYMS).map(Gym::from).filter { it.name.isNotEmpty() } }
    val sessions: List<Session> by lazy { view(Tabs.SESSIONS).mapNotNull(Session::from) }
    val logs: List<SetLog> by lazy { view(Tabs.LOG).mapNotNull(SetLog::from) }
    val activities: List<Activity> by lazy { view(Tabs.ACTIVITIES).mapNotNull(Activity::from) }
    /** App Settings tab as a map; a value set in the app's own Settings screen wins over it. */
    val appSettings: Map<String, String> by lazy {
        view(Tabs.APP_SETTINGS).mapNotNull { r -> r["setting"]?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { it to (r["value"] ?: "").trim().lowercase() } }.toMap()
    }

    fun sheetSwitch(name: String): Boolean? = when (appSettings[name]) {
        "on", "yes", "true" -> true
        "off", "no", "false" -> false
        else -> null
    }

    val bodyWeights: List<BodyWeight> by lazy { view(Tabs.BODY_WEIGHT).mapNotNull(BodyWeight::from).sortedBy { it.date } }

    fun exercise(name: String): Exercise? = exercises.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Workout names in the program (A, B, C...), in first-seen order, excluding warm-ups. */
    val workoutNames: List<String> by lazy { program.filter { !it.isWarmup }.map { it.workout }.distinct() }
}
