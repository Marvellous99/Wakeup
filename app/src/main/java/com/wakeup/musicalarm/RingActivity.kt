package com.wakeup.musicalarm

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

/** Full-screen ringing screen that shows over the lock screen. */
class RingActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_ring)

        val alarm = AlarmService.current
            ?: AlarmStore.get(this, intent.getIntExtra(Scheduler.EXTRA_ID, -1))
        if (alarm == null) { finish(); return }

        findViewById<TextView>(R.id.ringTime).text = alarm.timeText()
        findViewById<TextView>(R.id.ringLabel).text = alarm.label.ifBlank { "Good morning" }
        findViewById<TextView>(R.id.ringSong).text = "♪ " + (alarm.songName ?: "Default alarm sound")

        val snooze = findViewById<Button>(R.id.snoozeButton)
        snooze.text = "Snooze ${alarm.snoozeMin} min"
        snooze.setOnClickListener { send(AlarmService.ACTION_SNOOZE) }
        findViewById<Button>(R.id.stopButton).setOnClickListener { send(AlarmService.ACTION_STOP) }

        AlarmService.onFinished = { runOnUiThread { finish() } }
    }

    private fun send(action: String) {
        startService(Intent(this, AlarmService::class.java).setAction(action))
        finish()
    }

    @Deprecated("Back is disabled while ringing; use Stop or Snooze.")
    override fun onBackPressed() { /* ignore */ }

    override fun onDestroy() {
        AlarmService.onFinished = null
        super.onDestroy()
    }
}
