package me.avinas.tempo.data.importexport

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

internal object BackupDestination {
    fun isExternalDocument(context: Context, uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = uri.authority?.takeIf { it.isNotEmpty() } ?: return false
        val provider = context.packageManager.resolveContentProvider(authority, 0) ?: return false
        return provider.applicationInfo.uid != context.applicationInfo.uid &&
            DocumentsContract.isDocumentUri(context, uri)
    }

    fun isDocumentInSelectedTree(context: Context, uri: Uri, treeUri: Uri): Boolean {
        if (uri.authority != treeUri.authority ||
            !isExternalDocument(context, uri) ||
            !DocumentsContract.isTreeUri(uri)
        ) {
            return false
        }

        val treeId = DocumentsContract.getTreeDocumentId(treeUri)
        return DocumentsContract.getTreeDocumentId(uri) == treeId &&
            DocumentsContract.getDocumentId(uri) != treeId
    }
}
