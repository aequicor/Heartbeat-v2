package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File

internal class AttachmentOpenFileProvider : FileProvider() {

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        require(mode == "r")
        return super.openFile(uri, mode)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Attachment previews are read-only")

    internal companion object {

        fun uriFor(context: Context, file: File): Uri =
            FileProvider.getUriForFile(context, "${context.packageName}.attachment-open", file)
    }
}
