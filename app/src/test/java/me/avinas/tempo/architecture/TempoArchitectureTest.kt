package me.avinas.tempo.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import java.nio.file.Path
import kotlin.io.path.isDirectory
import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoArchitectureTest {
    @Test
    fun decorativeInfiniteTweenDetection() {
        val cases = listOf(
            "infiniteRepeatable(tween(1000))" to 1,
            "infiniteRepeatable(animation = tween(1000), repeatMode = RepeatMode.Reverse)" to 1,
            (
                "androidx.compose.animation.core.infiniteRepeatable(" +
                    "animation = androidx.compose.animation.core.tween(1000))"
                ) to 1,
            "repeatForever(animation = ease(1000))" to 1,
            "fadeIn(tween(250)); infiniteRepeatable(tween(1000)); fadeOut(tween(180))" to 1,
            "infiniteRepeatable(other(tween(1000)))" to 0,
            "// infiniteRepeatable(tween(1000))\nfadeIn(tween(250))" to 0,
            "\"infiniteRepeatable(tween(1000))\"" to 0,
            "infiniteRepeatable(animation = tween<Float>(1000))" to 1,
            "infiniteRepeatable(animation = tween(1000)); infiniteRepeatable(tween(2000))" to 2
        )
        val aliases = mapOf("repeatForever" to "infiniteRepeatable", "ease" to "tween")
        for ((source, expected) in cases) {
            assertTrue(source, directInfiniteTweens(kotlinTokens(source), aliases).size == expected)
        }
    }

    @Test
    fun imperativeAnimateToTweenDetection() {
        val qualifiedTween = "androidx.compose.animation.core.tween(250)"
        val cases = listOf(
            "anim.animateTo(1f, tween(250))" to 0,
            "anim.animateTo(animationSpec = tween(250), targetValue = 1f)" to 0,
            "anim?.animateTo(targetValue = 1f, /* spec */ animationSpec = ease<Float>(250),)" to 0,
            "anim.animateTo(valueOf<Pair<Int, Int>>(a[1, 2], { 1f }), $qualifiedTween)" to 0,
            "anim.animateTo(if (x < y) 0f else 1f, tween(250))" to 0,
            "anim.animateTo(target(\"),\", \"[\"), tween(250))" to 0,
            "anim.animateTo(targetValue = tween(100), animationSpec = tween(250))" to 1,
            "anim.animateTo(1f, tween(durationMillis(tween(100))))" to 1,
            "anim.animateTo(1f, wrapper(tween(250)))" to 1,
            "anim.animateTo(1f, tween(250).adjusted())" to 1,
            "anim.animateTo(1f, tween(250) ?: fallback)" to 1,
            "anim.animateTo(1f, spring(), tween(250))" to 1,
            "anim.animateTo(1f, initialVelocity = tween(250))" to 1,
            "anim.animateTo(1f, spec) { fadeIn(tween(250)) }" to 1,
            "animateTo(1f, tween(250))" to 1,
            "animateFloatAsState(1f, animationSpec = tween(250))" to 1,
            "// anim.animateTo(1f, tween(250))\nfadeIn(tween(250))" to 1,
            "\"anim.animateTo(1f, tween(250))\"; fadeIn(tween(250))" to 1
        )
        for ((source, expected) in cases) {
            val findings = forbiddenCalls(kotlinTokens(source), mapOf("ease" to "tween"), false, "")
            assertEquals(source, expected, findings.count { it == "raw-tween-motion" })
        }
    }

    @Test
    fun fixedPillShapeDetection() {
        val cases = listOf(
            "RoundedCornerShape(50)" to false,
            "RoundedCornerShape(percent = /* half */ 50,)" to false,
            "androidx.compose.foundation.shape.RoundedCornerShape(50)" to false,
            "Round(50)" to false,
            "RoundedCornerShape(50.dp)" to true,
            "RoundedCornerShape(50f)" to true,
            "RoundedCornerShape(49)" to true,
            "RoundedCornerShape(50 + offset)" to true,
            "RoundedCornerShape(50, 50, 50, 50)" to true
        )
        for ((source, isDebt) in cases) {
            val findings =
                forbiddenCalls(
                    kotlinTokens(source),
                    mapOf("Round" to "RoundedCornerShape"),
                    false,
                    ""
                )
            assertEquals(source, isDebt, "raw-rounded-shape" in findings)
        }
    }

    @Test
    fun authoredArtExceptionsAreLimitedToColorAndShape() {
        val tokens =
            kotlinTokens(
                "Color(0xFF241C10); RoundedCornerShape(50.dp); tween(250); collectAsState(); GlobalScope"
            )
        for (path in listOf(
            "java/me/avinas/tempo/ui/youtube/TakeoutTutorialOptions.kt",
            "java/me/avinas/tempo/ui/onboarding/OnboardingMockups.kt",
            "java/me/avinas/tempo/ui/components/ShareTheme.kt",
            "java/me/avinas/tempo/ui/home/components/InsightFeatureVisualizers.kt"
        )) {
            val otherDebt =
                listOf(
                    "raw-tween-motion",
                    "non-lifecycle-state-collection",
                    "global-coroutine-scope"
                )
            assertEquals(path, otherDebt, forbiddenCalls(tokens, emptyMap(), false, path))
            for (neighbor in listOf("other/$path", path.replace(".kt", "Preview.kt"))) {
                assertEquals(
                    neighbor,
                    listOf("raw-hex-color", "raw-rounded-shape") + otherDebt,
                    forbiddenCalls(tokens, emptyMap(), false, neighbor)
                )
            }
        }
    }

    @Test
    fun productionCodeDoesNotAddArchitectureViolations() {
        val baseline = checkNotNull(javaClass.getResourceAsStream("/architecture-baseline.tsv"))
            .bufferedReader().useLines { lines ->
                lines.filterNot { it.isBlank() || it.startsWith('#') }.associate { line ->
                    line.substringAfter('\t') to line.substringBefore('\t').toInt()
                }
            }
        val findings = architectureFindings()
        // Export findings so scripts/prune_architecture_baseline.py can compact the baseline.
        val export = java.io.File("build/architecture-findings.tsv")
        export.parentFile?.mkdirs()
        val lines = findings.entries.map { (key, count) -> "$count\t$key" }
        export.writeText(lines.joinToString("\n", postfix = "\n"))
        val added = findings.mapNotNull { (key, count) ->
            val increase = count - baseline.getOrDefault(key, 0)
            if (increase > 0) "$increase additional occurrence(s): $key" else null
        }
        // One-way ratchet: fixing violations must NOT require editing the shared baseline file
        // (that caused merge conflicts and "reconcile" PRs). A scheduled job prunes slack instead.
        val slack = baseline.count { (key, count) -> count > findings.getOrDefault(key, 0) }
        if (slack > 0) {
            println("Baseline has slack in $slack entries; run prune_architecture_baseline.py")
        }
        assertTrue(added.joinToString("\n"), added.isEmpty())
    }
}

internal fun architectureFindings(): Map<String, Int> {
    val appSource = Path.of("src/main").toAbsolutePath().normalize()
    check(appSource.isDirectory()) { "Architecture tests must run from the app project directory." }
    val designSystemPrefix = "core/designsystem/src/main"
    val designSystemSource = Path.of("..", designSystemPrefix).toAbsolutePath().normalize()
    val findings = collectArchitectureFindings(appSource) +
        collectArchitectureFindings(designSystemSource, designSystemPrefix)
    return findings.groupingBy { it }.eachCount().toSortedMap()
}

private fun collectArchitectureFindings(
    source: Path,
    designSystemPrefix: String = ""
): List<String> {
    check(source.isDirectory()) { "Architecture source directory is missing: $source" }
    val files = Konsist.scopeFromExternalDirectory(source.toString()).files
    check(files.isNotEmpty()) { "Konsist did not find Kotlin source files in $source." }
    val isDesignSystem = designSystemPrefix.isNotEmpty()
    return buildList {
        for (file in files) {
            val relative = source.relativize(Path.of(file.path)).toString().replace('\\', '/')
            val path = if (isDesignSystem) "$designSystemPrefix/$relative" else relative
            val isUi =
                isDesignSystem ||
                    file.packagee?.name?.let { it == UI || it.startsWith("$UI.") } == true
            for (imported in file.imports) {
                if (isUi &&
                    (imported.name == DAO_PACKAGE || imported.name.startsWith("$DAO_PACKAGE."))
                ) {
                    add("ui-dao-import\t$path\t${imported.name}")
                }
            }
            val contextTypes = setOf("Context", "android.content.Context") + file.imports
                .filter { it.name == "android.content.Context" }.mapNotNull { it.alias?.name }
            for (viewModel in file.classes().filter {
                it.hasParentWithName("ViewModel", "AndroidViewModel")
            }) {
                for (property in viewModel.properties(includeNested = false)) {
                    if (property.type?.text?.removeSuffix("?") in contextTypes) {
                        add("viewmodel-context-field\t$path\t${viewModel.name}.${property.name}")
                    }
                }
            }
            addAll(
                forbiddenCalls(file, allowDesignTokens = isDesignSystem, path = path).map {
                    "$it\t$path"
                }
            )
        }
    }
}

private const val UI = "me.avinas.tempo.ui"
private const val DAO_PACKAGE = "me.avinas.tempo.data.local.dao"

private val checkedApis =
    setOf(
        "GlobalScope",
        "collectAsState",
        "RoundedCornerShape",
        "tween",
        "Color",
        "infiniteRepeatable"
    )

// Authored illustrations and share art own their colors and geometry, but not their motion specs.
private val authoredArtFiles = setOf(
    "youtube/TakeoutTutorialOptions.kt",
    "onboarding/OnboardingMockups.kt",
    "components/ShareTheme.kt",
    "home/components/InsightFeatureVisualizers.kt"
).map { "java/me/avinas/tempo/ui/$it" }.toSet()

// Exact files containing authored palettes, not a blanket UI package exemption.
private val fixedPaletteFiles = setOf(
    "appearance/AppearancePalette.kt",
    "theme/Color.kt",
    "components/ArtistShareCard.kt",
    "components/BadgeShareCard.kt",
    "components/ShareThemeRendering.kt",
    "components/SongShareCard.kt",
    "stats/StatsShareCard.kt",
    "spotlight/SpotlightCards.kt",
    "spotlight/SpotlightDiscoveryCards.kt",
    "spotlight/SpotlightLoyaltyCards.kt",
    "spotlight/SpotlightMomentumCards.kt",
    "spotlight/SpotlightStoryAchievementPages.kt",
    "spotlight/SpotlightStoryConclusionPage.kt",
    "spotlight/SpotlightStoryDiscoveryPages.kt",
    "spotlight/SpotlightStoryIdentityPages.kt",
    "spotlight/SpotlightStoryScreen.kt",
    "spotlight/SpotlightStorySessionPages.kt",
    "spotlight/SpotlightStoryTopPages.kt",
    "spotlight/canvas/BackgroundPickerSheet.kt",
    "spotlight/canvas/CanvasCardItem.kt",
    "spotlight/canvas/ShareCanvasScreen.kt"
).map { "java/me/avinas/tempo/ui/$it" }.toSet()

private fun forbiddenCalls(
    file: KoFileDeclaration,
    allowDesignTokens: Boolean,
    path: String
): List<String> {
    val aliases = file.imports.mapNotNull { imported ->
        imported.alias?.name?.let { it to imported.name.substringAfterLast('.') }
    }.filter { (_, api) -> api in checkedApis }.toMap()

    return forbiddenCalls(kotlinTokens(file.text), aliases, allowDesignTokens, path)
}

private fun forbiddenCalls(
    tokens: List<String>,
    aliases: Map<String, String>,
    allowDesignTokens: Boolean,
    path: String
): List<String> {
    val infiniteTweens = directInfiniteTweens(tokens, aliases)
    val imperativeTweens = directAnimateToTweens(tokens, aliases)
    val isAuthoredArt = path in authoredArtFiles
    return buildList {
        for (index in tokens.indices) {
            val token = tokens[index]
            val api = aliases[token] ?: token
            val next = tokens.getOrNull(index + 1)
            if (api == "GlobalScope") add("global-coroutine-scope")
            if (next != "(" && next != "<") continue
            when {
                api == "collectAsState" -> add("non-lifecycle-state-collection")
                allowDesignTokens -> Unit
                api == "RoundedCornerShape" && !isAuthoredArt && !isFixedPill(tokens, index + 1) ->
                    add("raw-rounded-shape")

                api == "tween" && index !in infiniteTweens && index !in imperativeTweens ->
                    add("raw-tween-motion")

                api == "Color" && !isAuthoredArt && path !in fixedPaletteFiles -> {
                    if (tokens.getOrNull(index + 2)?.startsWith("0x", ignoreCase = true) == true) {
                        add("raw-hex-color")
                    }
                }
            }
        }
    }
}

// The lexer keeps comments and plain strings from being mistaken for executable calls.
private fun kotlinTokens(source: String): List<String> {
    val lexer = KotlinLexer()
    lexer.start(source)
    return buildList {
        while (lexer.tokenType != null) {
            when {
                KtTokens.WHITE_SPACE_OR_COMMENT_BIT_SET.contains(lexer.tokenType) -> Unit
                // Keep literal text from being read as argument punctuation or API names.
                lexer.tokenType == KtTokens.REGULAR_STRING_PART -> add("\"text\"")
                else -> add(lexer.tokenText)
            }
            lexer.advance()
        }
    }
}

/** Only exempt the direct animation argument of an infinite repeat, not unrelated nested tweens. */
private fun directInfiniteTweens(tokens: List<String>, aliases: Map<String, String>): Set<Int> =
    tokens.indices.mapNotNull { index ->
        val api = aliases[tokens[index]] ?: tokens[index]
        if (api != "infiniteRepeatable" || tokens.getOrNull(index + 1) != "(") {
            return@mapNotNull null
        }
        var argument = index + 2
        if (tokens.getOrNull(argument) == "animation" && tokens.getOrNull(argument + 1) == "=") {
            argument += 2
        }
        while (tokens.getOrNull(argument + 1) == ".") {
            argument += 2
        }
        val name = tokens.getOrNull(argument) ?: return@mapNotNull null
        argument.takeIf {
            (aliases[name] ?: name) == "tween" && tokens.getOrNull(it + 1) in listOf("(", "<")
        }
    }.toSet()

private fun isFixedPill(tokens: List<String>, open: Int): Boolean {
    if (tokens.getOrNull(open) != "(") return false
    val argument = open + 1
    val value = if (tokens.getOrNull(argument) == "percent" &&
        tokens.getOrNull(argument + 1) == "="
    ) {
        argument + 2
    } else {
        argument
    }
    return tokens.getOrNull(value) == "50" && (
        tokens.getOrNull(value + 1) == ")" ||
            (tokens.getOrNull(value + 1) == "," && tokens.getOrNull(value + 2) == ")")
        )
}

/** Exempt only a whole tween call passed as the animationSpec of a member animateTo call. */
private fun directAnimateToTweens(tokens: List<String>, aliases: Map<String, String>): Set<Int> =
    buildSet {
        for (index in tokens.indices) {
            if (tokens[index] != "animateTo" ||
                tokens.getOrNull(index - 1) !in setOf(".", "?.")
            ) {
                continue
            }
            val ends = tokens.argumentEnds(index + 1) ?: continue
            var start = index + 2
            for ((position, end) in ends.withIndex()) {
                val named = tokens.getOrNull(start + 1) == "="
                val isSpec = if (named) tokens[start] == "animationSpec" else position == 1
                if (isSpec && start < end) {
                    var name = if (named) start + 2 else start
                    while (name + 2 < end && identifier.matches(tokens[name]) &&
                        tokens[name + 1] == "."
                    ) {
                        name += 2
                    }
                    if (name < end && (aliases[tokens[name]] ?: tokens[name]) == "tween") {
                        val open = (tokens.typeArgumentsEnd(name + 1) ?: name) + 1
                        if (tokens.argumentEnds(open)?.last() == end - 1) add(name)
                    }
                }
                start = end + 1
            }
        }
    }

// Find the top-level commas and closing parenthesis without splitting nested expressions.
private fun List<String>.argumentEnds(open: Int): List<Int>? {
    if (getOrNull(open) != "(") return null
    val ends = mutableListOf<Int>()
    val closers = ArrayDeque<String>()
    var index = open + 1
    while (index < size) {
        when (val token = this[index]) {
            "(" -> closers.addLast(")")
            "[" -> closers.addLast("]")
            "{", "\${" -> closers.addLast("}")
            ")", "]", "}" -> {
                if (token == ")" && closers.isEmpty()) return ends + index
                if (closers.removeLastOrNull() != token) return null
            }

            "," -> if (closers.isEmpty()) ends.add(index)
            "<" -> if (closers.isEmpty()) index = typeArgumentsEnd(index) ?: index
        }
        index++
    }
    return null
}

private val identifier = Regex("[\\p{L}_][\\p{L}\\p{N}_]*|`[^`]+`")

// Recognize generic call prefixes, not ordinary comparisons in the argument list.
private fun List<String>.typeArgumentsEnd(open: Int): Int? {
    if (getOrNull(open) != "<") return null
    var depth = 1
    for (index in open + 1 until size) {
        when (val token = this[index]) {
            "<" -> depth++
            ">" -> if (--depth == 0) return index.takeIf { getOrNull(it + 1) == "(" }
            ".", ",", "?", "*" -> Unit
            else -> if (!identifier.matches(token)) return null
        }
    }
    return null
}
