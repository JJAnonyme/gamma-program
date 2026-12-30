package trainer.core

import java.time.DayOfWeek
import java.time.LocalDate

/** Tab names in the Google Sheet. */
object Tabs {
    const val SCHEDULE = "Schedule"
    const val PROGRAM = "Program"
    const val EXERCISES = "Exercises"
    const val SESSIONS = "Sessions"
    const val LOG = "Log"
    const val ACTIVITIES = "Activities"
    const val GYMS = "Gyms"
    const val INJURIES = "Injury Watch"
    const val NOTES = "Athlete Notes"
    const val BODY_WEIGHT = "Body Weight"

    /** Optional: setting | value rows the coach can set (show_climbing, show_activities: on/off). */
    const val APP_SETTINGS = "App Settings"
}

enum class LoadType {
    WEIGHT, BODYWEIGHT, TIME;

    companion object {
        fun parse(s: String): LoadType = when (s.trim().lowercase()) {
            "bodyweight" -> BODYWEIGHT
            "time" -> TIME
            else -> WEIGHT
        }
    }
}

data class Exercise(
    val name: String,
    val fullName: String = "",
    val muscleGroup: String = "",
    val equipment: String = "",
    val loadType: LoadType = LoadType.WEIGHT,
    val defaultRestSec: Int? = null,
    val incrementLb: Double? = null,
    val status: String = "active",
    val cues: String = "",
) {
    companion object {
        fun from(r: Row) = Exercise(
            name = r.str("name"),
            fullName = r.str("full_name"),
            muscleGroup = r.str("muscle_group"),
            equipment = r.str("equipment"),
            loadType = LoadType.parse(r.str("load_type")),
            defaultRestSec = r.int("default_rest_sec"),
            incrementLb = r.dbl("increment_lb"),
            status = r.str("status").lowercase().ifEmpty { "active" },
            cues = r.str("cues"),
        )
    }
}

data class ProgramRow(
    val workout: String,
    val order: Int,
    val exercise: String,
    val sets: Int,
    val repMin: Int?,
    val repMax: Int?,
    val restSec: Int?,
    val type: String,
    val activeFrom: LocalDate?,
    val notes: String,
) {
    val isWarmup get() = type == "warmup" || workout == "*"

    companion object {
        fun from(r: Row) = ProgramRow(
            workout = r.str("workout"),
            order = r.int("order") ?: 0,
            exercise = r.str("exercise"),
            sets = r.int("sets") ?: 3,
            repMin = r.int("rep_min"),
            repMax = r.int("rep_max") ?: r.int("rep_min"),
            restSec = r.int("rest_sec"),
            type = r.str("type").lowercase().ifEmpty { "main" },
            activeFrom = r.date("active_from"),
            notes = r.str("notes"),
        )
    }
}

data class ScheduleRow(
    val day: DayOfWeek,
    val activity: String,
    val workout: String,
    val optional: Boolean,
    val notes: String,
) {
    companion object {
        fun from(r: Row): ScheduleRow? {
            val day = parseDay(r.str("day")) ?: return null
            return ScheduleRow(
                day = day,
                activity = r.str("activity").lowercase(),
                workout = r.str("workout"),
                optional = r.str("optional").lowercase() in setOf("yes", "y", "true"),
                notes = r.str("notes"),
            )
        }
    }
}

/**
 * A place you train. [type] is "climbing", "gym" or "both". [lat]/[lng] are saved from the phone
 * ("Add this location") so the app can pick the gym you're standing in.
 */
data class Gym(
    val name: String,
    val type: String = "gym",
    val equipment: String = "",
    val missing: String = "",
    val notes: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val radiusM: Int? = null,
) {
    val forClimbing get() = type == "climbing" || type == "both"
    val forLifting get() = type != "climbing"

    fun toRow(): Row = mapOf(
        "gym" to name,
        "type" to type,
        "lat" to (lat?.let { "%.6f".format(java.util.Locale.ROOT, it) } ?: ""),
        "lng" to (lng?.let { "%.6f".format(java.util.Locale.ROOT, it) } ?: ""),
        "radius_m" to (radiusM?.toString() ?: ""),
    )

    companion object {
        fun from(r: Row) = Gym(
            r.str("gym"), r.str("type").lowercase().ifEmpty { "gym" }, r.str("equipment"), r.str("missing"), r.str("notes"),
            r.dbl("lat"), r.dbl("lng"), r.int("radius_m"),
        )
    }
}

object SessionStatus {
    const val DONE = "done"
    const val PARTIAL = "partial"
    const val IN_PROGRESS = "in_progress"
}

data class Session(
    val id: String,
    val date: LocalDate,
    val workout: String,
    val status: String,
    val gym: String = "",
    val climbing: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val notes: String = "",
    /** Minutes of training, pauses left out. */
    val durationMin: Int? = null,
    /** "yes" asks the sheet's script to post this workout to Strava. */
    val stravaPost: String = "",
    /** Set by the sheet's script (Drive photo link, Strava activity id); the app never writes them. */
    val photo: String = "",
    val stravaId: String = "",
) {
    fun toRow(): Row = mapOf(
        "session_id" to id,
        "date" to date.toString(),
        "workout" to workout,
        "status" to status,
        "gym" to gym,
        "climbing" to climbing,
        "start_time" to startTime,
        "end_time" to endTime,
        "notes" to notes,
        "duration_min" to (durationMin?.toString() ?: ""),
        "strava_post" to stravaPost,
    )

    companion object {
        fun from(r: Row): Session? {
            val id = r.str("session_id").ifEmpty { return null }
            val date = r.date("date") ?: parseDate(id) ?: return null
            return Session(
                id, date, r.str("workout"), r.str("status").lowercase().ifEmpty { SessionStatus.DONE },
                r.str("gym"), r.str("climbing").lowercase(), r.str("start_time"), r.str("end_time"), r.str("notes"),
                r.int("duration_min"), r.str("strava_post"), r.str("photo"), r.str("strava_id"),
            )
        }
    }
}

data class SetLog(
    val sessionId: String,
    val date: LocalDate,
    val exercise: String,
    val set: Int,
    val weightLb: Double?,
    val reps: Int?,
    val notes: String = "",
    val loggedAt: String = "",
) {
    fun toRow(): Row = mapOf(
        "session_id" to sessionId,
        "date" to date.toString(),
        "exercise" to exercise,
        "set" to set.toString(),
        "weight_lb" to fmtNum(weightLb),
        "reps" to (reps?.toString() ?: ""),
        "notes" to notes,
        "logged_at" to loggedAt,
    )

    companion object {
        fun from(r: Row): SetLog? {
            val sid = r.str("session_id").ifEmpty { return null }
            val ex = r.str("exercise").ifEmpty { return null }
            return SetLog(
                sid, r.date("date") ?: parseDate(sid) ?: return null, ex, r.int("set") ?: 1,
                r.dbl("weight_lb"), r.int("reps"), r.str("notes"), r.str("logged_at"),
            )
        }
    }
}

data class Activity(
    val id: String,
    val date: LocalDate,
    val sport: String,
    val durationMin: Int?,
    val intensity: String = "",
    val notes: String = "",
    val source: String = "manual",
    val externalId: String = "",
    val gym: String = "",
    val photo: String = "",
) {
    fun toRow(): Row = mapOf(
        "id" to id,
        "gym" to gym,
        "date" to date.toString(),
        "sport" to sport,
        "duration_min" to (durationMin?.toString() ?: ""),
        "intensity" to intensity,
        "notes" to notes,
        "source" to source,
        "external_id" to externalId,
    )

    companion object {
        fun from(r: Row): Activity? {
            val date = r.date("date") ?: return null
            return Activity(
                r.str("id"), date, r.str("sport").lowercase(), r.int("duration_min"),
                r.str("intensity"), r.str("notes"), r.str("source"), r.str("external_id"), r.str("gym"), r.str("photo"),
            )
        }
    }
}

/** One weigh-in from the Body Weight tab. One per day: logging the same date again replaces it. */
data class BodyWeight(val date: LocalDate, val weightLb: Double, val notes: String = "") {
    fun toRow(): Row = mapOf("date" to date.toString(), "weight_lb" to fmtNum(weightLb), "notes" to notes)

    companion object {
        fun from(r: Row): BodyWeight? {
            val date = r.date("date") ?: return null
            val w = r.str("weight_lb").replace(",", ".").toDoubleOrNull() ?: return null
            return BodyWeight(date, w, r.str("notes"))
        }
    }
}
