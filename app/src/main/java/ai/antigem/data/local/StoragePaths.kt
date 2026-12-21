package ai.antigem.data.local

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract

/**
 * File paths for what the system picker returns: folders and files on the phone's own storage and SD cards. Scripts
 * (backups) and the chroot get these paths; other providers (cloud drives, other apps) have no path and give null.
 */
object StoragePaths {
    private const val EXTERNAL = "com.android.externalstorage.documents"
    private const val DOWNLOADS = "com.android.providers.downloads.documents"

    /** The phone's main shared storage, /storage/emulated/<user>. */
    val primary: String
        get() = runCatching {
            @Suppress("DEPRECATION")
            Environment.getExternalStorageDirectory().absolutePath
        }.getOrNull()?.trimEnd('/') ?: "/storage/emulated/0"

    /** Where backups are saved unless the user picks another folder. */
    val defaultBackupDir: String get() = "$primary/Download/Antigem/backups"

    /** The path of a folder picked with OpenDocumentTree (null: not on the phone's storage). */
    fun treeUriToPath(uri: Uri): String? {
        val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        return idToPath(uri.authority, id)
    }

    /** The path of a file picked with GetContent / OpenDocument (null: not on the phone's storage). */
    fun documentUriToPath(uri: Uri): String? {
        if (uri.scheme == "file") return uri.path
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        return idToPath(uri.authority, id)
    }

    private fun idToPath(authority: String?, id: String): String? = when (authority) {
        EXTERNAL -> {
            val volume = id.substringBefore(':')
            val rel = id.substringAfter(':', "").trim('/')
            val root = when (volume) {
                "primary" -> primary
                "home" -> "$primary/Documents"
                else -> "/storage/$volume"
            }
            if (rel.isEmpty()) root else "$root/$rel"
        }
        DOWNLOADS -> when {
            id.startsWith("raw:") -> id.removePrefix("raw:")
            id == "downloads" -> "$primary/Download"
            else -> null
        }
        else -> null
    }

    /** Where the folder picker opens for [path] (main storage only, else null: the picker's own start). */
    fun initialUri(path: String): Uri? {
        val p = path.trimEnd('/')
        val rel = when {
            p == primary || p == "/sdcard" -> ""
            p.startsWith("$primary/") -> p.removePrefix("$primary/")
            p.startsWith("/sdcard/") -> p.removePrefix("/sdcard/")
            else -> return null
        }
        return runCatching { DocumentsContract.buildDocumentUri(EXTERNAL, "primary:$rel") }.getOrNull()
    }

    /** True when [path] is inside a git repository (checks .git in the folder and its parents). */
    fun isGitRepo(path: String): Boolean {
        var dir = runCatching { java.io.File(path.trim()) }.getOrNull() ?: return false
        while (true) {
            if (java.io.File(dir, ".git").exists()) return true
            dir = dir.parentFile ?: return false
        }
    }

    /** [path] as the user sees it in the Files app: "Download/Antigem/backups" on main storage, else the path. */
    fun shortPath(path: String): String {
        val p = path.trimEnd('/')
        return when {
            p.startsWith("$primary/") -> p.removePrefix("$primary/")
            p.startsWith("/sdcard/") -> p.removePrefix("/sdcard/")
            else -> p
        }
    }
}
