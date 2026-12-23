package com.riellabs.sendly

// Where caught files land (like LocalSend's Receive settings): one destination, Download/Sendly
// or a folder the user picked (Android's folder picker, remembered with a lasting permission), and a
// "media to gallery" switch (on by default) that sends photos and videos to Pictures / Movies › Sendly instead.
// No "all files" permission either way.
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.BufferedOutputStream
import java.io.OutputStream

object Saver {
    fun mimeOf(name: String, given: String? = null): String {
        if (!given.isNullOrBlank() && given != "application/octet-stream") return given
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
    fun clean(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifBlank { "file" }.take(150)

    // ---- the folder the user picked (null = automatic)
    private fun prefs(c: Context) = c.getSharedPreferences("saver", Context.MODE_PRIVATE)
    fun tree(c: Context): Uri? {
        val u = prefs(c).getString("tree", null)?.let(Uri::parse) ?: return null
        return u.takeIf { t -> c.contentResolver.persistedUriPermissions.any { it.uri == t && it.isWritePermission } }
    }
    fun setTree(c: Context, u: Uri?) {
        val cr = c.contentResolver
        tree(c)?.let { old -> if (old != u) try { cr.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {} }
        if (u == null) { prefs(c).edit().remove("tree").apply(); return }
        cr.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs(c).edit().putString("tree", u.toString()).apply()
    }
    fun gallery(c: Context) = prefs(c).getBoolean("gallery", true)
    fun setGallery(c: Context, on: Boolean) = prefs(c).edit().putBoolean("gallery", on).apply()
    /** "Download › Sendly", "Documents/Shared", "SD card"… for the screen */
    fun where(c: Context): String {
        val t = tree(c) ?: return "Download › Sendly"
        val id = try { DocumentsContract.getTreeDocumentId(t) } catch (_: Exception) { return "your folder" }
        val vol = id.substringBefore(':'); val path = id.substringAfter(':', "")
        val root = if (vol == "primary") "Phone" else "SD card"
        return if (path.isBlank()) root else path
    }

    fun open(c: Context, rawName: String, mime0: String?, folder: String = "Sendly"): Triple<Uri, OutputStream, String> {
        val name = clean(rawName)
        val mime = mimeOf(name, mime0)
        val toGallery = gallery(c) && (mime.startsWith("image/") || mime.startsWith("video/"))
        if (!toGallery) tree(c)?.let { t -> try { return openInTree(c, t, name, mime, folder) } catch (_: Exception) { } }   // picked folder gone? Download › Sendly
        if (android.os.Build.VERSION.SDK_INT < 29) {
            val root = when {
                toGallery && mime.startsWith("image/") -> Environment.DIRECTORY_PICTURES
                toGallery -> Environment.DIRECTORY_MOVIES
                else -> Environment.DIRECTORY_DOWNLOADS
            }
            @Suppress("DEPRECATION") val dirF = java.io.File(Environment.getExternalStoragePublicDirectory(root), folder).apply { mkdirs() }
            var f = java.io.File(dirF, name); var k = 2
            while (f.exists()) { val dot = name.lastIndexOf('.'); f = java.io.File(dirF, if (dot > 0) name.substring(0, dot) + " ($k)" + name.substring(dot) else "$name ($k)"); k++ }
            return Triple(Uri.fromFile(f), BufferedOutputStream(java.io.FileOutputStream(f), 256 * 1024), mime)
        }
        val (coll, dir) = when {
            toGallery && mime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
            toGallery -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS
        }
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/$folder")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val u = c.contentResolver.insert(coll, v) ?: throw IllegalStateException("phone storage said no")
        val o = c.contentResolver.openOutputStream(u) ?: throw IllegalStateException("phone storage said no")
        return Triple(u, BufferedOutputStream(o, 256 * 1024), mime)
    }

    /** a new file in the picked folder; party albums still get their own sub-folder ("Sendly/Party" → "Party") */
    private fun openInTree(c: Context, t: Uri, name: String, mime: String, folder: String): Triple<Uri, OutputStream, String> {
        val cr = c.contentResolver
        var dir = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
        folder.removePrefix("Sendly").trim('/').split('/').filter { it.isNotBlank() }.forEach { sub -> dir = childDir(c, t, dir, sub) }
        val u = DocumentsContract.createDocument(cr, dir, mime, name) ?: throw IllegalStateException("folder said no")
        val o = cr.openOutputStream(u) ?: throw IllegalStateException("folder said no")
        return Triple(u, BufferedOutputStream(o, 256 * 1024), mime)
    }
    private fun childDir(c: Context, t: Uri, parent: Uri, sub: String): Uri {
        val cr = c.contentResolver
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(t, DocumentsContract.getDocumentId(parent))
        cr.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { q ->
            while (q.moveToNext()) if (q.getString(1) == sub && q.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR)
                return DocumentsContract.buildDocumentUriUsingTree(t, q.getString(0))
        }
        return DocumentsContract.createDocument(cr, parent, DocumentsContract.Document.MIME_TYPE_DIR, sub) ?: throw IllegalStateException("folder said no")
    }

    private fun media(u: Uri) = u.authority == MediaStore.AUTHORITY
    fun finish(c: Context, u: Uri) {
        if (u.scheme == "file") { try { android.media.MediaScannerConnection.scanFile(c, arrayOf(u.path), null, null) } catch (_: Exception) {}; return }
        if (media(u)) c.contentResolver.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) }
    fun drop(c: Context, u: Uri) { try { if (u.scheme == "file") u.path?.let { java.io.File(it).delete() } else if (media(u)) c.contentResolver.delete(u, null, null) else DocumentsContract.deleteDocument(c.contentResolver, u) } catch (_: Exception) {} }
}
