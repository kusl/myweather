package com.kusl.myweather.data.backup

import android.content.ContentResolver
import android.net.Uri
import com.kusl.myweather.core.Telemetry
import com.kusl.myweather.core.attempt
import com.kusl.myweather.domain.model.ExportOutcome
import com.kusl.myweather.domain.model.ImportOutcome
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class BackupFileGateway(
    private val resolver: ContentResolver,
    private val service: SavedLocationBackupService,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    fun suggestedFileName(): String = service.fileName()

    suspend fun exportTo(uri: Uri): ExportOutcome = withContext(io) {
        attempt {
            val snapshot = service.snapshot()
            val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("The file couldn't be opened.")
            stream.use { it.write(snapshot.json.toByteArray(Charsets.UTF_8)) }
            if (snapshot.count == 0) ExportOutcome.NothingToExport else ExportOutcome.Exported(snapshot.count)
        }.getOrElse {
            Telemetry.e("Backup", "export failed", it)
            ExportOutcome.Failed("The file couldn't be written.")
        }
    }

    suspend fun importFrom(uri: Uri): ImportOutcome = withContext(io) {
        attempt {
            val stream = resolver.openInputStream(uri) ?: throw IOException("The file couldn't be opened.")
            val bytes = stream.use { it.readNBytes(MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) {
                ImportOutcome.Rejected("That file is too large to be a locations backup.")
            } else {
                service.import(bytes.toString(Charsets.UTF_8))
            }
        }.getOrElse {
            Telemetry.e("Backup", "import failed", it)
            ImportOutcome.Failed("The file couldn't be read.")
        }
    }

    private companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
    }
}
