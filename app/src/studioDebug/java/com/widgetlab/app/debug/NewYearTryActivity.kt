package com.widgetlab.app.debug

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import com.widgetlab.app.ui.HourSky
import com.widgetlab.app.ui.MainActivity
import com.widgetlab.app.ui.NewYearDay
import com.widgetlab.app.ui.NewYearSky
import com.widgetlab.app.ui.SkyFrame
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * WidgetLab as if it were another day and hour: `--es at 2030-01-01T21:30`. With `--ez sheet true` it
 * draws the New Year's show instead, a row for each of several hours, to new_year.png in the app's cache.
 */
class NewYearTryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val at = LocalDateTime.parse(intent.getStringExtra("at") ?: "2027-01-01T12:00")
        if (intent.getBooleanExtra("sheet", false)) sheet(at.toLocalDate())
        NewYearDay.pretend = at
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun sheet(day: LocalDate) {
        val hours = listOf("00:20", "05:30", "08:00", "12:30", "15:30", "18:30", "23:30").map { LocalTime.parse(it) }
        val times = listOf(2.5f, 4.42f, 5.5f, 5.9f, 6.3f, 6.8f, 7.3f, 7.8f, 8.3f, 9.3f)
        val sheet = Bitmap.createBitmap(times.size * 200, hours.size * 150, Bitmap.Config.ARGB_8888)
        val sky = NewYearSky(day, "Happy\nNew Year")
        hours.forEachIndexed { row, hour ->
            times.forEachIndexed { col, t ->
                val one = Bitmap.createBitmap(195, 145, Bitmap.Config.ARGB_8888)
                sky.draw(Canvas(one), 0.5f, 390f, 290f, 0f, HourSky.by(hour).let { if (t < SkyFrame.closes(it)) SkyFrame.at(t, it) else SkyFrame.of(it) })
                Canvas(sheet).drawBitmap(one, col * 200f, row * 150f, null)
            }
        }
        File(cacheDir, "new_year.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
