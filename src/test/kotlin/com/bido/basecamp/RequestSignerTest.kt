package com.bido.basecamp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The same vectors are checked in the ToDo and Budget apps, so all three sign alike. */
class RequestSignerTest {
    private val nonce = "00112233445566778899aabbccddeeff"

    @Test fun matchesTheSharedVectors() {
        assertEquals(
            "c6f789c2b75563925fdeda34ec6b17048a29a1c960ad1c0871c66a9ba481fd70",
            RequestSigner.signature("abcd-efgh-jkmn-pqrs", "POST", "/api/todo/sync", 1_700_000_000_000, nonce, """{"x":1}""".toByteArray()),
        )
        assertEquals("bdd4477020006ab580172d19fdb58ca866d20a5771d514a191e758288cf0a785", RequestSigner.proof("ABCDEFGHJKMNPQRS", nonce))
    }

    @Test fun newCodesAreLongAndShownInGroups() {
        val t = AppSettings.newToken()
        assertEquals(AppSettings.TOKEN_LENGTH, t.length)
        assertTrue(Regex("[A-Z0-9]{4}(-[A-Z0-9]{4}){3}").matches(AppSettings.display(t)))
    }
}
