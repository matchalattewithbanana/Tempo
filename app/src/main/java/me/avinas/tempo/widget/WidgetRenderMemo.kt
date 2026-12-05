package me.avinas.tempo.widget

internal data class WidgetRenderFingerprint(
    val type: String,
    val values: Map<String, String?>,
    val artwork: List<String>,
    val configuration: String,
    val sizes: String,
    val day: String,
)

/** Retain only successfully requested renders for currently installed widget IDs. */
internal class WidgetRenderMemo {
    private val rendered = mutableMapOf<Int, WidgetRenderFingerprint>()

    fun matches(id: Int, fingerprint: WidgetRenderFingerprint): Boolean =
        rendered[id] == fingerprint

    fun record(id: Int, fingerprint: WidgetRenderFingerprint) {
        rendered[id] = fingerprint
    }

    fun forget(id: Int) {
        rendered.remove(id)
    }

    fun retain(ids: Set<Int>) {
        rendered.keys.retainAll(ids)
    }
}
