package net.thunderbird.feature.ai.internal.voice

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.core.content.ContextCompat
import net.thunderbird.components.ui.bolt.atom.button.ButtonIcon
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.feature.ai.internal.R

/**
 * Microphone button that transcribes speech with the Android recognizer and returns the text. The audio stays on the
 * device: only the transcript is used by the app.
 */
@Composable
internal fun VoiceInputButton(
    enabled: Boolean,
    onText: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val unavailable = stringResource(R.string.ai_internal_voice_unavailable)
    val emptyResult = stringResource(R.string.ai_internal_voice_empty_result)
    val permissionDenied = stringResource(R.string.ai_internal_voice_permission_denied)
    var isExplaining by remember { mutableStateOf(false) }

    val recognitionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        handleRecognitionResult(result, context, emptyResult, onText)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchRecognition(context, recognitionLauncher, unavailable)
        } else {
            Toast.makeText(context, permissionDenied, Toast.LENGTH_LONG).show()
        }
    }

    ButtonIcon(
        onClick = {
            if (context.hasRecordAudioPermission()) {
                launchRecognition(context, recognitionLauncher, unavailable)
            } else {
                isExplaining = true
            }
        },
        imageVector = ImageVector.vectorResource(R.drawable.ai_internal_ic_mic),
        enabled = enabled,
        contentDescription = stringResource(R.string.ai_internal_voice_mic),
        modifier = modifier.testTag(VoiceTestTags.MIC),
    )

    if (isExplaining) {
        VoicePermissionDialog(
            onAllow = {
                isExplaining = false
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = { isExplaining = false },
        )
    }
}

@Composable
private fun VoicePermissionDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = stringResource(R.string.ai_internal_voice_permission_title),
        text = stringResource(R.string.ai_internal_voice_permission_text),
        confirmText = stringResource(R.string.ai_internal_voice_permission_allow),
        onConfirmClick = onAllow,
        onDismissRequest = onDismiss,
        dismissText = stringResource(R.string.ai_internal_voice_permission_later),
        onDismissClick = onDismiss,
        modifier = Modifier.testTag(VoiceTestTags.PERMISSION_DIALOG),
    )
}

private fun handleRecognitionResult(
    result: ActivityResult,
    context: Context,
    emptyMessage: String,
    onText: (String) -> Unit,
) {
    val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
    when {
        result.resultCode == Activity.RESULT_OK && !text.isNullOrEmpty() -> onText(text)
        result.resultCode == Activity.RESULT_OK -> Toast.makeText(context, emptyMessage, Toast.LENGTH_SHORT).show()
    }
}

private fun launchRecognition(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
    unavailableMessage: String,
) {
    val intent = recognitionIntent(context)
    if (intent.resolveActivity(context.packageManager) == null) {
        Toast.makeText(context, unavailableMessage, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        launcher.launch(intent)
    } catch (expected: ActivityNotFoundException) {
        Toast.makeText(context, unavailableMessage, Toast.LENGTH_SHORT).show()
    }
}

private fun Context.hasRecordAudioPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun recognitionIntent(context: Context): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.ai_internal_voice_mic))
}

internal object VoiceTestTags {
    const val MIC = "VoiceMic"
    const val PERMISSION_DIALOG = "VoicePermissionDialog"
    const val CONFIRM_DIALOG = "VoiceConfirmDialog"
}

private const val LANGUAGE = "pt-BR"
