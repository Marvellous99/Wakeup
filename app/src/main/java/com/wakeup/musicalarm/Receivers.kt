package com.wakeup.musicalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fired by AlarmManager at alarm time. Starts the ringing service. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
        val snooze = intent.getBooleanExtra(Scheduler.EXTRA_SNOOZE, false)
        val alarm = AlarmStore.get(ctx, id) ?: return
        if (!snooze) {
            if (!alarm.enabled) return
            if (alarm.days.isEmpty()) {
                alarm.enabled = false            // one-time alarm: switch off after ringing
                AlarmStore.upsert(ctx, alarm)
            } else {
                // repeating: book the next day (skip ahead a minute so it can't re-fire now)
                Scheduler.schedule(ctx, alarm, System.currentTimeMillis() + 60_000L)
            }
        }
        val svc = Intent(ctx, AlarmService::class.java)
            .setAction(AlarmService.ACTION_RING)
            .putExtra(Scheduler.EXTRA_ID, id)
        try {
            ctx.startForegroundService(svc)
        } catch (e: Exception) {
            // Should not happen for exact alarms; nothing else we can do from here.
        }
    }
}

/** Alarms are wiped when the phone restarts or the clock changes, so book them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Scheduler.rescheduleAll(ctx)
    }
}
