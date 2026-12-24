package io.github.straptrace.app.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.Writer

/** Hands files to the Android Sharesheet. Only the app the user picks can read them. */
object ShareFiles {
    fun clear(context: Context) {
        folder(context).deleteRecursively()
    }

    fun intent(context: Context, name: String, text: String, image: Bitmap?, csv: ((Writer) -> Unit)?): Intent {
        clear(context)
        val folder = folder(context)
        folder.mkdirs()
        val files = mutableListOf<File>()
        if (image != null) {
            val file = File(folder, "$name.png")
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            files += file
        }
        if (csv != null) {
            val file = File(folder, "$name.csv")
            file.bufferedWriter().use { csv(it) }
            files += file
        }
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.share", it) }

        val send = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
        send.type = when {
            uris.size > 1 -> "*/*"
            image != null -> "image/png"
            csv != null -> "text/csv"
            else -> "text/plain"
        }
        if (text.isNotEmpty()) send.putExtra(Intent.EXTRA_TEXT, text)
        if (uris.size > 1) {
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        } else if (uris.size == 1) {
            send.putExtra(Intent.EXTRA_STREAM, uris.single())
        }
        if (uris.isNotEmpty()) {
            val clip = ClipData.newUri(context.contentResolver, "ECG recording", uris.first())
            for (uri in uris.drop(1)) clip.addItem(ClipData.Item(uri))
            send.clipData = clip
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share recording")
    }

    private fun folder(context: Context) = File(context.cacheDir, "share")
}
