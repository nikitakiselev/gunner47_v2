package lamp.app

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Narrow wiring sentinels, not a replacement for an OFF -> ON AVD screen test. */
class TimerScreenRegressionTest {
    private fun timerSection(): String {
        val source = listOf("src/main", "app/src/main", "android-app/app/src/main")
            .map { File(it, "kotlin/lamp/app/MoreScreen.kt") }.first { it.isFile }.readText()
        val start = source.indexOf("fun TimerSettings(")
        assertTrue("Cannot locate shipped timer settings", start >= 0)
        return source.substring(start).substringBefore("\n}")
    }

    @Test fun timerTitleIsNotUnconditionallyOffWhenFirmwareCanSwitchOn() {
        val section = timerSection()
        assertFalse("An OFF lamp is offered the same literal shutdown timer as an ON lamp",
            Regex("""(?m)^\s*SectionTitle\(\s*"Таймер выключения"\s*\)\s*$""").containsMatchIn(section))
    }

    @Test fun timerPresetPresentationIsNotJustAnUnqualifiedDuration() {
        val section = timerSection()
        val usesBareDuration = Regex("""(?s)moreTimers\.forEach\s*\{\s*\(\s*(\w+)\s*,[^)]*\)\s*->\s*PillButton\(\s*\1\s*,""")
        assertFalse("10 мин alone does not tell the user that an OFF lamp will turn ON",
            usesBareDuration.containsMatchIn(section))
    }
}
