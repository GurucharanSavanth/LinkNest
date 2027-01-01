package com.linknest.app.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.net.toUri
import com.linknest.app.MainActivity
import com.linknest.app.R
import com.linknest.core.data.usecase.HandleIncomingShareUseCase
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Forwards one shared URL to Add Website. Theme.NoDisplay requires finish() before onCreate returns. */
@AndroidEntryPoint
class ShareEntryActivity : ComponentActivity() {
    @Inject
    lateinit var handleIncomingShare: HandleIncomingShareUseCase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingShare.invoke(extractSharedText(intent)).fold(
            onSuccess = { openAddWebsite(it.normalizedUrl) },
            onFailure = { Toast.makeText(this, it.message ?: getString(R.string.share_missing), Toast.LENGTH_LONG).show() },
        )
        finish()
    }

    private fun extractSharedText(intent: Intent?): String {
        if (intent?.action != Intent.ACTION_SEND) return ""
        val extraText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (extraText.isNotBlank()) return extraText
        return intent.clipData
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.text // Not coerceToText: it would read a whole shared file on the main thread.
            ?.toString()
            ?.trim()
            .orEmpty()
    }

    private fun openAddWebsite(normalizedUrl: String) {
        startActivity(
            Intent(
                Intent.ACTION_VIEW,
                "linknest://add?url=${Uri.encode(normalizedUrl)}".toUri(),
                this,
                MainActivity::class.java,
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                `package` = packageName
            },
        )
    }
}
