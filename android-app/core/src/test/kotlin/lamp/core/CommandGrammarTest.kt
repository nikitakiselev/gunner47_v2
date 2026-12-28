package lamp.core

import lamp.core.protocol.CommandGuard
import lamp.core.protocol.Commands
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.Protocol
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandGrammarTest {
    @Test fun numericFieldsRejectAliasesOverflowAndExtraFields() {
        val rejected = listOf(
            "GET 0\n", "GET  1", "GET +1", "GET 9223372036854775808", " EFF2", "EFF02",
            "EFF87", "BRI0", "SPD256", "SCA-1", "DAWN0", "ALM_SET8 ON", "ALM_SET1 1440",
            "ALM_SET1 on", "TMR_SET 1 10 3", "TMR_SET 1 3 2147483648", "TMR_SET 0 1 9",
            "COL;0;0;255;", "COL;0;а;5", "DRW;16;0", "DRW;1;٢", "CLR\u0000", "DISCOVER ",
        )
        rejected.forEach { assertNotNull(it, CommandGuard.checkPacket(it)) }
        listOf(Commands.get(Long.MAX_VALUE), Commands.timerSet(Int.MAX_VALUE, 9),
            Commands.effect(Protocol.EFFECT_COUNT - 1), Commands.alarmSet(1, 0))
            .forEach { assertNull(it, CommandGuard.checkPacket(it)) }
    }

    @Test fun favoritesRequiresExactFlagCountAndFlagDomain() {
        val valid = Commands.favoritesSet(FavoritesState(false, 65535, 0, true, List(Protocol.EFFECT_COUNT) { true }))
        assertNull(CommandGuard.checkPacket(valid))
        listOf(valid.dropLast(2), "$valid 1", valid.dropLast(1) + "2",
            valid.replace("65535", "65536"), valid + "\n").forEach {
            assertNotNull(it, CommandGuard.checkPacket(it))
        }
    }

    @Test fun drawingAuthorityIsNarrowerThanQueueAuthority() {
        listOf("DRAWON", "DRAWOFF", "CLR", "COL;0;255;1", "DRW;0;15").forEach {
            assertTrue(it, CommandGuard.isDrawingCommand(it))
        }
        listOf("P_ON", "SETS2", "RND_1", "BRI1", "TMR_GET", "CLR ", "COL;-1;2;3", "DRW;0;15\n")
            .forEach { assertFalse(it, CommandGuard.isDrawingCommand(it)) }
    }
}
