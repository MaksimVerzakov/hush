package io.github.maksimverzakov.hush

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Static guardrails enforcing SECURITY.md invariants across manifest, DSP core, service,
 * and release build configuration.
 */
class SecurityGuardrailTest {

    private fun findRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        repeat(5) {
            if (File(dir, "app/src/main/AndroidManifest.xml").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        error("Could not locate Hush repository root from ${System.getProperty("user.dir")}")
    }

    @Test
    fun manifestEnforcesOfflineOnlyAndLeastPrivilege() {
        val manifest = File(findRepoRoot(), "app/src/main/AndroidManifest.xml").readText()

        assertFalse("INTERNET permission is forbidden", manifest.contains("android.permission.INTERNET"))
        assertFalse("ACCESS_NETWORK_STATE is forbidden", manifest.contains("ACCESS_NETWORK_STATE"))
        assertFalse(
            "POST_NOTIFICATIONS is unnecessary for MediaStyle media sessions",
            manifest.contains("POST_NOTIFICATIONS"),
        )
        assertFalse("RECORD_AUDIO is forbidden in v1", manifest.contains("RECORD_AUDIO"))
        assertFalse(
            "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS is forbidden",
            manifest.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"),
        )
        assertTrue(
            "android:allowBackup must be false",
            manifest.contains("""android:allowBackup="false""""),
        )
    }

    @Test
    fun dspAndTimerCoreHaveZeroAndroidImports() {
        val root = findRepoRoot()
        val pureDirs = listOf(
            File(root, "app/src/main/kotlin/io/github/maksimverzakov/hush/audio/dsp"),
            File(root, "app/src/main/kotlin/io/github/maksimverzakov/hush/audio/timer"),
        )

        val violations = mutableListOf<String>()
        pureDirs.forEach { dir ->
            assertTrue("Expected ${dir.path} to exist", dir.exists())
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    file.readLines().forEachIndexed { idx, line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("import android.") || trimmed.startsWith("import androidx.")) {
                            violations += "${file.name}:${idx + 1}: $trimmed"
                        }
                    }
                }
        }

        assertTrue(
            "DSP & timer core must stay pure Kotlin without Android imports:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun playbackServiceGuardsBluetoothDisconnectWithImmediateSilence() {
        val serviceSource = File(
            findRepoRoot(),
            "app/src/main/kotlin/io/github/maksimverzakov/hush/audio/service/HushPlaybackService.kt",
        ).readText()

        assertTrue(
            "Service must listen for ACTION_AUDIO_BECOMING_NOISY",
            serviceSource.contains("AudioManager.ACTION_AUDIO_BECOMING_NOISY"),
        )
        assertTrue(
            "Dynamic noisy receiver must be registered as RECEIVER_NOT_EXPORTED",
            serviceSource.contains("ContextCompat.RECEIVER_NOT_EXPORTED"),
        )
        assertTrue(
            "Noisy disconnect must silence immediately to avoid jumping to phone speaker",
            serviceSource.contains("pausePlayback(immediateSilence = true)"),
        )
    }

    @Test
    fun releaseBuildEnablesR8AndNeverHardcodesSigningSecrets() {
        val buildGradle = File(findRepoRoot(), "app/build.gradle.kts").readText()

        assertTrue("Release build must enable R8 minification", buildGradle.contains("isMinifyEnabled = true"))
        assertTrue("Release build must enable resource shrinking", buildGradle.contains("isShrinkResources = true"))
        assertTrue(
            "Release signing must read keystore path from env var",
            buildGradle.contains("""System.getenv("HUSH_KEYSTORE_PATH")"""),
        )
        assertFalse(
            "Never hardcode keystore filenames in build.gradle.kts",
            buildGradle.contains(".jks\"") || buildGradle.contains(".keystore\""),
        )
    }
}
