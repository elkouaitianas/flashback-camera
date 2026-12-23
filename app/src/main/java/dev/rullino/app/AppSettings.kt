package dev.rullino.app

import android.content.Context
import dev.rullino.roll.LabDuration
import dev.rullino.roll.RollRules
import dev.rullino.roll.RollStyle

/**
 * Provisional settings for P4.4a (the real settings screen and first-launch choice come in
 * P4.4b). Stored in the app's private preferences.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("prototype", Context.MODE_PRIVATE)

    var style: RollStyle
        get() = runCatching { RollStyle.valueOf(prefs.getString(KEY_STYLE, null) ?: "") }.getOrDefault(RollStyle.DISPOSABLE)
        set(v) = prefs.edit().putString(KEY_STYLE, v.name).apply()

    /** F-005: default 1 hour. */
    var labDuration: LabDuration
        get() = runCatching { LabDuration.valueOf(prefs.getString(KEY_LAB, null) ?: "") }.getOrDefault(LabDuration.ONE_HOUR)
        set(v) = prefs.edit().putString(KEY_LAB, v.name).apply()

    /** Prototype: 3-exposure rolls to test the lab quickly. */
    var testRoll: Boolean
        get() = prefs.getBoolean(KEY_TEST_ROLL, false)
        set(v) = prefs.edit().putBoolean(KEY_TEST_ROLL, v).apply()

    /** M-F011.3: date stamp on the photos, for every film (default off). */
    var dateStamp: Boolean
        get() = prefs.getBoolean(KEY_DATE_STAMP, false)
        set(v) = prefs.edit().putBoolean(KEY_DATE_STAMP, v).apply()

    /** M-F011.3, A/B test: ask the phone for minimal sharpening and noise reduction. */
    var reducedProcessing: Boolean
        get() = prefs.getBoolean(KEY_REDUCED_PROCESSING, false)
        set(v) = prefs.edit().putBoolean(KEY_REDUCED_PROCESSING, v).apply()

    val capacity: Int get() = if (testRoll) RollRules.TEST_CAPACITY else RollRules.CAPACITY

    private companion object {
        const val KEY_STYLE = "style"
        const val KEY_LAB = "lab"
        const val KEY_TEST_ROLL = "test_roll"
        const val KEY_DATE_STAMP = "date_stamp"
        const val KEY_REDUCED_PROCESSING = "reduced_processing"
    }
}
