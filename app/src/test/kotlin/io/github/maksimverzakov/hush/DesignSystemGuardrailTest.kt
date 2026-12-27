package io.github.maksimverzakov.hush

import androidx.compose.ui.graphics.Color
import io.github.maksimverzakov.hush.ui.theme.DarkBackground
import io.github.maksimverzakov.hush.ui.theme.DarkOnPrimary
import io.github.maksimverzakov.hush.ui.theme.DarkOnPrimaryContainer
import io.github.maksimverzakov.hush.ui.theme.DarkOnSurface
import io.github.maksimverzakov.hush.ui.theme.DarkOnSurfaceVariant
import io.github.maksimverzakov.hush.ui.theme.DarkPrimary
import io.github.maksimverzakov.hush.ui.theme.DarkPrimaryContainer
import io.github.maksimverzakov.hush.ui.theme.DarkSurfaceContainer
import io.github.maksimverzakov.hush.ui.theme.DarkSurfaceContainerHigh
import io.github.maksimverzakov.hush.ui.theme.LightBackground
import io.github.maksimverzakov.hush.ui.theme.LightOnPrimary
import io.github.maksimverzakov.hush.ui.theme.LightOnPrimaryContainer
import io.github.maksimverzakov.hush.ui.theme.LightOnSurface
import io.github.maksimverzakov.hush.ui.theme.LightOnSurfaceVariant
import io.github.maksimverzakov.hush.ui.theme.LightPrimary
import io.github.maksimverzakov.hush.ui.theme.LightPrimaryContainer
import io.github.maksimverzakov.hush.ui.theme.LightSurfaceContainer
import io.github.maksimverzakov.hush.ui.theme.LightSurfaceContainerHigh
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces DESIGN.md rules:
 * 1. Dark and Light palette pairs meet WCAG AA contrast (>= 4.5:1).
 * 2. Zero raw Color(0x...) or raw .sp literals outside ui/theme/.
 * 3. Every public reusable @Composable in ui/components/ is documented in DESIGN.md.
 */
class DesignSystemGuardrailTest {

    private fun findRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        repeat(5) {
            if (File(dir, "DESIGN.md").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        error("Could not locate repository root containing DESIGN.md from ${System.getProperty("user.dir")}")
    }

    @Test
    fun darkAndLightPalettesMeetWcagAaContrast() {
        val pairs = listOf(
            // Dark bedside palette
            Triple("Dark onSurface on background", DarkBackground, DarkOnSurface),
            Triple("Dark onSurface on surfaceContainer", DarkSurfaceContainer, DarkOnSurface),
            Triple("Dark onSurface on surfaceContainerHigh", DarkSurfaceContainerHigh, DarkOnSurface),
            Triple("Dark onSurfaceVariant on background", DarkBackground, DarkOnSurfaceVariant),
            Triple("Dark onSurfaceVariant on surfaceContainer", DarkSurfaceContainer, DarkOnSurfaceVariant),
            Triple("Dark onPrimary on primary", DarkPrimary, DarkOnPrimary),
            Triple("Dark onPrimaryContainer on primaryContainer", DarkPrimaryContainer, DarkOnPrimaryContainer),
            Triple("Dark primary on background", DarkBackground, DarkPrimary),
            // Light optional palette
            Triple("Light onSurface on background", LightBackground, LightOnSurface),
            Triple("Light onSurface on surfaceContainer", LightSurfaceContainer, LightOnSurface),
            Triple("Light onSurface on surfaceContainerHigh", LightSurfaceContainerHigh, LightOnSurface),
            Triple("Light onSurfaceVariant on background", LightBackground, LightOnSurfaceVariant),
            Triple("Light onSurfaceVariant on surfaceContainer", LightSurfaceContainer, LightOnSurfaceVariant),
            Triple("Light onPrimary on primary", LightPrimary, LightOnPrimary),
            Triple("Light onPrimaryContainer on primaryContainer", LightPrimaryContainer, LightOnPrimaryContainer),
            Triple("Light primary on background", LightBackground, LightPrimary),
        )

        for ((label, bg, fg) in pairs) {
            val ratio = wcagContrastRatio(bg, fg)
            assertTrue(
                "$label contrast ratio %.2f:1 is below WCAG AA 4.5:1".format(ratio),
                ratio >= 4.5,
            )
        }
    }

    @Test
    fun forbidRawColorsAndRawSpOutsideThemePackage() {
        val srcDir = File(findRepoRoot(), "app/src/main/kotlin")
        val rawColorRegex = Regex("""Color\s*\(\s*0x[0-9A-Fa-f]+""")
        val rawSpRegex = Regex("""\b\d+(\.\d+)?\.sp\b""")
        val violations = mutableListOf<String>()

        srcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filterNot { it.invariantSeparatorsPath.contains("/ui/theme/") }
            .forEach { file ->
                val relPath = file.relativeTo(srcDir).invariantSeparatorsPath
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if (rawColorRegex.containsMatchIn(trimmed)) {
                        violations += "$relPath:${idx + 1}: raw Color(0x...) forbidden outside ui/theme/"
                    }
                    if (rawSpRegex.containsMatchIn(trimmed)) {
                        violations += "$relPath:${idx + 1}: raw .sp font size forbidden outside ui/theme/"
                    }
                }
            }

        assertTrue(
            "Design-system violations found:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun everyReusableComponentIsDocumentedInDesignMd() {
        val repoRoot = findRepoRoot()
        val designMd = File(repoRoot, "DESIGN.md").readText()
        val componentsDir = File(
            repoRoot,
            "app/src/main/kotlin/io/github/maksimverzakov/hush/ui/components",
        )
        assertTrue("Expected ui/components directory to exist", componentsDir.exists())

        val publicComposableRegex = Regex("""(?<!private\s)@Composable\s+fun\s+([A-Z][A-Za-z0-9_]*)\s*\(""")
        val undocumented = mutableListOf<String>()
        var count = 0

        componentsDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                publicComposableRegex.findAll(text).forEach { match ->
                    // Skip private composables annotated with @Composable\nprivate fun
                    val start = match.range.first
                    val snippet = text.substring(start, (match.range.last + 1).coerceAtMost(text.length))
                    if (snippet.contains("private fun")) return@forEach
                    val name = match.groupValues[1]
                    count++
                    if (!designMd.contains("`$name`")) {
                        undocumented += "$name (in ${file.name}) missing from DESIGN.md §6"
                    }
                }
            }

        assertTrue("Expected at least 3 registered UI components, found $count", count >= 3)
        assertTrue(
            "Undocumented reusable UI components:\n${undocumented.joinToString("\n")}",
            undocumented.isEmpty(),
        )
    }

    private fun wcagContrastRatio(bg: Color, fg: Color): Double {
        val l1 = relativeLuminance(bg)
        val l2 = relativeLuminance(fg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }
}
