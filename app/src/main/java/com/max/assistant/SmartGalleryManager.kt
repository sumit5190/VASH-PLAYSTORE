package com.max.assistant

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.util.Size
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream

/**
 * Full-Gallery AI Smart Search & Album Creator.
 *
 * Groups recent gallery thumbnails into labeled 3x2 contact-sheet collages (numbered 0..5),
 * sends each collage over `GeminiLiveClient.sendTurn` (`gemini-4-live` WebSocket — zero HTTP 400),
 * copies all matching photos into a real Gallery album (`Pictures/Vash - <query>`),
 * and opens the album in the device's Gallery app.
 */
object SmartGalleryManager {
    private const val TAG = "SmartGalleryManager"

    // Scan up to 60 newest photos (10 collages of 6) for fast voice turnaround
    private const val MAX_SCAN_PHOTOS = 60
    private const val BATCH_SIZE = 6
    private const val COLS = 3
    private const val TILE_SIZE = 240

    data class GalleryPhoto(
        val id: Long,
        val uri: Uri,
        val displayName: String,
        val mimeType: String
    )

    fun hasGalleryPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    suspend fun findAndCreateAlbum(
        context: Context,
        rawQuery: String,
        maxPhotos: Int = MAX_SCAN_PHOTOS
    ): String = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        val prefs = AppPreferences.getInstance(context)
        val callName = prefs.callName.ifBlank { "Boss" }

        if (query.isBlank()) {
            return@withContext "$callName, batao gallery mein kaisi photos dhoondhni hain — jaise 'black shirt' ya 'sky'."
        }

        if (!hasGalleryPermission(context)) {
            return@withContext "$callName, gallery scan karne ke liye Photos/Storage permission allow karni hogi (Settings → Permissions → Photos / Smart Gallery Access)."
        }

        val apiKey = prefs.googleApiKey.trim()
        if (apiKey.isBlank()) {
            return@withContext "$callName, Smart Gallery search ke liye Settings mein Gemini API key add karo."
        }

        val photos = queryGalleryPhotos(context, maxPhotos)
        if (photos.isEmpty()) {
            return@withContext "$callName, gallery mein koi photos nahi mili."
        }

        Log.i(TAG, "🖼️ Scanning ${photos.size} gallery photos for query='$query' via GeminiLiveClient")

        val matchedPhotos = mutableListOf<GalleryPhoto>()
        var actualScanned = 0
        var successfulBatches = 0
        var failedBatches = 0

        val batches = photos.chunked(BATCH_SIZE)
        for ((batchIdx, batch) in batches.withIndex()) {
            val loadedBitmaps = mutableListOf<Pair<GalleryPhoto, Bitmap>>()
            for (photo in batch) {
                val bmp = loadThumbnailBitmap(context, photo)
                if (bmp != null) {
                    loadedBitmaps.add(photo to bmp)
                }
            }
            if (loadedBitmaps.isEmpty()) continue

            val collageBase64 = buildLabeledCollageBase64(loadedBitmaps.map { it.second })
            // Recycle source tile bitmaps immediately after drawing collage
            loadedBitmaps.forEach { runCatching { it.second.recycle() } }

            if (collageBase64.isNullOrBlank()) {
                failedBatches++
                continue
            }

            val matchedIndices = askGeminiLiveWhichTilesMatch(
                apiKey = apiKey,
                query = query,
                tileCount = loadedBitmaps.size,
                collageBase64 = collageBase64,
                batchIdx = batchIdx
            )

            if (matchedIndices == null) {
                failedBatches++
                continue
            }

            successfulBatches++
            actualScanned += loadedBitmaps.size
            for (idx in matchedIndices) {
                if (idx in loadedBitmaps.indices) {
                    matchedPhotos.add(loadedBitmaps[idx].first)
                }
            }
        }

        if (successfulBatches == 0) {
            Log.e(TAG, "❌ All $failedBatches gallery vision batches failed!")
            return@withContext "$callName, Gemini Vision se gallery photos analyze nahi ho payi. Internet aur API key check karke dobara try karo."
        }

        if (matchedPhotos.isEmpty()) {
            return@withContext "$callName, maine $actualScanned photos dekhi par '$query' wali koi photo nahi mili."
        }

        val safeAlbumFolder = sanitizeAlbumName(query)
        val albumRelPath = "${Environment.DIRECTORY_PICTURES}/Vash - $safeAlbumFolder"
        val copiedUris = mutableListOf<Uri>()
        for (photo in matchedPhotos) {
            val created = copyPhotoIntoAlbum(context, photo, albumRelPath, safeAlbumFolder)
            if (created != null) {
                copiedUris.add(created)
            }
        }

        val openTarget = copiedUris.firstOrNull() ?: matchedPhotos.first().uri
        openPhotoInGallery(context, openTarget)

        val countMsg = matchedPhotos.size
        val savedNote = if (copiedUris.isNotEmpty()) {
            "Aur sabko 'Vash - $safeAlbumFolder' album mein save kar diya hai!"
        } else {
            "Gallery mein open kar diya hai!"
        }
        Log.i(TAG, "✅ Smart Gallery finished: scanned=$actualScanned matched=$countMsg copied=${copiedUris.size} failedBatches=$failedBatches album='$albumRelPath'")
        return@withContext "$callName, $actualScanned photos scan karke '$query' wali $countMsg photos mil gayi. $savedNote"
    }

    private fun buildLabeledCollageBase64(bitmaps: List<Bitmap>): String? {
        if (bitmaps.isEmpty()) return null
        return try {
            val cols = minOf(COLS, bitmaps.size)
            val rows = (bitmaps.size + cols - 1) / cols
            val gap = 6
            val width = cols * TILE_SIZE + (cols + 1) * gap
            val height = rows * TILE_SIZE + (rows + 1) * gap

            val collage = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(collage)
            canvas.drawColor(Color.BLACK)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CC000000") }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFF3C64F")
                textSize = 44f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            bitmaps.forEachIndexed { idx, bmp ->
                val col = idx % cols
                val row = idx / cols
                val left = gap + col * (TILE_SIZE + gap)
                val top = gap + row * (TILE_SIZE + gap)
                val dst = Rect(left, top, left + TILE_SIZE, top + TILE_SIZE)

                // Center-crop source tile into square dst
                val srcSize = minOf(bmp.width, bmp.height)
                val srcLeft = (bmp.width - srcSize) / 2
                val srcTop = (bmp.height - srcSize) / 2
                val src = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
                canvas.drawBitmap(bmp, src, dst, null)

                // Draw bold index badge (0, 1, 2, ...) in top-left corner
                val badge = RectF(left + 6f, top + 6f, left + 56f, top + 56f)
                canvas.drawRoundRect(badge, 10f, 10f, bgPaint)
                canvas.drawText(idx.toString(), left + 18f, top + 46f, textPaint)
            }

            val baos = ByteArrayOutputStream()
            collage.compress(Bitmap.CompressFormat.JPEG, 72, baos)
            collage.recycle()
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "buildLabeledCollageBase64 failed: ${e.message}", e)
            null
        }
    }

    private suspend fun askGeminiLiveWhichTilesMatch(
        apiKey: String,
        query: String,
        tileCount: Int,
        collageBase64: String,
        batchIdx: Int
    ): List<Int>? {
        return try {
            val prompt = "This image is a collage grid of $tileCount separate photos. " +
                "Each photo has a bold yellow number badge in its top-left corner from 0 to ${tileCount - 1}. " +
                "Look carefully at EVERY numbered photo and identify which ones clearly show: \"$query\". " +
                "Reply with ONLY a JSON array of the matching numbers, for example [0, 2]. " +
                "If none match, reply with []."

            val raw = GeminiLiveClient.sendTurn(
                apiKey = apiKey,
                userText = prompt,
                systemPrompt = "You are a precise photo classifier. Output ONLY a JSON array of integer indices like [0, 2] or []. No extra words.",
                imageBase64 = collageBase64,
                imageMimeType = "image/jpeg",
                timeoutMs = 20_000L
            ).trim()

            Log.d(TAG, "🔍 Gallery batch #$batchIdx raw reply: '$raw'")
            if (raw.isBlank()) return null
            parseIndicesJson(raw, tileCount)
        } catch (e: Exception) {
            Log.e(TAG, "GeminiLive batch #$batchIdx error: ${e.message}")
            null
        }
    }

    private fun queryGalleryPhotos(context: Context, limit: Int): List<GalleryPhoto> {
        val result = mutableListOf<GalleryPhoto>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.RELATIVE_PATH
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val relPathCol = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                while (cursor.moveToNext() && result.size < limit) {
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) ?: "" else ""
                    if (relPath.contains("Vash - ", ignoreCase = true)) continue

                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "photo_$id.jpg"
                    val mime = cursor.getString(mimeCol) ?: "image/jpeg"
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(GalleryPhoto(id, uri, name, mime))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "queryGalleryPhotos error: ${e.message}", e)
        }
        return result
    }

    private fun loadThumbnailBitmap(context: Context, photo: GalleryPhoto): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    context.contentResolver.loadThumbnail(photo.uri, Size(TILE_SIZE, TILE_SIZE), null)
                } catch (_: Exception) {
                    decodeSampledBitmap(context, photo.uri, TILE_SIZE)
                }
            } else {
                decodeSampledBitmap(context, photo.uri, TILE_SIZE)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail load failed for ${photo.id}: ${e.message}")
            null
        }
    }

    private fun decodeSampledBitmap(context: Context, uri: Uri, reqSize: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        var inSampleSize = 1
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxDim / inSampleSize > reqSize * 2) {
            inSampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    private fun parseIndicesJson(rawText: String, maxExclusive: Int): List<Int> {
        val match = Regex("\\[[\\s\\d,]*\\]").find(rawText) ?: return emptyList()
        return try {
            val arr = JSONArray(match.value)
            val out = mutableListOf<Int>()
            for (i in 0 until arr.length()) {
                val idx = arr.optInt(i, -1)
                if (idx in 0 until maxExclusive && !out.contains(idx)) {
                    out.add(idx)
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun sanitizeAlbumName(query: String): String {
        val cleaned = query
            .replace(Regex("[^a-zA-Z0-9\\s_-]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(30)
        return cleaned.ifBlank { "Smart Album" }
    }

    private fun copyPhotoIntoAlbum(
        context: Context,
        photo: GalleryPhoto,
        albumRelPath: String,
        albumLabel: String
    ): Uri? {
        return try {
            val ext = photo.displayName.substringAfterLast('.', "jpg").ifBlank { "jpg" }
            val destName = "vash_${albumLabel.replace(" ", "_").lowercase()}_${photo.id}.$ext"

            val existsSelection = "${MediaStore.Images.Media.DISPLAY_NAME} = ?"
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                existsSelection,
                arrayOf(destName),
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val existingId = c.getLong(0)
                    return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, existingId)
                }
            }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, destName)
                put(MediaStore.Images.Media.MIME_TYPE, photo.mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, albumRelPath)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val destUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null

            context.contentResolver.openInputStream(photo.uri)?.use { input ->
                context.contentResolver.openOutputStream(destUri)?.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(destUri, values, null, null)
            }
            destUri
        } catch (e: Exception) {
            Log.e(TAG, "copyPhotoIntoAlbum failed for ${photo.id}: ${e.message}")
            null
        }
    }

    private fun openPhotoInGallery(context: Context, uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open gallery viewer: ${e.message}")
        }
    }
}
