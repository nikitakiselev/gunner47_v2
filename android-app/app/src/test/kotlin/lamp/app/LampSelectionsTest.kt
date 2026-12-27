package lamp.app

import lamp.core.protocol.Protocol
import org.junit.Assert.*
import org.junit.Test

class LampSelectionsTest {
    private fun flags(vararg ids: Int) = List(Protocol.EFFECT_COUNT) { it in ids }

    @Test fun explicitFreshReadReplacesStaleFlagsWithoutMerging() {
        val before = FavoriteChoice(setOf(1)).toggle(3)
        val after = before.observed(flags(2),replace=true)
        assertEquals(setOf(2),after.selected)
        assertEquals(setOf(2),after.observed(flags(2)).selected)
    }
    @Test fun removingLastStarStaysEmptyAcrossCachedUpdates() {
        val pending = FavoriteChoice(setOf(4)).toggle(4)
        assertEquals(emptySet<Int>(),pending.observed(flags(4)).selected)
        assertEquals(setOf(5),pending.observed(flags(4,5)).selected)
    }
    @Test fun intervalOnlyUpdatesPreserveAllFreshFlagsIncludingPreviouslyUnknown() {
        assertEquals(setOf(7,86), FavoriteChoice(setOf(4)).observed(flags(7,86)).selected)
        assertEquals(setOf(5,7,86), FavoriteChoice().toggle(5).observed(flags(7,86)).selected)
    }
    @Test fun manualAddressesValidateOctetsAndOptionalPort() {
        assertEquals(LampEndpoint("10.0.2.2",8899), LampEndpoint.parse(" 10.0.2.2:8899 "))
        assertEquals(LampEndpoint("192.168.1.55",8888), LampEndpoint.parse("192.168.1.55"))
        for (bad in listOf("256.0.0.1","1.01.2.3","host","1.2.3.4:0","1.2.3.4:65536","1.2.3.4:+88","1.2.3.4:")) {
            assertNull(bad, LampEndpoint.parse(bad))
        }
    }
}
