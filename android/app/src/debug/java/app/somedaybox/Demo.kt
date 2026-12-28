package app.somedaybox

import android.content.Intent
import androidx.core.content.edit
import app.somedaybox.core.Item
import app.somedaybox.core.Kind
import app.somedaybox.core.Repeats
import app.somedaybox.core.Step
import app.somedaybox.ui.Look
import app.somedaybox.ui.Page
import java.time.LocalDateTime

/** Sample tasks and shortcuts to each screen, for testing: `adb shell am start … --es page list`. */
internal object Demo {
    fun run(activity: MainActivity, intent: Intent) {
        val store = activity.someday.store
        val recorder = activity.someday.recorder
        if (intent.hasExtra("fill")) {
            val now = LocalDateTime.now().withNano(0)
            val day = now.toLocalDate()
            activity.someday.prefs.edit { putBoolean("welcomed", true) }
            activity.page = null
            store.settings {
                it.trash = emptyList(); it.questions = emptyList()
                it.items = listOf(
                    Item("Submit the tax documents to Priya", now, kind = Kind.admin, minutes = 30, due = day.minusDays(1).atStartOfDay(), said = "submit the tax documents to Priya"),
                    Item("Gym", now, kind = Kind.health, minutes = 60, due = day.atTime(23, 30), hasTime = true, repeats = Repeats.weekly),
                    Item("Buy milk and eggs", now, kind = Kind.buy, minutes = 15, due = day.atStartOfDay()),
                    Item("Call the dentist", now, kind = Kind.call, minutes = 15, due = day.plusDays(3).atStartOfDay(), notes = "Ask about the crown"),
                    Item("Renew my passport", now, kind = Kind.admin, minutes = 60, due = day.plusDays(20).atStartOfDay(), steps = listOf(Step("Find the old one", true), Step("Take a photo"), Step("Fill in the form"))),
                    Item("Fix the wobbly desk", now.minusDays(2), kind = Kind.home, minutes = 30),
                    Item("Learn to make fresh pasta", now.minusDays(5), kind = Kind.learn, minutes = 120),
                    Item("Try the bouldering gym with Alex", now.minusDays(9), kind = Kind.goOut, minutes = 120),
                    Item("Water the plants", now, kind = Kind.home, minutes = 5, doneAt = now))
            }
        }
        intent.getStringExtra("look")?.let { activity.choose(Look.valueOf(it)) }
        intent.getStringExtra("say")?.let { recorder.pretend(it, true); if (intent.hasExtra("finish")) recorder.finish() }
        when (intent.getStringExtra("page")) {
            "list" -> activity.page = null
            "settings" -> activity.page = Page.Settings
            "done" -> activity.page = Page.Done
            "now" -> activity.page = Page.WhatNow
            "item" -> activity.page = store.box.items.firstOrNull { it.steps.isNotEmpty() }?.let { Page.One(it.id) }
            "welcome" -> activity.page = Page.Welcome
        }
    }
}
