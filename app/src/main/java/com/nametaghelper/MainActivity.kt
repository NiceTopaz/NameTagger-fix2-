package com.nametaghelper

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val REQ_PROJECTION = 100
    private val REQ_NOTIF = 101
    private lateinit var status: TextView
    private lateinit var report: TextView
    private lateinit var copyBtn: Button
    private var reportText = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p0 = getSharedPreferences("nametag", MODE_PRIVATE)
        if (p0.getBoolean("init", false)) {
            // the phone crashed while loading the model last time: stop using the GPU
            p0.edit().remove("init").putBoolean("gpu", false).putBoolean("gpu_off_note", true).commit()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            gravity = Gravity.TOP
        }
        root.addView(TextView(this).apply {
            text = "Name Tag Helper"
            textSize = 26f
            setTextColor(Color.BLACK)
        })
        root.addView(TextView(this).apply {
            text = "\nDraws a red box around player name tags so they are easier to see.\n\n" +
                "1. Tap Start and allow the permissions.\n" +
                "2. Open your game.\n" +
                "3. To stop, pull down the notification shade and tap Stop."
            textSize = 16f
            setTextColor(Color.DKGRAY)
        })
        status = TextView(this).apply {
            textSize = 15f
            setPadding(0, pad, 0, pad)
        }
        root.addView(status)
        report = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(160, 0, 0))
            setTextIsSelectable(true)
        }
        root.addView(report)
        copyBtn = Button(this).apply {
            text = "Copy problem report (then send it to Claude)"
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("report", reportText))
                Toast.makeText(this@MainActivity, "Copied. Paste it in the chat.", Toast.LENGTH_LONG).show()
            }
        }
        root.addView(copyBtn)
        val prefs = getSharedPreferences("nametag", MODE_PRIVATE)
        root.addView(android.widget.CheckBox(this).apply {
            text = "Use the phone's GPU (faster). Turn off if tags are missed."
            isChecked = prefs.getBoolean("gpu", true)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean("gpu", c).apply() }
        })
        root.addView(android.widget.CheckBox(this).apply {
            text = "Debug: show what the model sees (yellow) and confidence numbers"
            isChecked = prefs.getBoolean("debug", false)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean("debug", c).apply() }
        })
        root.addView(Button(this).apply {
            text = "Start"
            setOnClickListener { onStartClicked() }
        })
        root.addView(Button(this).apply {
            text = "Stop"
            setOnClickListener {
                startService(Intent(this@MainActivity, CaptureService::class.java).setAction(CaptureService.ACTION_STOP))
            }
        })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    override fun onResume() {
        super.onResume()
        val hasModel = try {
            assets.open("nametag.tflite").close()
            true
        } catch (e: Exception) {
            false
        }
        status.text = when {
            !hasModel -> "Model file missing: put nametag.tflite in app/src/main/assets and rebuild."
            CaptureService.running -> "Running."
            else -> "Ready."
        }
        status.setTextColor(if (hasModel) Color.rgb(0, 120, 0) else Color.RED)

        val p = getSharedPreferences("nametag", MODE_PRIVATE)
        val sb = StringBuilder()
        if (p.getBoolean("gpu_off_note", false)) {
            sb.append("The phone crashed while loading the model on its GPU, so the GPU was switched off. The app will use the CPU now.\n\n")
        }
        if (p.getBoolean("running", false) && !CaptureService.running) {
            sb.append("The last run ended without being stopped (the app crashed or the phone closed it).\n\n")
        }
        val crash = CrashLog.crash(this)
        if (crash != null) sb.append("CRASH:\n").append(crash).append("\n\n")
        val soft = CrashLog.soft(this)
        if (soft != null) sb.append("ERROR (app kept running):\n").append(soft).append("\n")
        reportText = "Redmi/Android " + Build.VERSION.SDK_INT + " " + Build.MODEL + "\n" + sb.toString()
        report.text = if (sb.isEmpty()) "" else sb.toString().take(1400)
        copyBtn.visibility = if (sb.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
    }

    private fun onStartClicked() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow \"Display over other apps\", then come back and tap Start.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                val i = Intent(this, CaptureService::class.java)
                    .putExtra(CaptureService.EXTRA_CODE, resultCode)
                    .putExtra(CaptureService.EXTRA_DATA, data)
                startForegroundService(i)
                Toast.makeText(this, "Started. Open your game now.", Toast.LENGTH_LONG).show()
                moveTaskToBack(true)
            } else {
                Toast.makeText(this, "Screen capture was not allowed.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
