package com.wakeup.musicalarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/** One alarm. Days use java.util.Calendar numbering: SUNDAY = 1 … SATURDAY = 7. Empty = rings once. */
data class Alarm(
    val id: Int,
    var hour: Int,
    var minute: Int,
    var label: String = "",
    var days: MutableSet<Int> = mutableSetOf(),
    var songUri: String? = null,
    var songName: String? = null,
    var fadeSec: Int = 60,
    var snoozeMin: Int = 9,
    var enabled: Boolean = true
) {
    fun timeText(): String = String.format(Locale.US, "%02d:%02d", hour, minute)

    fun daysText(): String = when {
        days.isEmpty() -> "Once"
        days.size == 7 -> "Every day"
        days == setOf(2, 3, 4, 5, 6) -> "Weekdays"
        days == setOf(1, 7) -> "Weekends"
        else -> ORDER.filter { it in days }.joinToString(" ") { NAMES[it - 1] }
    }

    /** Next time this alarm should ring, strictly after [from]. */
    fun nextTrigger(from: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = from
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, minute)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        for (i in 0..7) {
            if (c.timeInMillis > from && (days.isEmpty() || c.get(Calendar.DAY_OF_WEEK) in days)) {
                return c.timeInMillis
            }
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return c.timeInMillis
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("hour", hour)
        put("minute", minute)
        put("label", label)
        put("days", JSONArray(days.toList()))
        put("songUri", songUri ?: "")
        put("songName", songName ?: "")
        put("fadeSec", fadeSec)
        put("snoozeMin", snoozeMin)
        put("enabled", enabled)
    }

    companion object {
        val NAMES = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        /** Monday-first display order. */
        val ORDER = listOf(2, 3, 4, 5, 6, 7, 1)

        fun fromJson(o: JSONObject): Alarm {
            val d = o.optJSONArray("days")
            val set = mutableSetOf<Int>()
            if (d != null) for (i in 0 until d.length()) set.add(d.getInt(i))
            return Alarm(
                id = o.getInt("id"),
                hour = o.getInt("hour"),
                minute = o.getInt("minute"),
                label = o.optString("label"),
                days = set,
                songUri = o.optString("songUri").ifEmpty { null },
                songName = o.optString("songName").ifEmpty { null },
                fadeSec = o.optInt("fadeSec", 60),
                snoozeMin = o.optInt("snoozeMin", 9),
                enabled = o.optBoolean("enabled", true)
            )
        }
    }
}

/** Saves alarms as JSON in SharedPreferences. */
object AlarmStore {
    private const val PREFS = "alarms"
    private const val KEY = "list"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context): MutableList<Alarm> {
        return try {
            val a = JSONArray(prefs(ctx).getString(KEY, "[]"))
            MutableList(a.length()) { Alarm.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun save(ctx: Context, list: List<Alarm>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        prefs(ctx).edit().putString(KEY, a.toString()).commit()
    }

    fun get(ctx: Context, id: Int): Alarm? = load(ctx).find { it.id == id }

    fun upsert(ctx: Context, alarm: Alarm) {
        val list = load(ctx)
        val i = list.indexOfFirst { it.id == alarm.id }
        if (i >= 0) list[i] = alarm else list.add(alarm)
        save(ctx, list)
    }

    fun delete(ctx: Context, id: Int) = save(ctx, load(ctx).filter { it.id != id })

    fun newId(ctx: Context): Int = (load(ctx).maxOfOrNull { it.id } ?: 0) + 1
}
