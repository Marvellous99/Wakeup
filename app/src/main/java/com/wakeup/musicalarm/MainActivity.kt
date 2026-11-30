package com.wakeup.musicalarm

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import android.widget.ToggleButton

class MainActivity : Activity() {

    companion object {
        private const val REQ_SONG = 7
        private val FADE_VALUES = intArrayOf(0, 30, 60, 120)
        private val FADE_LABELS = arrayOf(
            "Full volume straight away", "Fade in over 30 seconds",
            "Fade in over 1 minute", "Fade in over 2 minutes"
        )
        private val SNOOZE_VALUES = intArrayOf(5, 9, 10, 15)
    }

    private lateinit var list: LinearLayout
    private lateinit var nextText: TextView
    private lateinit var warning: TextView
    private lateinit var emptyText: TextView
    private var onSongPicked: ((Uri, String) -> Unit)? = null
    private val tick = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() { updateNext(); tick.postDelayed(this, 30_000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        list = findViewById(R.id.alarmList)
        nextText = findViewById(R.id.nextText)
        warning = findViewById(R.id.warning)
        emptyText = findViewById(R.id.emptyText)
        findViewById<Button>(R.id.addButton).setOnClickListener { editAlarm(null) }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        render()
        checkPermissions()
        tick.post(ticker)
    }

    override fun onPause() {
        tick.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        checkPermissions()
    }

    // ---------- permission banner ----------

    private fun checkPermissions() {
        val nm = getSystemService(NotificationManager::class.java)
        val am = getSystemService(AlarmManager::class.java)
        val pkg = Uri.parse("package:$packageName")
        when {
            !nm.areNotificationsEnabled() -> showWarning(
                "Tap here to allow notifications, so the alarm can show its ring screen."
            ) {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            }
            Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent() -> showWarning(
                "Tap here to allow full-screen alarms, so the ring screen appears over your lock screen."
            ) {
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
                }
            }
            Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms() -> showWarning(
                "Tap here to allow “Alarms & reminders”, so alarms ring exactly on time."
            ) {
                if (Build.VERSION.SDK_INT >= 31) {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
                }
            }
            else -> warning.visibility = View.GONE
        }
    }

    private fun showWarning(text: String, action: () -> Unit) {
        warning.text = text
        warning.visibility = View.VISIBLE
        warning.setOnClickListener {
            try { action() } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    // ---------- list ----------

    private fun render() {
        list.removeAllViews()
        val alarms = AlarmStore.load(this).sortedBy { it.hour * 60 + it.minute }
        emptyText.visibility = if (alarms.isEmpty()) View.VISIBLE else View.GONE
        for (a in alarms) {
            val row = layoutInflater.inflate(R.layout.item_alarm, list, false)
            row.findViewById<TextView>(R.id.rowTime).text = a.timeText()
            row.findViewById<TextView>(R.id.rowLabel).text = a.label.ifBlank { "Alarm" }
            row.findViewById<TextView>(R.id.rowInfo).text =
                "${a.daysText()} · ♪ ${a.songName ?: "Default alarm sound"}"
            row.alpha = if (a.enabled) 1f else 0.5f
            val sw = row.findViewById<Switch>(R.id.rowSwitch)
            sw.isChecked = a.enabled
            sw.setOnCheckedChangeListener { _, on ->
                a.enabled = on
                AlarmStore.upsert(this, a)
                Scheduler.schedule(this, a)
                if (on) toastWhen(a)
                list.post { render() }
            }
            row.setOnClickListener { editAlarm(a) }
            list.addView(row)
        }
        updateNext()
    }

    private fun updateNext() {
        val next = AlarmStore.load(this).filter { it.enabled }.minOfOrNull { it.nextTrigger() }
        nextText.text = if (next == null) "No alarms on" else "Next alarm in " + untilText(next)
    }

    private fun untilText(time: Long): String {
        val mins = ((time - System.currentTimeMillis()) / 60_000L).toInt() + 1
        val h = mins / 60
        val m = mins % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }

    private fun toastWhen(a: Alarm) {
        Toast.makeText(this, "Alarm set for ${untilText(a.nextTrigger())} from now", Toast.LENGTH_SHORT).show()
    }

    // ---------- add / edit dialog ----------

    private fun editAlarm(existing: Alarm?) {
        val a = existing?.copy(days = existing.days.toMutableSet())
            ?: Alarm(AlarmStore.newId(this), 6, 30, days = mutableSetOf(2, 3, 4, 5, 6))

        val v = layoutInflater.inflate(R.layout.dialog_alarm, null)
        val picker = v.findViewById<TimePicker>(R.id.timePicker)
        picker.setIs24HourView(DateFormat.is24HourFormat(this))
        picker.hour = a.hour
        picker.minute = a.minute

        val label = v.findViewById<EditText>(R.id.labelInput)
        label.setText(a.label)

        // repeat-day chips
        val dayRow = v.findViewById<LinearLayout>(R.id.dayRow)
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 42f, resources.displayMetrics).toInt()
        val gap = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 3f, resources.displayMetrics).toInt()
        val toggles = Alarm.ORDER.map { d ->
            ToggleButton(this).apply {
                val letter = Alarm.NAMES[d - 1].substring(0, 1)
                textOn = letter; textOff = letter
                isChecked = d in a.days
                setBackgroundResource(R.drawable.chip_bg)
                setTextColor(resources.getColorStateList(R.color.chip_text, theme))
                contentDescription = Alarm.NAMES[d - 1]
                layoutParams = LinearLayout.LayoutParams(0, size, 1f).apply { setMargins(gap, 0, gap, 0) }
                tag = d
            }.also { dayRow.addView(it) }
        }

        val songButton = v.findViewById<Button>(R.id.songButton)
        songButton.text = "♪ " + (a.songName ?: "Default alarm sound")
        songButton.setOnClickListener {
            onSongPicked = { uri, name ->
                a.songUri = uri.toString(); a.songName = name
                songButton.text = "♪ $name"
            }
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*")
            startActivityForResult(pick, REQ_SONG)
        }
        v.findViewById<Button>(R.id.defaultSoundButton).setOnClickListener {
            a.songUri = null; a.songName = null
            songButton.text = "♪ Default alarm sound"
        }

        val fade = v.findViewById<Spinner>(R.id.fadeSpinner)
        fade.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, FADE_LABELS)
        fade.setSelection(FADE_VALUES.indexOf(a.fadeSec).coerceAtLeast(0))

        val snooze = v.findViewById<Spinner>(R.id.snoozeSpinner)
        snooze.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            SNOOZE_VALUES.map { "$it minutes" }
        )
        snooze.setSelection(SNOOZE_VALUES.indexOf(a.snoozeMin).coerceAtLeast(0))

        fun collect() {
            a.hour = picker.hour
            a.minute = picker.minute
            a.label = label.text.toString().trim()
            a.days = toggles.filter { it.isChecked }.map { it.tag as Int }.toMutableSet()
            a.fadeSec = FADE_VALUES[fade.selectedItemPosition]
            a.snoozeMin = SNOOZE_VALUES[snooze.selectedItemPosition]
            a.enabled = true
        }

        val builder = AlertDialog.Builder(this)
            .setView(v)
            .setPositiveButton("Save") { _, _ ->
                collect()
                AlarmStore.upsert(this, a)
                Scheduler.schedule(this, a)
                toastWhen(a)
                render()
            }
            .setNegativeButton("Cancel", null)
        if (existing != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                Scheduler.cancel(this, a.id)
                AlarmStore.delete(this, a.id)
                render()
            }
        }
        val dialog = builder.show()

        v.findViewById<Button>(R.id.testButton).setOnClickListener {
            collect()
            AlarmStore.upsert(this, a)
            Scheduler.schedule(this, a)
            dialog.dismiss()
            render()
            startForegroundService(
                Intent(this, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_TEST)
                    .putExtra(Scheduler.EXTRA_ID, a.id)
            )
            startActivity(Intent(this, RingActivity::class.java).putExtra(Scheduler.EXTRA_ID, a.id))
        }
    }

    @Deprecated("Uses the platform picker result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SONG || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            // keep access to the song after the phone restarts
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: Exception) { null }
        onSongPicked?.invoke(uri, name?.substringBeforeLast('.') ?: "Chosen song")
    }
}
