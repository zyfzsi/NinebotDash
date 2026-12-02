package com.zyfzsi.ninebotdash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.zyfzsi.ninebotdash.ble.NinebotRootCredentialImporter

class NinebotRootCredentialImporterTest {
    private val sn = "ABC12345678901"
    private val bleName = "TestVehicle"
    private val sample = "0123456789ABCDEF0123456789ABCDEF"

    @Test
    fun `uses exact broadcast name when the MAC-matched password row has no SN`() {
        assertEquals(sample.lowercase(), NinebotRootCredentialImporter.matchPassword(sn, bleName, "", bleName, sample))
        assertNull(NinebotRootCredentialImporter.matchPassword(sn, bleName, "", "OtherVehicle", sample))
    }

    @Test
    fun `a contradictory database SN wins over a matching name`() {
        assertNull(NinebotRootCredentialImporter.matchPassword(sn, bleName, "XYZ12345678901", bleName, sample))
        assertEquals(sample.lowercase(), NinebotRootCredentialImporter.matchPassword(sn, bleName, sn, null, sample))
    }

    @Test
    fun `accepts only supported plain key formats and rejects empty placeholders`() {
        assertNull(NinebotRootCredentialImporter.matchPassword(sn, bleName, sn, bleName, "123456"))
        assertNull(NinebotRootCredentialImporter.matchPassword(sn, bleName, sn, bleName, "0".repeat(32)))
        assertEquals(sample.lowercase().repeat(2), NinebotRootCredentialImporter.matchPassword(sn, bleName, sn, bleName, sample.repeat(2)))
    }
}
