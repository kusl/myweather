package com.kusl.myweather.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kusl.myweather.core.TimeSource
import com.kusl.myweather.core.Uuid7Generator

internal object MigrationSql {
    const val CREATE_HTTP_CACHE =
        "CREATE TABLE IF NOT EXISTS `http_cache` (`cacheKey` TEXT NOT NULL, `url` TEXT NOT NULL, " +
            "`method` TEXT NOT NULL, `statusCode` INTEGER NOT NULL, `statusMessage` TEXT NOT NULL, " +
            "`contentType` TEXT, `body` TEXT NOT NULL, `etag` TEXT, `retrievedAtEpochMs` INTEGER NOT NULL, " +
            "`expiresAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`cacheKey`))"

    const val ADD_SOURCES = "ALTER TABLE `point_metadata` ADD COLUMN `sourcesJson` TEXT"
    const val EXPIRE_METADATA = "UPDATE `point_metadata` SET `expiresAtEpochMs` = 0"
    const val DROP_FORECASTS = "DELETE FROM `forecast_cache`"
    const val DROP_HTTP = "DELETE FROM `http_cache`"

    const val CREATE_SAVED =
        "CREATE TABLE IF NOT EXISTS `saved_location_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`uid` TEXT NOT NULL, `label` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
            "`createdAtEpochMs` INTEGER NOT NULL)"
    const val SELECT_SAVED =
        "SELECT `id`, `label`, `latitude`, `longitude`, `createdAtEpochMs` FROM `saved_location` " +
            "ORDER BY `createdAtEpochMs`, `id`"
    const val INSERT_SAVED =
        "INSERT INTO `saved_location_new` (`id`, `uid`, `label`, `latitude`, `longitude`, `createdAtEpochMs`) " +
            "VALUES (?, ?, ?, ?, ?, ?)"
    const val DROP_OLD_SAVED = "DROP TABLE `saved_location`"
    const val RENAME_SAVED = "ALTER TABLE `saved_location_new` RENAME TO `saved_location`"
    const val INDEX_SAVED =
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_location_uid` ON `saved_location` (`uid`)"
}

object Migrations {
    val FROM_1_TO_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(MigrationSql.CREATE_HTTP_CACHE)
        }
    }

    val FROM_2_TO_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(MigrationSql.ADD_SOURCES)
            db.execSQL(MigrationSql.EXPIRE_METADATA)
            db.execSQL(MigrationSql.DROP_FORECASTS)
            db.execSQL(MigrationSql.DROP_HTTP)
            db.execSQL(MigrationSql.CREATE_SAVED)
            copySavedLocations(db)
            db.execSQL(MigrationSql.DROP_OLD_SAVED)
            db.execSQL(MigrationSql.RENAME_SAVED)
            db.execSQL(MigrationSql.INDEX_SAVED)
        }
    }

    val ALL = arrayOf<Migration>(FROM_1_TO_2, FROM_2_TO_3)

    private fun copySavedLocations(db: SupportSQLiteDatabase) {
        var createdAt = 0L
        val ids = Uuid7Generator(clock = TimeSource { createdAt })
        val rows = db.query(MigrationSql.SELECT_SAVED)
        try {
            while (rows.moveToNext()) {
                createdAt = rows.getLong(4)
                db.execSQL(
                    MigrationSql.INSERT_SAVED,
                    arrayOf<Any>(
                        rows.getLong(0),
                        ids.next().toString(),
                        rows.getString(1),
                        rows.getDouble(2),
                        rows.getDouble(3),
                        createdAt,
                    ),
                )
            }
        } finally {
            rows.close()
        }
    }
}
