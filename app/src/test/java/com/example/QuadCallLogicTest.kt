package com.example

import com.example.data.firestore.QuadCallRepository
import com.example.data.model.CallMode
import com.example.data.model.InviteStatus
import com.example.data.model.NetworkQuality
import com.example.data.model.RoomStatus
import com.example.data.model.SignalType
import com.example.data.model.ThemeMode
import com.example.util.QrCodeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadCallLogicTest {

    @Test
    fun `deterministic dial code is always 6 digits and stable`() {
        val codeA = QuadCallRepository.generateDeterministicSixDigitCode("uid_alpha_123")
        val codeB = QuadCallRepository.generateDeterministicSixDigitCode("uid_alpha_123")
        val codeC = QuadCallRepository.generateDeterministicSixDigitCode("uid_beta_456")

        assertEquals(6, codeA.length)
        assertTrue(codeA.all { it.isDigit() })
        assertEquals(codeA, codeB)
        assertNotEquals(codeA, codeC)
    }

    @Test
    fun `e2ee fingerprint is formatted in 4-char hex blocks`() {
        val fp = QuadCallRepository.generateE2eeFingerprint("123456", "host_uid")
        assertTrue(fp.matches(Regex("^[0-9A-F]{4}(-[0-9A-F]{4}){3}$")))
    }

    @Test
    fun `qr invite uri includes room code and call mode`() {
        val uri = QrCodeHelper.buildInviteUri("482910", CallMode.VOICE)
        assertEquals("quadcall://room/482910?mode=VOICE", uri)
    }

    @Test
    fun `enum fallbacks handle unknown values safely`() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromString("UNKNOWN"))
        assertEquals(CallMode.VIDEO, CallMode.fromString(null))
        assertEquals(RoomStatus.ACTIVE, RoomStatus.fromString("BAD"))
        assertEquals(NetworkQuality.GOOD, NetworkQuality.fromString("BAD"))
        assertEquals(SignalType.ICE, SignalType.fromString("BAD"))
        assertEquals(InviteStatus.RINGING, InviteStatus.fromString("BAD"))
    }
}
