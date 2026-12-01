package net.thunderbird.feature.diagnostics.internal.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import net.thunderbird.feature.diagnostics.internal.R

internal fun shareDiagnostics(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.diagnostics", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.diagnostics_internal_share_subject))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.diagnostics_internal_share_title))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}
