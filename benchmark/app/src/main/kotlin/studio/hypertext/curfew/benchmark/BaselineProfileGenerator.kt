package studio.hypertext.curfew.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Records the code Curfew's most common launches run, which the release then compiles at install. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** The launch a person repeats every day, and the only one that orders the release's code for startup. */
    @Test
    fun openTheAlarm() =
        rule.collect(packageName = CURFEW, includeInStartupProfile = true) {
            finishSetup()
            openAlarm()
        }

    /** Every primary screen. */
    @Test
    fun browseCurfew() =
        rule.collect(packageName = CURFEW) {
            finishSetup()
            openAlarm()
            browse()
        }

    /** The first launch after an install, before Android has compiled anything else. */
    @Test
    fun welcome() =
        rule.collect(packageName = CURFEW) {
            forgetSetup()
            open(By.text("Get started"))
        }
}
