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

    /**
     * A successful render also proves that its string preferences were applied.
     * Never infer persisted state from a failed render or a different widget type.
     */
    fun matchesValues(id: Int, fingerprint: WidgetRenderFingerprint): Boolean {
        val previous = rendered[id] ?: return false
        return previous.type == fingerprint.type && previous.values == fingerprint.values
    }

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
