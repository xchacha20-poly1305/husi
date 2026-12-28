package fr.husi.vpn

import fr.husi.proto.daemon.VPNAuthChallenge
import fr.husi.proto.daemon.VPNAuthForm
import fr.husi.proto.daemon.VPNAuthFormChoice
import fr.husi.proto.daemon.VPNAuthFormField
import fr.husi.proto.daemon.VPNAuthLinks
import fr.husi.proto.daemon.VPNAuthURL
import fr.husi.proto.daemon.VPNBrowserCallback
import fr.husi.proto.daemon.VPNBrowserCookie
import fr.husi.proto.daemon.VPNBrowserHeader
import fr.husi.proto.daemon.VPNBrowserRequest
import fr.husi.proto.daemon.VPNEndpointStatus
import fr.husi.proto.daemon.VPNStatusUpdate
import fr.husi.proto.daemon.VPNTunnelInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VpnStatusTest {
    @Test
    @Suppress("DEPRECATION")
    fun `legacy openURL is used only without structured links`() {
        val legacy = VPNAuthChallenge(openURL = "https://legacy")
        assertEquals(listOf(VpnAuthUrlState("https://legacy")), legacy.toState().links?.urls)
        assertEquals(VpnAuthLinksState(), legacy.copy(links = VPNAuthLinks()).toState().links)
    }

    @Test
    fun `NetBird keeps both links locally and only the device code remotely`() {
        val local = VPNAuthURL(url = "http://localhost/login", local = true)
        val device = VPNAuthURL(url = "https://login", code = "ABCD", deadline = 123)
        val links = VPNAuthLinks(urls = listOf(local, VPNAuthURL(), device))
        val challenge = VPNAuthChallenge(id = "login", links = links)
        val endpoint = VPNEndpointStatus(endpointType = VPN_ENDPOINT_TYPE_NETBIRD, authChallenge = challenge)
        val expected = VpnAuthUrlState(device.url, code = "ABCD", deadline = 123)
        assertEquals(
            listOf(VpnAuthUrlState(local.url, local = true), expected),
            endpoint.toState().authChallenge?.links?.urls,
        )
        val remote = assertNotNull(endpoint.toState(isRemote = true).authChallenge)
        assertEquals(listOf(expected), remote.links?.urls)
        assertFalse(remote.localLoginRequired)
    }

    @Test
    fun `remote local login depends on available alternatives and challenge type`() {
        fun remote(challenge: VPNAuthChallenge, type: String = VPN_ENDPOINT_TYPE_NETBIRD) =
            assertNotNull(VPNEndpointStatus(endpointType = type, authChallenge = challenge)
                .toState(isRemote = true).authChallenge)

        val local = VPNAuthLinks(urls = listOf(VPNAuthURL(url = "http://localhost", local = true)))
        assertTrue(remote(VPNAuthChallenge(links = local), VPN_ENDPOINT_TYPE_OPENVPN).localLoginRequired)
        assertTrue(remote(VPNAuthChallenge(links = VPNAuthLinks())).localLoginRequired)
        assertFalse(remote(VPNAuthChallenge(form = VPNAuthForm())).localLoginRequired)
        assertFalse(remote(VPNAuthChallenge(browser = VPNBrowserRequest())).localLoginRequired)
        val request = remote(VPNAuthChallenge(links = local.copy(canRequestDeviceCode = true)))
        assertEquals(VpnAuthLinksState(canRequestDeviceCode = true), request.links)
        assertFalse(request.localLoginRequired)
    }

    @Test
    fun `form and browser challenges are answerable while links and message are not`() {
        assertTrue(VpnAuthChallengeState(id = "c", form = VpnAuthFormState(emptyList())).answerable)
        assertTrue(
            VpnAuthChallengeState(
                id = "c",
                browser = VpnBrowserRequestState("https://vpn.example", mode = VpnBrowserMode.Invalid),
            ).answerable,
        )
        assertFalse(VpnAuthChallengeState(id = "c", links = VpnAuthLinksState()).answerable)
        assertFalse(VpnAuthChallengeState(id = "c", message = "Waiting").answerable)
    }

    @Test
    fun `formatVpnRemaining hides challenges without a deadline`() {
        assertNull(formatVpnRemaining(0L, nowEpochSeconds = 100L))
    }

    @Test
    fun `formatVpnRemaining formats remaining minutes and seconds`() {
        assertEquals("1:05", formatVpnRemaining(deadline = 185L, nowEpochSeconds = 120L))
        assertEquals("0:00", formatVpnRemaining(deadline = 50L, nowEpochSeconds = 80L))
    }

    @Test
    fun `firstVpnAuthPending skips non-pending endpoints`() {
        val pending = firstVpnAuthPending(
            listOf(
                VpnEndpointState(
                    tag = "a",
                    protocolName = "OpenConnect",
                    state = VPN_ENDPOINT_STATE_CONNECTING,
                    authChallenge = VpnAuthChallengeState(id = "old"),
                ),
                VpnEndpointState(
                    tag = "b",
                    protocolName = "OpenVPN",
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    authChallenge = VpnAuthChallengeState(id = "c1"),
                ),
                VpnEndpointState(
                    tag = "c",
                    protocolName = "OpenConnect",
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    authChallenge = VpnAuthChallengeState(id = "c2"),
                ),
            ),
        )
        assertEquals(
            VpnAuthPendingNotice(endpointTag = "b", protocolName = "OpenVPN", challengeId = "c1"),
            pending,
        )
    }

    @Test
    fun `VPNStatusUpdate maps form browser links and tunnel fields accurately`() {
        val update = VPNStatusUpdate(
            endpoints = listOf(
                VPNEndpointStatus(
                    endpointTag = "office-oc",
                    endpointType = VPN_ENDPOINT_TYPE_OPENCONNECT,
                    protocolName = "OpenConnect",
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    stateText = "Authentication required",
                    error = "retry",
                    authChallenge = VPNAuthChallenge(
                        id = "c1",
                        banner = "Welcome",
                        message = "Sign in",
                        error = "bad code",
                        deadline = 42L,
                        username = "alice",
                        form = VPNAuthForm(
                            fields = listOf(
                                VPNAuthFormField(
                                    submissionKey = "group",
                                    name = "group_list",
                                    label = "Group",
                                    kind = VPN_FIELD_KIND_SELECT,
                                    value_ = "staff",
                                    options = listOf(VPNAuthFormChoice(value_ = "staff", label = "Staff")),
                                ),
                            ),
                        ),
                    ),
                ),
                VPNEndpointStatus(
                    endpointTag = "corp-ikev2",
                    endpointType = VPN_ENDPOINT_TYPE_IKEV2,
                    protocolName = "IKEv2",
                    state = VPN_ENDPOINT_STATE_CONNECTED,
                    stateText = "Connected",
                    lastError = "temporary timeout",
                    tunnelInfo = VPNTunnelInfo(
                        server = "vpn.example.com",
                        flavor = "anyconnect",
                        transport = "udp_encapsulation",
                        network = "udp",
                        cipher = "AES-256-GCM",
                        authMethod = "eap-tls",
                        localAddress = "192.0.2.10:4500",
                        remoteAddress = "198.51.100.1:4500",
                        ipv4 = listOf("10.0.0.2/32"),
                        ipv6 = listOf("fd00::2/128"),
                        dns = listOf("10.0.0.1"),
                        mtu = 1380,
                        connectedSince = 1_700_000_000L,
                    ),
                ),
                VPNEndpointStatus(
                    endpointTag = "sso-oc",
                    endpointType = VPN_ENDPOINT_TYPE_OPENCONNECT,
                    protocolName = "OpenConnect",
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    authChallenge = VPNAuthChallenge(
                        id = "c2",
                        browser = VPNBrowserRequest(
                            url = "https://sso.example/login",
                            storageID = "cache:sso-oc",
                            callback = VPNBrowserCallback(prefixes = listOf("http://127.0.0.1:")),
                        ),
                    ),
                ),
                VPNEndpointStatus(
                    endpointTag = "ovpn",
                    endpointType = VPN_ENDPOINT_TYPE_OPENVPN,
                    protocolName = "OpenVPN",
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    authChallenge = VPNAuthChallenge(
                        id = "c3",
                        links = VPNAuthLinks(urls = listOf(VPNAuthURL(url = "https://ovpn.example/auth"))),
                    ),
                ),
            ),
        )

        val states = update.toEndpointStates()
        assertEquals(4, states.size)

        val formEndpoint = states[0]
        assertEquals("office-oc", formEndpoint.tag)
        assertEquals(VPN_ENDPOINT_TYPE_OPENCONNECT, formEndpoint.endpointType)
        assertEquals("OpenConnect", formEndpoint.protocolName)
        assertEquals("Authentication required", formEndpoint.stateText)
        assertEquals("retry", formEndpoint.error)
        val challenge = assertNotNull(formEndpoint.authChallenge)
        assertEquals("Welcome", challenge.banner)
        assertEquals("Sign in", challenge.message)
        assertEquals("bad code", challenge.error)
        assertEquals(42L, challenge.deadline)
        assertEquals("alice", challenge.username)
        val field = challenge.form?.fields?.single()
        assertNotNull(field)
        assertEquals("group", field.submissionKey)
        assertEquals("staff", field.value)
        assertEquals(listOf(VpnAuthFormChoice("staff", "Staff")), field.options)

        val connected = states[1]
        assertEquals("temporary timeout", connected.lastError)
        val info = assertNotNull(connected.tunnelInfo)
        assertEquals("vpn.example.com", info.server)
        assertEquals("anyconnect", info.flavor)
        assertEquals("udp_encapsulation", info.transport)
        assertEquals("udp", info.network)
        assertEquals("AES-256-GCM", info.cipher)
        assertEquals("eap-tls", info.authMethod)
        assertEquals("192.0.2.10:4500", info.localAddress)
        assertEquals("198.51.100.1:4500", info.remoteAddress)
        assertEquals(listOf("10.0.0.2/32"), info.ipv4)
        assertEquals(listOf("fd00::2/128"), info.ipv6)
        assertEquals(listOf("10.0.0.1"), info.dns)
        assertEquals(1380, info.mtu)
        assertEquals(1_700_000_000L, info.connectedSince)

        val browser = assertNotNull(states[2].authChallenge?.browser)
        assertEquals("https://sso.example/login", browser.url)
        assertEquals("cache:sso-oc", browser.storageId)
        assertEquals(VpnBrowserMode.Callback(listOf("http://127.0.0.1:")), browser.validatedMode)

        assertEquals("https://ovpn.example/auth", states[3].authChallenge?.links?.urls?.single()?.url)
    }

    @Test
    fun `buildVpnAuthSubmission maps form and browser results to proto`() {
        val formSubmission = buildVpnAuthSubmission(
            endpointTag = "office",
            challengeId = "c1",
            formValues = mapOf("username" to "alice"),
        )
        assertEquals("office", formSubmission.endpointTag)
        assertEquals("c1", formSubmission.challengeID)
        assertEquals(mapOf("username" to "alice"), formSubmission.form?.values)
        assertNull(formSubmission.browser)

        val browserSubmission = buildVpnAuthSubmission(
            endpointTag = "office",
            challengeId = "c2",
            browserResult = VpnBrowserResultState(
                finalUrl = "https://vpn.example/done",
                cookies = mapOf("webvpn" to "tok", "empty" to ""),
                headers = mapOf("X-Auth" to "val1\n  \nval2", "Empty" to "   "),
            ),
        )
        assertNull(browserSubmission.form)
        val browser = assertNotNull(browserSubmission.browser)
        assertEquals("https://vpn.example/done", browser.finalURL)
        assertEquals(listOf(VPNBrowserCookie(name = "webvpn", value_ = "tok")), browser.cookies)
        assertEquals(listOf(VPNBrowserHeader(name = "X-Auth", values = listOf("val1", "val2"))), browser.headers)
    }
}
