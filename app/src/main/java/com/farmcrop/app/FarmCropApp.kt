package com.farmcrop.app

import android.app.Application
import com.farmcrop.app.data.AppDatabase
import com.farmcrop.app.data.AppSettings
import com.farmcrop.app.data.Cloud
import com.farmcrop.app.data.Http
import com.farmcrop.app.data.Store
import com.farmcrop.app.data.SupabaseHttp
import com.farmcrop.app.farm.GpsReader
import kotlinx.coroutines.MainScope
import java.io.File

/** Holds the app-wide objects (database, settings, online login). */
class FarmCropApp : Application() {
    /** For saves that must finish even when the worker leaves the screen or it switches off. */
    val scope = MainScope()
    val settings: AppSettings by lazy { AppSettings(this) }
    val gps: GpsReader by lazy { GpsReader(this) }

    /** Tests put a pretend server here. */
    var http: Http = SupabaseHttp
    val store: Store by lazy {
        val database = AppDatabase.create(this)
        val photos = File(filesDir, "photos")
        Store(database, Cloud(this, database.outboxDao(), photos, http), photos) { UploadWorker.schedule(this) }
    }

    override fun onCreate() {
        super.onCreate()
        Texts.load(this, settings.filipino)
    }
}
