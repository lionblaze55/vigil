/*
 * Settings rows that read and save a setting by themselves, so SettingsScreen only has to say
 * which setting and what to call it. How the rows look is in Components.kt.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import io.github.lionblaze55.vigil.data.Setting

/** A switch for an on/off setting. */
@Composable
fun SwitchRow(title: String, summary: String?, setting: Setting<Boolean>) {
    val value by setting.asState()
    SwitchRow(title, summary, value, setting::set)
}

/** A slider for a whole number. [format] turns the value into the text shown, like "60 min". */
@Composable
fun SliderRow(title: String, summary: String?, setting: Setting<Int>, range: IntRange, step: Int = 1, format: (Int) -> String = { "$it" }) {
    val value by setting.asState()
    SliderRow(title, summary, value, range, step, format, setting::set)
}

/** A menu of [options]. The current one is shown under the title, unless there's a [summary]. */
@Composable
fun <T : Any> ChoiceRow(title: String, summary: String?, setting: Setting<T>, options: List<T>, label: (T) -> String) {
    val value by setting.asState()
    ChoiceRow(title, summary, value, options, label, setting::set)
}
