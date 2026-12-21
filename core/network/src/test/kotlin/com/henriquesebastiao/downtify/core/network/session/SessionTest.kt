package com.henriquesebastiao.downtify.core.network.session

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {

    private fun session(role: String) = Session(
        baseUrl = "http://server",
        serverId = "s1",
        serverName = "Server",
        deviceId = "d1",
        token = "token",
        username = "maria",
        role = role,
    )

    @Test
    fun `only the admin role is admin`() {
        assertTrue(session("admin").isAdmin)
        assertFalse(session("user").isAdmin)
        assertFalse(session("Admin").isAdmin)
        assertFalse(session("").isAdmin)
    }

    @Test
    fun `session string never includes the token`() {
        val session = Session(
            baseUrl = "http://server",
            serverId = "s1",
            serverName = "Server",
            deviceId = "d1",
            token = "secret-token-value",
        )
        assertFalse(session.toString().contains("secret-token-value"))
    }
}
