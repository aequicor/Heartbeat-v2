package io.github.aequicor.heartbeat.shell.ui.links

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberOpenPlatform(): OpenPlatform {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidOpenPlatform(context) }
}

@Suppress("InjectDispatcher") // Platform adapter created by the Compose entry point; there is no DI container here.
private class AndroidOpenPlatform(private val context: Context) : OpenPlatform {

    override fun website(url: String): OpenPreview? = secureWebsite(url) { address, action ->
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE)
        launch(intent, action)
    }

    override suspend fun file(file: ExternalFile): OpenPreview? {
        if (file.revealOnly) return null
        val uri = Uri.parse(file.location)
        require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank())
        require(!uri.authority.orEmpty().unsafeDisplay() && !uri.path.orEmpty().unsafeDisplay())
        val content = inspect(file, uri)
        return OpenPreview(
            name = content.name,
            location = uri.buildUpon().clearQuery().fragment(null).build().toString(),
            detail = "${content.type} · ${displaySize(content.size)}",
            text = content.sample,
        ) { action ->
            // A provider may replace a document while the user is deciding.
            check(content == inspect(file, uri))
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, content.type)
                clipData = ClipData.newRawUri(content.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            launch(intent, action)
        }
    }

    private suspend fun inspect(file: ExternalFile, uri: Uri): Document = runInterruptible(Dispatchers.IO) {
        val resolver = context.contentResolver
        val (name, size) = resolver.documentInfo(uri, file.name)
        require(name.isNotBlank() && !name.unsafeDisplay() && !file.name.unsafeDisplay())
        val type = resolver.getType(uri)?.substringBefore(';')?.trim()?.lowercase()
            ?: file.mimeType?.substringBefore(';')?.trim()?.lowercase() ?: "application/octet-stream"
        require(MimeType.matches(type))
        require(type != "inode/directory" && type != "vnd.android.document/directory")
        val prefix = resolver.prefix(uri)
        require(!restrictedFile(name, type, prefix) && !restrictedFile(file.name, file.mimeType, prefix))
        require(!restrictedFile(uri.lastPathSegment.orEmpty(), type, prefix))
        Document(name, type, size, prefix.textSample())
    }

    private suspend fun launch(intent: Intent, action: OpenAction) = withContext(Dispatchers.Main.immediate) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val outgoing = when (action) {
            OpenAction.Default -> intent
            OpenAction.Choose -> Intent.createChooser(intent, "Открыть с помощью")
            OpenAction.Reveal -> throw UnsupportedOperationException("Показ в папке недоступен")
        }
        context.startActivity(outgoing.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private data class Document(val name: String, val type: String, val size: Long, val sample: String?)
}

private fun ContentResolver.documentInfo(uri: Uri, fallback: String): Pair<String, Long> {
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    return query(uri, projection, null, null, null)?.use { cursor ->
        check(cursor.moveToFirst())
        val label = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val bytes = cursor.getColumnIndex(OpenableColumns.SIZE)
        val title = if (label >= 0) cursor.getString(label) else null
        val length = if (bytes >= 0 && !cursor.isNull(bytes)) cursor.getLong(bytes) else -1L
        (title?.takeIf(String::isNotBlank) ?: fallback) to length
    } ?: (fallback to -1L)
}

private fun ContentResolver.prefix(uri: Uri): ByteArray =
    checkNotNull(openInputStream(uri)).use { input ->
        val bytes = ByteArray(PreviewBytes)
        var count = 0
        while (count < bytes.size) {
            val read = input.read(bytes, count, bytes.size - count)
            if (read <= 0) break
            count += read
        }
        bytes.copyOf(count)
    }

private const val PreviewBytes = 4096
private val MimeType = Regex("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+")
