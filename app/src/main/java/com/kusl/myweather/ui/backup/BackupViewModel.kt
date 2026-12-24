package com.kusl.myweather.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kusl.myweather.data.backup.BackupFileGateway
import com.kusl.myweather.domain.model.BackupOutcome
import com.kusl.myweather.domain.model.ExportOutcome
import com.kusl.myweather.domain.model.ImportOutcome
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class BackupViewModel(private val gateway: BackupFileGateway) : ViewModel() {

    private val _outcomes = MutableSharedFlow<BackupOutcome>(extraBufferCapacity = 4)
    val outcomes: SharedFlow<BackupOutcome> = _outcomes.asSharedFlow()

    fun suggestedFileName(): String = gateway.suggestedFileName()

    fun exportTo(uri: Uri) {
        viewModelScope.launch { _outcomes.emit(gateway.exportTo(uri)) }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch { _outcomes.emit(gateway.importFrom(uri)) }
    }
}

val BackupOutcome.succeeded: Boolean
    get() = this is ExportOutcome.Exported || this is ImportOutcome.Imported

fun BackupOutcome.describe(): String = when (this) {
    is ExportOutcome.Exported -> "Exported ${places(count)}."
    ExportOutcome.NothingToExport -> "There are no saved locations to export yet."
    is ExportOutcome.Failed -> "Export didn't work. $reason"
    is ImportOutcome.Imported -> listOfNotNull(
        if (added > 0) "Added ${places(added)}." else "Nothing new to add.",
        alreadyPresent.takeIf { it > 0 }?.let { "$it already saved." },
        skipped.takeIf { it > 0 }?.let { "$it skipped because the entry was incomplete." },
    ).joinToString(" ")
    is ImportOutcome.Rejected -> reason
    is ImportOutcome.Failed -> "Import didn't work. $reason"
}

private fun places(count: Int) = if (count == 1) "1 location" else "$count locations"
