package lamp.core

import lamp.core.emulator.Defaults
import lamp.core.emulator.LampStateMachine
import lamp.core.protocol.ColorOrder
import lamp.core.protocol.CommandGuard
import lamp.core.protocol.Commands
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.ForbiddenCommandException
import lamp.core.protocol.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test fun parsesCurrentWithTailAndUnknownFields() {
        val c = Protocol.parseCurrent("CURR 42 22 225 1 1 1 0 1 1 07:25:03 extra tail 99")
        assertNotNull(c)
        assertEquals(42, c!!.effectId)
        assertEquals(22, c.brightness)
        assertEquals(225, c.speed)
        assertEquals(1, c.scale)
        assertTrue(c.on)
        assertEquals(1, c.wifiMode)
        assertFalse(c.ntp)
        assertTrue(c.timerRunning)
        assertTrue(c.buttonEnabled)
        assertEquals("07:25:03", c.time)
    }

    @Test fun parsesCurrentWithoutTimeAndWithBlankLines() {
        val c = Protocol.parseCurrent("\n  CURR 7 9 13 60 0 0 0 0 1  ")
        assertNotNull(c)
        assertEquals(7, c!!.effectId)
        assertFalse(c.on)
        assertNull(c.time)
    }

    @Test fun rejectsGarbageCurrent() {
        assertNull(Protocol.parseCurrent(""))
        assertNull(Protocol.parseCurrent("CURR"))
        assertNull(Protocol.parseCurrent("CURR abc 1 2 3 4"))
        assertNull(Protocol.parseCurrent("ALMS 0"))
    }

    @Test fun parsesAlarms() {
        val a = Protocol.parseAlarms("ALMS 1 0 1 0 0 1 0 420 0 360 0 0 450 0 5")
        assertNotNull(a)
        assertEquals(7, a!!.alarms.size)
        assertTrue(a.alarms[0].on)
        assertEquals(420, a.alarms[0].minutes)
        assertTrue(a.alarms[2].on)
        assertEquals(360, a.alarms[2].minutes)
        assertEquals(5, a.dawnOption)
    }

    @Test fun parsesTimerAndFavorites() {
        val t = Protocol.parseTimer("TMR 1 3 599")
        assertEquals(true, t!!.running)
        assertEquals(3, t.option)
        assertEquals(599, t.secondsLeft)

        val flags = (0 until 87).map { it % 3 == 0 }
        val favText = "FAV 1 300 15 0 " + flags.joinToString(" ") { if (it) "1" else "0" }
        val f = Protocol.parseFavorites(favText)
        assertNotNull(f)
        assertEquals(1, if (f!!.running) 1 else 0)
        assertEquals(300, f.intervalSec)
        assertEquals(15, f.dispersionSec)
        assertEquals(flags, f.flags)
        assertNull(Protocol.parseFavorites("FAV 1 300 15 0 1 0 1"))
    }

    @Test fun rejectsTruncatedAndNonNumericPositionalFields() {
        // Truncated CURR must not become an all-zero state.
        assertNull(Protocol.parseCurrent("CURR 3"))
        assertNull(Protocol.parseCurrent("CURR 3 10 20"))
        assertNull(Protocol.parseCurrent("CURR 999 10 20 30 1"))
        // A non-numeric token must not shift the following fields left.
        assertNull(Protocol.parseAlarms("ALMS 1 0 1 0 0 1 0 420 0 360 0 0 450 0 x"))
        assertNull(Protocol.parseAlarms("ALMS 1 0 1 0 0 1 0 420 0 360 0 0 450"))
        assertNull(Protocol.parseTimer("TMR 1 x 599"))
        assertNull(Protocol.parseTimer("TMR 1 3"))
        val flags = (0 until 87).joinToString(" ") { "1" }
        assertNull(Protocol.parseFavorites("FAV 1 x 15 0 $flags"))
        assertNull(Protocol.parseFavorites("FAV 1 300 15 0 " + (0 until 86).joinToString(" ") { "1" }))
        // Valid line with trailing extra tokens still parses.
        assertEquals(599, Protocol.parseTimer("TMR 1 3 599 42")!!.secondsLeft)
    }

    @Test fun parsesSetsLinesAndBlocks() {
        val block = (0 until 87).joinToString("\n") { "$it;${it % 50 + 1};${200 - it};${it % 100}" }
        val map = Protocol.parseSetsBlock(block)
        assertEquals(87, map.size)
        assertEquals(1, map[0]!!.brightness)
        assertEquals(200, map[0]!!.speed)
        assertEquals(86, map[86]!!.scale)
        // broken / empty lines are tolerated
        assertTrue(Protocol.parseSetsBlock("\n\nfoo;bar\n").isEmpty())
    }

    @Test fun parsesDiscoverWithAndWithoutName() {
        val d = Protocol.parseDiscover("IP 192.168.1.42:8888")
        assertEquals("192.168.1.42", d!!.ip)
        assertEquals(8888, d.port)
        assertNull(d.name)
        val d2 = Protocol.parseDiscover("IP 192.168.4.1:8888:GyverLamp")
        assertEquals("GyverLamp", d2!!.name)
        assertNull(Protocol.parseDiscover("hello"))
    }

    @Test fun commandBuildersMatchFirmwareFormat() {
        assertEquals("GET 1700000000", Commands.get(1700000000))
        assertEquals("EFF12", Commands.effect(12))
        assertEquals("BRI100", Commands.brightness(100))
        assertEquals("BRI1", Commands.brightness(0))
        assertEquals("BRI255", Commands.brightness(999))
        assertEquals("SPD100", Commands.speed(100))
        assertEquals("SCA50", Commands.scale(50))
        assertEquals("RND_0", Commands.resetToDefaults())
        assertEquals("ALM_SET3 420", Commands.alarmSet(3, 420))
        assertEquals("ALM_SET3 ON", Commands.alarmOn(3))
        assertEquals("ALM_SET3 OFF", Commands.alarmOff(3))
        assertEquals("DAWN9", Commands.dawn(9))
        assertEquals("TMR_SET 1 3 600", Commands.timerSet(600))
        assertEquals("TMR_SET 0 1 0", Commands.timerOff())
        assertEquals("BTN ON", Commands.button(true))
        assertEquals("DRAWON", Commands.drawOn())
        assertEquals("DRAWOFF", Commands.drawOff())
        assertEquals("CLR", Commands.clearCanvas())
        assertEquals("DRW;0;15", Commands.pixel(0, 15))
    }

    @Test fun colorOrderMatchesFirmwareAndLegacy() {
        // default firmware: COL;R;B;G -> pure green is COL;0;0;255, pure blue COL;0;255;0
        assertEquals("COL;0;0;255", Commands.color(0, 255, 0, ColorOrder.RBG))
        assertEquals("COL;0;255;0", Commands.color(0, 0, 255, ColorOrder.RBG))
        assertEquals("COL;255;0;255", Commands.color(255, 255, 0, ColorOrder.RBG))
        // legacy build: RGB
        assertEquals("COL;0;255;0", Commands.color(0, 255, 0, ColorOrder.RGB))
    }

    @Test fun emulatorDecodesColorLikeDefaultFirmware() {
        val m = LampStateMachine()
        m.handle("COL;0;0;255", 0) // R=0, B=0, G=255
        assertEquals(0, m.drawingR)
        assertEquals(255, m.drawingG)
        assertEquals(0, m.drawingB)
        m.handle("DRW;3;4", 0)
        assertEquals(255, m.canvas[4][3][1])
    }

    @Test fun forbiddenCommandsAndServiceTextsAreBlocked() {
        assertTrue(CommandGuard.isForbiddenCommand("LIST3"))
        assertTrue(CommandGuard.isForbiddenCommand("GBR100"))
        assertFalse(CommandGuard.isForbiddenCommand("LIST2"))
        assertFalse(CommandGuard.isForbiddenCommand("SETS2"))
        for (prefix in listOf("time=07:25 4", "alarm3=on", "dawn=30", "timer=off", "random=on", "reset=wifi", "esp_mode=0", "Alarm4=07:00")) {
            assertNotNull("must block $prefix", CommandGuard.textBlockReason(prefix))
            try {
                Commands.text(prefix)
                throw AssertionError("expected ForbiddenCommandException for $prefix")
            } catch (_: ForbiddenCommandException) {
            }
        }
        assertEquals("TXT-Привет", Commands.text("Привет"))
        assertNull(CommandGuard.textBlockReason("Привет, время=ночь"))
    }

    @Test fun favoritesSetFormatIsParsedByFirmwareTokenLayout() {
        val flags = (0 until 87).map { it < 3 }
        val cmd = Commands.favoritesSet(FavoritesState(true, 300, 10, false, flags))
        assertTrue(cmd.startsWith("FAV_SET 1 300 10 0 1 1 1 0"))
        assertTrue(cmd.toByteArray().size <= Protocol.MAX_PACKET_BYTES)
        val m = LampStateMachine()
        val reply = m.handle(cmd, 0)!!
        val parsed = Protocol.parseFavorites(reply)!!
        assertEquals(flags, parsed.flags)
        assertEquals(300, parsed.intervalSec)
        assertEquals(10, parsed.dispersionSec)
        assertTrue(parsed.running)
    }

    @Test fun emulatorDefaultsMatchRegistry() {
        assertEquals(87, Defaults.EFFECTS.size)
        val m = LampStateMachine()
        m.handle("GET 0", 0)
        for (i in 0 until 87) {
            val reply = m.handle("EFF$i", 0)!!
            val c = Protocol.parseCurrent(reply)!!
            assertEquals(i, c.effectId)
            assertEquals(Defaults.EFFECTS[i].brightness, c.brightness)
            assertEquals(Defaults.EFFECTS[i].speed, c.speed)
            assertEquals(Defaults.EFFECTS[i].scale, c.scale)
        }
    }

    @Test fun emulatorList3ResetsAndGbrOverwrites() {
        val m = LampStateMachine()
        m.handle("EFF42", 0)
        m.handle("BRI200", 0)
        m.handle("SPD100", 0)
        m.handle("LIST3", 0)
        val after = Protocol.parseCurrent(m.handle("GET 0", 0)!!)!!
        assertEquals(Defaults.EFFECTS[42], lamp.core.protocol.EffectSetting(after.brightness, after.speed, after.scale))
        m.handle("GBR77", 0)
        assertEquals(77, m.modes[0].brightness)
        assertEquals(77, m.modes[86].brightness)
    }
}
