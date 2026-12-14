package me.avinas.tempo.ui.history

/** Saveable keys with disjoint namespaces for rows and headers. */
internal object HistoryListKeys {
    fun event(id: Long, importedSection: Boolean = false): String =
        if (importedSection) "lastfm:event:$id" else "history:event:$id"

    fun header(label: String, importedSection: Boolean = false): String =
        if (importedSection) "lastfm:header:$label" else "history:header:$label"

    fun archive(id: Long): String = "archive:track:$id"
}
