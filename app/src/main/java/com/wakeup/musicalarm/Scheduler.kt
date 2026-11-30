package com.wakeup.musicalarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/** Talks to Android's AlarmManager. setAlarmClock() rings on time even in Doze / battery saver. */
object Scheduler {
    const val EXTRA_ID = "id"
    const val EXTRA_SNOOZE = "snooze"
    private const val SNOOZE_OFFSET = 100000

    private fun am(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am(ctx).canScheduleExactAlarms()

    /** (Re)schedules an alarm; cancels it if disabled. */
    fun schedule(ctx: Context, alarm: Alarm, from: Long = System.currentTimeMillis()) {
        cancel(ctx, alarm.id)
        if (alarm.enabled) setAt(ctx, alarm.nextTrigger(from), alarm.id, false)
    }

    fun snooze(ctx: Context, alarm: Alarm) {
        setAt(ctx, System.currentTimeMillis() + alarm.snoozeMin * 60_000L, alarm.id, true)
    }

    fun cancel(ctx: Context, id: Int) {
        am(ctx).cancel(firePi(ctx, id, false))
        am(ctx).cancel(firePi(ctx, id, true))
    }

    fun rescheduleAll(ctx: Context) {
        AlarmStore.load(ctx).forEach { schedule(ctx, it) }
    }

    private fun setAt(ctx: Context, time: Long, id: Int, snooze: Boolean) {
        val show = PendingIntent.getActivity(
            ctx, id, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val fire = firePi(ctx, id, snooze)
        try {
            am(ctx).setAlarmClock(AlarmManager.AlarmClockInfo(time, show), fire)
        } catch (e: SecurityException) {
            // Exact alarms not allowed: fall back to a slightly less precise alarm.
            am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, fire)
        }
    }

    private fun firePi(ctx: Context, id: Int, snooze: Boolean): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_SNOOZE, snooze)
        return PendingIntent.getBroadcast(
            ctx, if (snooze) id + SNOOZE_OFFSET else id, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
