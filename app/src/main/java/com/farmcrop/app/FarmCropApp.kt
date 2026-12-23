package com.farmcrop.app

import android.app.Application
import com.farmcrop.app.data.AppDatabase
import com.farmcrop.app.data.AppSettings
import com.farmcrop.app.data.Cloud
import com.farmcrop.app.data.OutboxItem
import org.json.JSONObject

/** Holds the app-wide objects (database, settings, online login). */
class FarmCropApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val settings: AppSettings by lazy { AppSettings(this) }
    val cloud: Cloud by lazy { Cloud(this, database.outboxDao()) }

    /** Keeps the record on the phone and sends it as soon as there is internet. It must have an "id". */
    suspend fun queueUpload(tableName: String, record: JSONObject) {
        database.outboxDao().add(OutboxItem(tableName = tableName, json = record.toString()))
        UploadWorker.schedule(this)
    }
}
