package me.avinas.tempo.data.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.avinas.tempo.ui.onboarding.dataStore

data class ProfileIdentity(
    val userName: String = DEFAULT_USER_NAME,
    val profileImagePath: String? = null
)

const val DEFAULT_USER_NAME = "User"

@Singleton
class ProfileIdentityManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    companion object {
        private val USER_NAME_KEY = stringPreferencesKey("user_name")
        private val PROFILE_IMAGE_PATH_KEY = stringPreferencesKey("profile_image_path")
        private const val PROFILE_IMAGE_DIR = "profile"
        private const val MAX_PROFILE_IMAGE_SIZE = 1024

        /** Decode ceiling before scaling; larger picks sample down first (mirrors UserCoverArtStore). */
        private const val DECODE_CEILING_PX = MAX_PROFILE_IMAGE_SIZE * 2
    }

    private val imageWrites = Mutex()

    val profileIdentity: Flow<ProfileIdentity> = context.dataStore.data
        .map { preferences ->
            ProfileIdentity(
                userName =
                preferences[USER_NAME_KEY]?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_NAME,
                profileImagePath = preferences[PROFILE_IMAGE_PATH_KEY]?.takeIf { it.isNotBlank() }
            )
        }
        .distinctUntilChanged()

    suspend fun getProfileIdentity(): ProfileIdentity = profileIdentity.first()

    suspend fun updateUserName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[USER_NAME_KEY] = name.ifBlank { DEFAULT_USER_NAME }
        }
    }

    suspend fun updateProfileImage(uri: Uri): String = withContext(Dispatchers.IO) {
        imageWrites.withLock {
            val bitmap = decodeBitmap(uri) ?: error("Could not read selected image")
            val squareBitmap = cropToSquare(bitmap)
            val finalBitmap = scaleDown(squareBitmap, MAX_PROFILE_IMAGE_SIZE)
            val directory = getProfileImageDir()
            check(directory.isDirectory || directory.mkdirs()) {
                "Could not create profile image directory"
            }
            // A unique destination keeps the previous visible avatar intact on failed writes.
            val targetFile = File(directory, "profile_avatar_${UUID.randomUUID()}.jpg")
            val previousPath = getStoredProfileImagePath()
            try {
                targetFile.outputStream().use { outputStream ->
                    check(finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, outputStream)) {
                        "Could not save selected image"
                    }
                }
            } catch (failure: Exception) {
                targetFile.delete()
                throw failure
            }

            val savedPath = targetFile.toFileUri()
            // If DataStore's commit outcome is uncertain, retain the new file rather
            // than risk deleting a path that is already visible to observers.
            context.dataStore.edit { preferences ->
                preferences[PROFILE_IMAGE_PATH_KEY] = savedPath
            }
            deleteOwnedProfileArtwork(previousPath, savedPath)
            savedPath
        }
    }

    suspend fun clearProfileImage() = restoreProfileImagePath(null)

    suspend fun restoreProfileImagePath(path: String?) = withContext(Dispatchers.IO) {
        imageWrites.withLock {
            val previousPath = getStoredProfileImagePath()
            context.dataStore.edit { preferences ->
                if (path.isNullOrBlank()) {
                    preferences.remove(PROFILE_IMAGE_PATH_KEY)
                } else {
                    preferences[PROFILE_IMAGE_PATH_KEY] = path
                }
            }
            deleteOwnedProfileArtwork(previousPath, path)
        }
    }

    private fun deleteOwnedProfileArtwork(previous: String?, replacement: String?) {
        if (previous == replacement) return
        // A restore may share an image file between profile and library entities.
        // Never delete anything outside the profile's own generated filenames.
        ownedProfileArtwork(previous, getProfileImageDir())?.let { runCatching { it.delete() } }
    }

    suspend fun getStoredProfileImagePath(): String? = getProfileIdentity().profileImagePath

    fun getProfileImageDir(): File = File(context.filesDir, PROFILE_IMAGE_DIR)

    @Suppress("DEPRECATION")
    private fun decodeBitmap(uri: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longestSide = max(info.size.width, info.size.height)
                val sampleSize = max(1, longestSide / DECODE_CEILING_PX)
                decoder.setTargetSampleSize(sampleSize)
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            // API 26-27: MediaStore.getBitmap decoded at the photo's own resolution, so a 48 MP
            // gallery pick allocated a full-size bitmap here (and cropToSquare allocated a second
            // one) before it was ever scaled down. Bounds pass first, then sample, exactly as
            // UserCoverArtStore does for the same reason.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sampleSize > DECODE_CEILING_PX) sampleSize *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }
    }

    private fun cropToSquare(source: Bitmap): Bitmap {
        val size = min(source.width, source.height)
        val left = (source.width - size) / 2
        val top = (source.height - size) / 2
        return Bitmap.createBitmap(source, left, top, size, size)
    }

    private fun scaleDown(source: Bitmap, maxSize: Int): Bitmap =
        if (source.width <= maxSize && source.height <= maxSize) {
            source
        } else {
            Bitmap.createScaledBitmap(source, maxSize, maxSize, true)
        }

    private fun File.toFileUri(): String = "file://$absolutePath"
}
