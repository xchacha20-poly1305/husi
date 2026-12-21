package fr.husi.vpn

import kotlin.test.Test
import kotlin.test.assertEquals

class VpnBrowserRequestStateTest {

    @Test
    fun `callback request builds URL-only result`() {
        val request = VpnBrowserRequestState(
            url = "https://login.example.com",
            storageId = "test",
            mode = VpnBrowserMode.Callback(listOf("http://127.0.0.1:")),
        )

        assertEquals(VpnBrowserMode.Callback(listOf("http://127.0.0.1:")), request.validatedMode)
        assertEquals(
            VpnBrowserResultState("http://127.0.0.1:1234/callback", emptyMap(), emptyMap()),
            request.buildResult(
                finalUrl = "http://127.0.0.1:1234/callback",
                cookies = mapOf("ignored" to "value"),
                headers = mapOf("ignored" to "value"),
            ),
        )
    }

    @Test
    fun `early cookie builds empty URL single-cookie result`() {
        val request = VpnBrowserRequestState(
            url = "https://login.example.com",
            mode = VpnBrowserMode.Cookie(
                finalUrl = "https://vpn.example.com/final",
                names = listOf("webvpn"),
                earlyNames = listOf("sso-error"),
            ),
        )

        assertEquals(
            VpnBrowserMode.Cookie(
                finalUrl = "https://vpn.example.com/final",
                names = listOf("webvpn"),
                earlyNames = listOf("sso-error"),
            ),
            request.validatedMode,
        )
        assertEquals(
            VpnBrowserResultState("", mapOf("sso-error" to "denied"), emptyMap()),
            request.buildResult(
                finalUrl = "https://vpn.example.com/final",
                cookies = mapOf("webvpn" to "token", "sso-error" to "denied"),
                headers = emptyMap(),
            ),
        )
    }

    @Test
    fun `final cookie result excludes early cookies`() {
        val request = VpnBrowserRequestState(
            url = "https://login.example.com",
            mode = VpnBrowserMode.Cookie(
                finalUrl = "https://vpn.example.com/final",
                names = listOf("webvpn"),
                earlyNames = listOf("sso-error"),
            ),
        )

        assertEquals(
            VpnBrowserResultState(
                "https://vpn.example.com/final",
                mapOf("webvpn" to "token"),
                emptyMap(),
            ),
            request.buildResult(
                finalUrl = "https://vpn.example.com/final",
                cookies = mapOf("webvpn" to "token", "sso-error" to ""),
                headers = emptyMap(),
            ),
        )
    }

    @Test
    fun `header request selects header mode with required and alternatives`() {
        val mode = VpnBrowserMode.Header(
            required = listOf("saml-username"),
            alternatives = listOf("prelogin-cookie", "portal-userauthcookie"),
        )
        val request = VpnBrowserRequestState(
            url = "https://login.example.com",
            mode = mode,
        )
        assertEquals(mode, request.validatedMode)
        assertEquals(
            VpnBrowserResultState("", emptyMap(), mapOf("saml-username" to "alice")),
            request.buildResult("", emptyMap(), mapOf("saml-username" to "alice")),
        )
    }

    @Test
    fun `cookie request without final URL is valid for F5 SAML`() {
        val mode = VpnBrowserMode.Cookie(
            finalUrl = "",
            names = listOf("MRHSession"),
        )
        val request = VpnBrowserRequestState(
            url = "https://vpn.example.com",
            mode = mode,
        )

        assertEquals(mode, request.validatedMode)
        assertEquals(
            VpnBrowserResultState("", mapOf("MRHSession" to "session-token"), emptyMap()),
            request.buildResult("", mapOf("MRHSession" to "session-token"), emptyMap()),
        )
    }

    @Test
    fun `a request the core would reject is invalid`() {
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "https://login.example.com",
                mode = VpnBrowserMode.Invalid,
            ).validatedMode,
            "no completion mode at all",
        )
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "",
                mode = VpnBrowserMode.Callback(listOf("http://127.0.0.1:")),
            ).validatedMode,
            "a request without its login URL",
        )
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "https://login.example.com",
                mode = VpnBrowserMode.Callback(emptyList()),
            ).validatedMode,
            "empty callback prefixes",
        )
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "https://login.example.com",
                mode = VpnBrowserMode.Callback(listOf("http://127.0.0.1:", "http://127.0.0.1:")),
            ).validatedMode,
            "a duplicate callback prefix",
        )
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "https://login.example.com",
                mode = VpnBrowserMode.Cookie(
                    finalUrl = "https://vpn.example.com/final",
                    names = listOf("webvpn"),
                    earlyNames = listOf("webvpn"),
                ),
            ).validatedMode,
            "an early cookie repeated in the final cookie names",
        )
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "https://login.example.com",
                mode = VpnBrowserMode.Header(required = emptyList(), alternatives = emptyList()),
            ).validatedMode,
            "empty header names",
        )
        assertEquals(
            VpnBrowserMode.Invalid,
            VpnBrowserRequestState(
                url = "https://login.example.com",
                mode = VpnBrowserMode.Header(required = listOf("X-Auth"), alternatives = listOf("x-auth")),
            ).validatedMode,
            "a duplicate header name, which HTTP compares case-insensitively",
        )
    }
}
