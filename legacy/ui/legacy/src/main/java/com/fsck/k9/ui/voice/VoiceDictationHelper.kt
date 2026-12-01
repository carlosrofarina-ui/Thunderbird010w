package com.fsck.k9.ui.voice

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.fsck.k9.ui.R
import java.util.function.Consumer
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Dictates text into the composer with the Android speech recognizer. The audio stays on the device; only the
 * transcript is inserted in the message. Create it in `onCreate` (it registers activity result launchers) and call
 * [start] when the user taps the microphone.
 */
class VoiceDictationHelper(
    private val activity: AppCompatActivity,
    private val onText: Consumer<String>,
) {
    private val recognitionLauncher: ActivityResultLauncher<Intent> = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val text = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
        when {
            result.resultCode == Activity.RESULT_OK && !text.isNullOrEmpty() -> onText.accept(text)
            result.resultCode == Activity.RESULT_OK -> toast(R.string.voice_dictation_empty)
        }
    }

    private val permissionLauncher: ActivityResultLauncher<String> = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            recognize()
        } else {
            toast(R.string.voice_dictation_permission_denied)
        }
    }

    fun start() {
        if (activity.isFinishing || activity.isDestroyed) return

        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            recognize()
        } else {
            explainPermission()
        }
    }

    private fun explainPermission() {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.voice_dictation_permission_title)
            .setMessage(R.string.voice_dictation_permission_text)
            .setPositiveButton(R.string.voice_dictation_permission_allow) { _, _ ->
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            .setNegativeButton(R.string.voice_dictation_permission_later, null)
            .show()
    }

    private fun recognize() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, activity.getString(R.string.voice_dictation_action))
        }
        if (intent.resolveActivity(activity.packageManager) == null) {
            toast(R.string.voice_dictation_unavailable)
            return
        }
        try {
            recognitionLauncher.launch(intent)
        } catch (expected: ActivityNotFoundException) {
            toast(R.string.voice_dictation_unavailable)
        }
    }

    private fun toast(@StringRes message: Int) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val LANGUAGE = "pt-BR"
    }
}
