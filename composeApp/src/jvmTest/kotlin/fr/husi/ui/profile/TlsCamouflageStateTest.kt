package fr.husi.ui.profile

import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.platform.PlatformInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TlsCamouflageStateTest {
    @Test
    fun `fragmentation clears Android spoofing and resets only the Linux method`() {
        val state = TlsCamouflageState(
            spoof = "spoof.example",
            spoofMethod = "wrong-ttl",
            spoofTTL = 7,
        )
        val android = state.withFragment("segment", isAndroid = true, isLinux = false)
        assertEquals("", android.spoof)
        assertEquals(0, android.spoofTTL)
        val linux = state.withFragment("segment", isAndroid = false, isLinux = true)
        assertEquals(state.spoof, linux.spoof)
        assertEquals("", linux.spoofMethod)
        assertEquals(0, linux.spoofTTL)
    }

    @Test
    fun `wrong-ttl clears both fragment settings while imported conflicts remain editable`() {
        val state = TlsCamouflageState(
            fragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT,
            fragmentFallbackDelay = "1s",
            spoof = "spoof.example",
        )
        val android = state.withSpoof(isAndroid = true, isLinux = false)
        val linux = state.withSpoof(
            method = "wrong-ttl",
            isAndroid = false,
            isLinux = true,
        )
        for (updated in listOf(android, linux)) {
            assertEquals("", updated.fragment)
            assertEquals("", updated.fragmentFallbackDelay)
        }
        val imported = state.copy(spoofMethod = "wrong-ttl")
        assertTrue(imported.fragmentEnabled)
        assertTrue(imported.spoofEnabled)
        if (PlatformInfo.isLinux) {
            assertFalse(linux.fragmentEnabled)
        }
    }
}
