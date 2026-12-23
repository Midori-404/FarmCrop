package com.farmcrop.app

import android.app.Application
import com.farmcrop.app.data.AppDatabase
import com.farmcrop.app.data.AppSettings

/** Holds the app-wide objects (database, settings). */
class FarmCropApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val settings: AppSettings by lazy { AppSettings(this) }
}
