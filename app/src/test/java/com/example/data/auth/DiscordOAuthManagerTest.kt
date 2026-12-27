package com.example.data.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class DiscordOAuthManagerTest {

    @Test
    fun discordOAuthConstantsMatchDeveloperPortal() {
        assertEquals("piersongpt://oauth/discord", DiscordOAuthManager.REDIRECT_URI)
        assertEquals("identify email connections", DiscordOAuthManager.OAUTH_SCOPE)
    }
}
