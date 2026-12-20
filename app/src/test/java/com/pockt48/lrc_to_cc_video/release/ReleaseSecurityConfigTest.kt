package com.pockt48.lrc_to_cc_video.release

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release 网络安全与备份配置门禁（Issue #117）。 */
class ReleaseSecurityConfigTest {
    @Test
    fun releaseManifestDeniesCleartextAndBackup() {
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))
        assertTrue(manifest.contains("""android:networkSecurityConfig="@xml/network_security_config""""))
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
        assertTrue(manifest.contains("""android:fullBackupContent="@xml/backup_rules""""))
        assertFalse(manifest.contains("""android:usesCleartextTraffic="true""""))
        assertFalse(manifest.contains("""android:allowBackup="true""""))
    }

    @Test
    fun releaseNetworkSecurityConfigDeniesCleartextWhileDebugAllowListsLocalTesting() {
        val main = read("app/src/main/res/xml/network_security_config.xml")
        assertTrue(main.contains("""<base-config cleartextTrafficPermitted="false" />"""))
        assertFalse(main.contains("cleartextTrafficPermitted=\"true\""))

        val debug = read("app/src/debug/res/xml/network_security_config.xml")
        assertTrue(debug.contains("""<base-config cleartextTrafficPermitted="true" />"""))

        val debugManifest = read("app/src/debug/AndroidManifest.xml")
        assertTrue(debugManifest.contains("""android:usesCleartextTraffic="true""""))

        val aiInt = read("app/src/aiInt/res/xml/network_security_config.xml")
        assertTrue(aiInt.contains("""<base-config cleartextTrafficPermitted="false">"""))
    }

    @Test
    fun backupAndDataExtractionRulesExcludeAllAppDataDomains() {
        val domains = listOf(
            "root",
            "file",
            "database",
            "sharedpref",
            "external",
            "device_root",
            "device_file",
            "device_database",
            "device_sharedpref",
        )
        val fullBackup = read("app/src/main/res/xml/backup_rules.xml")
        val extraction = read("app/src/main/res/xml/data_extraction_rules.xml")
        domains.forEach { domain ->
            assertTrue(
                "backup_rules.xml 必须排除 domain=$domain",
                fullBackup.contains("""<exclude domain="$domain" path="." />"""),
            )
            val cloudBackup = extraction.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
            val deviceTransfer = extraction.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
            assertTrue(
                "data_extraction_rules.xml cloud-backup 必须排除 domain=$domain",
                cloudBackup.contains("""<exclude domain="$domain" path="." />"""),
            )
            assertTrue(
                "data_extraction_rules.xml device-transfer 必须排除 domain=$domain",
                deviceTransfer.contains("""<exclude domain="$domain" path="." />"""),
            )
        }
        assertFalse(fullBackup.contains("Sample backup rules"))
        assertFalse(extraction.contains("TODO"))
    }

    private fun read(path: String): String {
        val candidates = listOf(File(path), File("../$path"))
        return candidates.first { it.isFile }.readText(Charsets.UTF_8)
    }
}
