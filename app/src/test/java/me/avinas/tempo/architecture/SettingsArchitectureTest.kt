package me.avinas.tempo.architecture

import com.lemonappdev.konsist.api.Konsist
import java.nio.file.Path
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsArchitectureTest {
    @Test
    fun settingsUsesSharedRowsGroupsAndHeadings() {
        val source = Path.of("src/main/java/me/avinas/tempo/ui/settings").toAbsolutePath()
        val files = Konsist.scopeFromExternalDirectory(source.toString()).files
        check(files.isNotEmpty())
        val legacy = setOf(
            "androidx.compose.material3.HorizontalDivider",
            "androidx.compose.material3.ListItem",
            "me.avinas.tempo.ui.components.SettingsOption",
            "me.avinas.tempo.ui.components.SettingsSwitch",
            "me.avinas.tempo.ui.components.SettingsSectionHeader",
            "me.avinas.tempo.ui.components.TempoSettingsCategoryHero",
            "me.avinas.tempo.ui.components.TempoSettingsGroup"
        )
        val violations = files.flatMap { file ->
            file.imports.filter { it.name in legacy }.map { "${file.path} uses ${it.name}" }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }
}
