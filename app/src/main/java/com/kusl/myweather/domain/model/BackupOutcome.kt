package com.kusl.myweather.domain.model

sealed interface BackupOutcome

sealed interface ExportOutcome : BackupOutcome {
    data class Exported(val count: Int) : ExportOutcome
    data object NothingToExport : ExportOutcome
    data class Failed(val reason: String) : ExportOutcome
}

sealed interface ImportOutcome : BackupOutcome {
    data class Imported(val added: Int, val alreadyPresent: Int, val skipped: Int) : ImportOutcome
    data class Rejected(val reason: String) : ImportOutcome
    data class Failed(val reason: String) : ImportOutcome
}
