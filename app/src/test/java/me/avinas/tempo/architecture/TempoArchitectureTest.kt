package me.avinas.tempo.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import java.nio.file.Path
import kotlin.io.path.isDirectory
import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoArchitectureTest {
    @Test
    fun productionCodeDoesNotAddArchitectureViolations() {
        val baseline = checkNotNull(javaClass.getResourceAsStream("/architecture-baseline.tsv"))
            .bufferedReader().useLines { lines ->
                lines.filterNot { it.isBlank() || it.startsWith('#') }.associate { line ->
                    line.substringAfter('\t') to line.substringBefore('\t').toInt()
                }
            }
        val findings = architectureFindings()
        val added = findings.mapNotNull { (key, count) ->
            val increase = count - baseline.getOrDefault(key, 0)
            if (increase > 0) "$increase additional occurrence(s): $key" else null
        }
        val fixed = baseline.mapNotNull { (key, count) ->
            val decrease = count - findings.getOrDefault(key, 0)
            if (decrease > 0) "Reduce the baseline by $decrease occurrence(s): $key" else null
        }
        assertTrue((added + fixed).joinToString("\n"), added.isEmpty() && fixed.isEmpty())
    }
}

internal fun architectureFindings(): Map<String, Int> {
    val source = Path.of("src/main").toAbsolutePath().normalize()
    check(source.isDirectory()) { "Architecture tests must run from the app project directory." }
    val files = Konsist.scopeFromExternalDirectory(source.toString()).files
    check(files.isNotEmpty()) { "Konsist did not find Tempo source files." }
    return buildList {
        for (file in files) {
            val path = source.relativize(Path.of(file.path)).toString().replace('\\', '/')
            val isUi = file.packagee?.name?.let { it == UI || it.startsWith("$UI.") } == true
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
            addAll(forbiddenCalls(file).map { "$it\t$path" })
        }
    }.groupingBy { it }.eachCount().toSortedMap()
}

private const val UI = "me.avinas.tempo.ui"
private const val DAO_PACKAGE = "me.avinas.tempo.data.local.dao"

private val checkedApis =
    setOf("GlobalScope", "collectAsState", "RoundedCornerShape", "tween", "Color")

private fun forbiddenCalls(file: KoFileDeclaration): List<String> {
    val aliases = file.imports.mapNotNull { imported ->
        imported.alias?.name?.let { it to imported.name.substringAfterLast('.') }
    }.filter { (_, api) -> api in checkedApis }.toMap()

    // The lexer keeps comments and plain strings from being mistaken for executable calls.
    val lexer = KotlinLexer()
    lexer.start(file.text)
    val tokens = buildList {
        while (lexer.tokenType != null) {
            if (!KtTokens.WHITE_SPACE_OR_COMMENT_BIT_SET.contains(lexer.tokenType)) {
                add(lexer.tokenText)
            }
            lexer.advance()
        }
    }
    return buildList {
        for (index in tokens.indices) {
            val token = tokens[index]
            val api = aliases[token] ?: token
            val next = tokens.getOrNull(index + 1)
            if (api == "GlobalScope") add("global-coroutine-scope")
            if (next != "(" && next != "<") continue
            when (api) {
                "collectAsState" -> add("non-lifecycle-state-collection")
                "RoundedCornerShape" -> add("raw-rounded-shape")
                "tween" -> add("raw-tween-motion")
                "Color" -> if (tokens.getOrNull(index + 2)?.startsWith("0x", ignoreCase = true) ==
                    true
                ) {
                    add("raw-hex-color")
                }
            }
        }
    }
}
