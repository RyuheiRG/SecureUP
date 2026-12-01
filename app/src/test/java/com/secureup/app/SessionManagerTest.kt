package com.secureup.app

import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.model.User
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionManagerTest {

    private val user = User(id = "user-id", email = "ana@example.com")
    private val vaultKey = SecretKeySpec(ByteArray(32), "AES")

    @Test
    fun signIn_storesTokenAndKeyInMemory() {
        val session = SessionManager()

        session.signIn(user, "jwt-test", vaultKey, 1_800L)

        assertTrue(session.isAuthenticated)
        assertEquals(user, session.currentUser.value)
        assertEquals("jwt-test", session.accessToken)
        assertSame(vaultKey, session.vaultKey)
        assertTrue(session.tokenExpiresAtMillis > System.currentTimeMillis())
    }

    @Test
    fun signOut_clearsUserTokenAndKey() {
        val session = SessionManager()
        session.signIn(user, "jwt-test", vaultKey, 1_800L)

        session.signOut()

        assertFalse(session.isAuthenticated)
        assertNull(session.currentUser.value)
        assertNull(session.accessToken)
        assertNull(session.vaultKey)
        assertEquals(0L, session.tokenExpiresAtMillis)
    }
}
