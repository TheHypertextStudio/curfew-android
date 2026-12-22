package studio.hypertext.curfew.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/** The application ID of every release build, including the ones profiles are recorded from. */
const val CURFEW = "studio.hypertext.curfew"

private const val WAIT_MILLIS = 20_000L

/** Returns Curfew to how it is right after an install. */
fun MacrobenchmarkScope.forgetSetup() {
    val answer = device.executeShellCommand("pm clear $CURFEW")
    check("Success" in answer) { "Android did not clear Curfew: $answer" }
}

/** Finishes setup with a made-up alarm, through the receiver in the app's `src/profiling`. */
fun MacrobenchmarkScope.finishSetup() {
    val answer =
        device.executeShellCommand(
            "am broadcast --include-stopped-packages -a studio.hypertext.curfew.profiling.PREPARE " +
                "-n $CURFEW/studio.hypertext.curfew.profiling.ProfilingSetupReceiver",
        )
    check("result=1" in answer) { "Curfew did not finish its profiling setup: $answer" }
    killProcess()
}

/** Opens Curfew from the launcher on the first screen that shows [ready]. */
fun MacrobenchmarkScope.open(ready: BySelector) {
    pressHome()
    startActivityAndWait()
    find(ready)
}

/** Opens Curfew on the saved alarm. */
fun MacrobenchmarkScope.openAlarm() = open(By.desc("Checkpoints"))

/** Opens each primary screen from the top bar, which phones show instead of a navigation bar. */
fun MacrobenchmarkScope.browse() {
    val alarm = By.desc("Checkpoints")
    val settings = By.text("Alarm setup")
    go(By.desc("Checkpoints"), from = alarm)
    back(to = alarm)
    go(By.desc("Settings"), from = alarm)
    go(By.text("Bedtime & focus"), from = settings)
    back(to = settings)
    back(to = alarm)
}

/** Opens a screen and waits until it has replaced the one that shows [from], because Back is ignored before that. */
private fun MacrobenchmarkScope.go(
    control: BySelector,
    from: BySelector,
) {
    find(from)
    find(control).click()
    check(device.wait(Until.gone(from), WAIT_MILLIS)) { "Opening $control never replaced the screen with $from" }
}

private fun MacrobenchmarkScope.back(to: BySelector) {
    device.waitForIdle()
    device.pressBack()
    find(to)
    device.waitForIdle()
}

private fun MacrobenchmarkScope.find(selector: BySelector): UiObject2 =
    checkNotNull(device.wait(Until.findObject(selector), WAIT_MILLIS)) {
        val shown = device.findObjects(By.pkg(CURFEW)).mapNotNull { it.text ?: it.contentDescription }.distinct()
        "Curfew never showed $selector. On screen: $shown"
    }
