package com.zyfzsi.ninebotdash.core

import com.zyfzsi.ninebotdash.core.hottheme.HotThemePackageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotThemePlatformsTest {
    private val parser = HotThemePackageParser

    @Test
    fun androidOnlyManifestParsesPlatformsAndRejectsUnsupportedPlatform() {
        val json = """
            {
              "schemaVersion": 1,
              "id": "likeusic_probe",
              "version": "1.0.0",
              "name": "Probe",
              "shortTag": "PROBE",
              "subtitle": "Probe",
              "description": "Probe",
              "author": "tester",
              "license": "GPL-3.0-only",
              "appearance": "dark",
              "brands": ["all"],
              "screens": ["all"],
              "tags": ["music"],
              "entryFile": "ProbeTheme.swift",
              "entry": "drawProbeTheme",
              "assets": [],
              "capabilities": {},
              "mirrors": [],
              "platforms": ["android"]
            }
        """.trimIndent()
        val manifest = parser.parseThemeJson(json.toByteArray(Charsets.UTF_8))
        assertEquals(listOf("android"), manifest.platforms)
        assertTrue(manifest.supports("android"))
        assertFalse(manifest.supports("ios"))
        assertTrue(manifest.toJsonMap().containsKey("platforms"))
    }

    @Test
    fun missingPlatformsMeansAllPlatforms() {
        val json = """
            {
              "schemaVersion": 1,
              "id": "all_platform_probe",
              "version": "1.0.0",
              "name": "Probe",
              "shortTag": "PROBE",
              "subtitle": "Probe",
              "description": "Probe",
              "author": "tester",
              "license": "GPL-3.0-only",
              "appearance": "dark",
              "brands": ["all"],
              "screens": ["all"],
              "tags": [],
              "entryFile": "ProbeTheme.swift",
              "entry": "drawProbeTheme",
              "assets": [],
              "capabilities": {},
              "mirrors": []
            }
        """.trimIndent()
        val manifest = parser.parseThemeJson(json.toByteArray(Charsets.UTF_8))
        assertTrue(manifest.platforms.isEmpty())
        assertTrue(manifest.supports("android"))
        assertTrue(manifest.supports("ios"))
    }
}
