package trainer.core

/**
 * What a new "Gamma Program Data" sheet starts with when the app creates it (Sign in with Google):
 * every tab with its headers, and a simple dumbbell full-body program that works in most gyms and
 * home gyms. The coach (docs/FRIEND_SETUP.md) replaces the program after the setup interview.
 */
object Starter {
    const val TITLE = "Gamma Program Data"

    val headers: Map<String, List<String>> = linkedMapOf(
        Tabs.SCHEDULE to listOf("day", "activity", "workout", "optional", "notes"),
        Tabs.PROGRAM to listOf("workout", "order", "exercise", "sets", "rep_min", "rep_max", "rest_sec", "type", "active_from", "notes"),
        Tabs.EXERCISES to listOf("name", "full_name", "muscle_group", "equipment", "load_type", "default_rest_sec", "increment_lb", "status", "cues", "why"),
        Tabs.SESSIONS to listOf("session_id", "date", "workout", "status", "gym", "climbing", "start_time", "end_time", "notes", "duration_min", "strava_post", "photo", "strava_id"),
        Tabs.LOG to listOf("session_id", "date", "exercise", "set", "weight_lb", "reps", "notes", "logged_at"),
        Tabs.ACTIVITIES to listOf("date", "sport", "duration_min", "intensity", "notes", "source", "external_id", "id", "gym", "photo"),
        Tabs.GYMS to listOf("gym", "type", "equipment", "missing", "notes", "lat", "lng", "radius_m"),
        Tabs.INJURIES to listOf("issue", "status", "since", "details", "keep_doing", "avoid", "red_flags", "next_check", "last_updated"),
        Tabs.NOTES to listOf("topic", "note", "last_updated"),
        Tabs.BODY_WEIGHT to listOf("date", "weight_lb", "notes"),
        Tabs.APP_SETTINGS to listOf("setting", "value"),
    )

    private val exercises = listOf(
        listOf("Goblet squat", "Goblet Squat", "Quads, Glutes / Adductors, Core", "Dumbbell or kettlebell", "weight", "120", "5", "active", "Elbows inside knees, sit down between your heels.", "Starter program"),
        listOf("DB bench", "Dumbbell Bench Press", "Chest / Triceps, Front delts", "Dumbbells, bench", "weight", "120", "5", "active", "Shoulder blades back and down, lower to the chest.", "Starter program"),
        listOf("1-arm DB row", "One-Arm Dumbbell Row", "Lats, Mid back / Rear delts, Biceps", "Dumbbell, bench", "weight", "90", "5", "active", "Pull the elbow to the hip.", "Starter program"),
        listOf("Lateral raise", "Dumbbell Lateral Raise", "Side delts / Upper traps", "Dumbbells", "weight", "60", "2.5", "active", "Lead with the elbows, stop at shoulder height.", "Starter program"),
        listOf("Plank", "Front Plank", "Core / Obliques", "Floor", "time", "60", "", "active", "Squeeze glutes, ribs down.", "Starter program"),
        listOf("DB RDL", "Dumbbell Romanian Deadlift", "Hamstrings, Glutes / Lower back, Adductors", "Dumbbells", "weight", "120", "5", "active", "Push the hips back, flat back, feel the hamstrings.", "Starter program"),
        listOf("Split squat", "Dumbbell Split Squat", "Quads, Glutes / Adductors, Hamstrings", "Dumbbells", "weight", "90", "5", "active", "Front heel down, back knee towards the floor.", "Starter program"),
        listOf("DB shoulder press", "Seated Dumbbell Shoulder Press", "Front delts, Triceps / Side delts, Upper traps", "Dumbbells, bench", "weight", "90", "5", "active", "Press up and slightly in, ribs down.", "Starter program"),
        listOf("Chest-supported row", "Chest-Supported Dumbbell Row", "Mid back, Lats / Rear delts, Biceps", "Dumbbells, incline bench", "weight", "90", "5", "active", "Chest on the pad, squeeze shoulder blades.", "Starter program"),
        listOf("Calf raise", "Standing Dumbbell Calf Raise", "Calves", "Dumbbell, step", "weight", "60", "5", "active", "Full stretch at the bottom, pause at the top.", "Starter program"),
    )

    private val program = listOf(
        listOf("A", "1", "Goblet squat", "3", "8", "12", "", "main", "", ""),
        listOf("A", "2", "DB bench", "3", "8", "12", "", "main", "", ""),
        listOf("A", "3", "1-arm DB row", "3", "8", "12", "", "main", "", ""),
        listOf("A", "4", "Lateral raise", "2", "12", "20", "", "main", "", ""),
        listOf("A", "5", "Plank", "2", "30", "60", "", "main", "", "Seconds"),
        listOf("B", "1", "DB RDL", "3", "8", "12", "", "main", "", ""),
        listOf("B", "2", "Split squat", "3", "8", "12", "", "main", "", "Each leg"),
        listOf("B", "3", "DB shoulder press", "3", "8", "12", "", "main", "", ""),
        listOf("B", "4", "Chest-supported row", "3", "8", "12", "", "main", "", ""),
        listOf("B", "5", "Calf raise", "2", "10", "15", "", "main", "", ""),
    )

    private val schedule = listOf(
        listOf("Mon", "lift", "A", "no", ""),
        listOf("Tue", "rest", "", "", ""),
        listOf("Wed", "lift", "B", "no", ""),
        listOf("Thu", "rest", "", "", ""),
        listOf("Fri", "lift", "A", "no", ""),
        listOf("Sat", "rest", "", "", ""),
        listOf("Sun", "rest", "", "", ""),
    )

    /** Every tab as a grid (header first), ready to write. [today] is yyyy-MM-dd. */
    fun grids(today: String): Map<String, List<List<String>>> = headers.mapValues { (tab, h) ->
        listOf(h) + when (tab) {
            Tabs.EXERCISES -> exercises + ExerciseLibrary.rows.filter { r -> exercises.none { it[0].equals(r[0], true) } }
            Tabs.PROGRAM -> program
            Tabs.SCHEDULE -> schedule
            Tabs.NOTES -> listOf(
                listOf("Setup", "Starter program made by the app: two dumbbell full-body workouts. Your coach replaces it after asking about your goals, schedule, equipment and injuries (see FRIEND_SETUP.md).", today),
            )
            Tabs.APP_SETTINGS -> listOf(listOf("show_climbing", "auto"), listOf("show_activities", "auto"))
            else -> emptyList()
        }
    }
}
