package com.farncrop.app

import android.app.Application
import com.farncrop.app.data.AppDatabase
import com.farncrop.app.data.AppSettings

/** Holds the app-wide objects (database, settings). */
class FarnCropApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val settings: AppSettings by lazy { AppSettings(this) }
}
