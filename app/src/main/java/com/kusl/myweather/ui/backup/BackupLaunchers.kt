package com.kusl.myweather.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.kusl.myweather.data.backup.SavedLocationBackupCodec
import com.kusl.myweather.ui.components.showToast
import com.kusl.myweather.ui.feedback.FeedbackCue
import com.kusl.myweather.ui.feedback.LocalWeatherFeedback

data class BackupLaunchers(val export: () -> Unit, val import: () -> Unit)

private val READABLE_TYPES = arrayOf(SavedLocationBackupCodec.MIME_TYPE, "text/plain", "application/octet-stream")

@Composable
fun rememberBackupLaunchers(viewModel: BackupViewModel, toasts: SnackbarHostState): BackupLaunchers {
    val feedback = LocalWeatherFeedback.current
    val create = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SavedLocationBackupCodec.MIME_TYPE),
    ) { uri -> uri?.let(viewModel::exportTo) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importFrom)
    }
    LaunchedEffect(viewModel, toasts, feedback) {
        viewModel.outcomes.collect { outcome ->
            feedback.perform(if (outcome.succeeded) FeedbackCue.BackupComplete else FeedbackCue.Warning)
            toasts.showToast(outcome.describe())
        }
    }
    return remember(viewModel, create, open) {
        BackupLaunchers(
            export = { create.launch(viewModel.suggestedFileName()) },
            import = { open.launch(READABLE_TYPES) },
        )
    }
}
