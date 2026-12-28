package lamp.app

import org.junit.Assert.*
import org.junit.Test

class TimerWordingTest {
    @Test fun confirmedPowerPredictsTheDirectionButUnknownDoesNot() {
        val off = TimerWording.forPower(false)
        val on = TimerWording.forPower(true)
        val unknown = TimerWording.forPower(null)
        assertEquals("Таймер включения", off.title)
        assertEquals("Включить через 10 мин", "${off.action} через 10 мин")
        assertEquals("Таймер выключения", on.title)
        assertEquals("Выключить через 10 мин", "${on.action} через 10 мин")
        assertEquals("Таймер питания", unknown.title)
        assertEquals("Переключить", unknown.action)
    }
}
