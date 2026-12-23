package me.avinas.tempo.data.importexport

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.DocumentsContract
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BackupDestinationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val authority = "test.storage"
    private val otherAuthority = "test.other.storage"
    private val privateAuthority = "test.private"
    private val nonDocumentAuthority = "test.non.document"
    private val treeId = "volume:backups/recent"
    private val treeUri = DocumentsContract.buildTreeDocumentUri(authority, treeId)

    @Before
    fun registerProviders() {
        val externalUid = context.applicationInfo.uid + 1
        registerProvider(authority, externalUid)
        registerProvider(otherAuthority, externalUid + 1)
        registerProvider(privateAuthority, context.applicationInfo.uid)
        registerProvider(nonDocumentAuthority, externalUid + 2, documents = false)
    }

    @Test
    fun manualExportRequiresAnExternalDocument() {
        assertTrue(BackupDestination.isExternalDocument(context, document(authority)))
        assertTrue(BackupDestination.isExternalDocument(context, treeDocument(authority, treeId)))

        val invalidDestinations = listOf(
            Uri.parse("file:///test/backup.tempo"),
            document(privateAuthority),
            document(nonDocumentAuthority),
            document("test.unknown"),
            treeUri
        )
        invalidDestinations.forEach {
            assertFalse(it.toString(), BackupDestination.isExternalDocument(context, it))
        }
    }

    @Test
    fun automaticBackupRequiresADocumentUnderTheSelectedTreeAndAuthority() {
        assertTrue(
            BackupDestination.isDocumentInSelectedTree(
                context,
                treeDocument(authority, treeId),
                treeUri
            )
        )

        val invalidDestinations = listOf(
            treeDocument(otherAuthority, treeId),
            treeDocument(authority, "volume:backups/elsewhere"),
            document(authority),
            DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId),
            Uri.parse("file:///test/backup.tempo")
        )
        invalidDestinations.forEach {
            assertFalse(
                it.toString(),
                BackupDestination.isDocumentInSelectedTree(context, it, treeUri)
            )
        }
    }

    private fun document(authority: String): Uri =
        DocumentsContract.buildDocumentUri(authority, "volume:backup.tempo")

    private fun treeDocument(authority: String, treeId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(
            DocumentsContract.buildTreeDocumentUri(authority, treeId),
            "volume:backups/recent/backup.tempo"
        )

    private fun registerProvider(authority: String, uid: Int, documents: Boolean = true) {
        val provider = ProviderInfo().apply {
            this.authority = authority
            packageName = authority
            name = "$authority.Provider"
            exported = true
            applicationInfo = ApplicationInfo().apply {
                packageName = authority
                this.uid = uid
            }
        }
        val packageManager = shadowOf(context.packageManager)
        packageManager.addOrUpdateProvider(provider)
        if (documents) {
            packageManager.addIntentFilterForProvider(
                ComponentName(provider.packageName, provider.name),
                IntentFilter(DocumentsContract.PROVIDER_INTERFACE)
            )
        }
    }
}
