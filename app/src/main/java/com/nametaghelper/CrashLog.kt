package com.nametaghelper

import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

/** Saves the reason for a crash so the app can show it next time (so it can be sent to the developer). */
object CrashLog {
    private const val PREF = "nametag"

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                app.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                    .putString("crash", "Thread: " + t.name + "\n" + sw.toString().take(3500))
                    .commit()
            } catch (x: Throwable) {
            }
            old?.uncaughtException(t, e)
        }
    }

    /** An error the app survived (it kept running). Only the first one is kept. */
    fun soft(ctx: Context, e: Throwable) {
        try {
            val p = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            if (p.getString("soft", null) != null) return
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            p.edit().putString("soft", sw.toString().take(3000)).apply()
        } catch (x: Throwable) {
        }
    }

    fun crash(ctx: Context): String? = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("crash", null)
    fun soft(ctx: Context): String? = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("soft", null)

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove("crash").remove("soft").apply()
    }
}
