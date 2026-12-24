package com.farmcrop.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.farmcrop.app.data.json
import kotlinx.serialization.decodeFromString

/** English / Filipino. Screens redraw by themselves when the language changes. */
object Texts {
    var filipino by mutableStateOf(false)
    private var dictionary: Map<String, String> = emptyMap()

    fun load(context: Context, filipino: Boolean) {
        // The website uses the same file: i18n/fil.json
        dictionary = json.decodeFromString(context.assets.open("fil.json").bufferedReader().use { it.readText() })
        this.filipino = filipino
    }

    fun find(english: String): String = (if (filipino) dictionary[english] else null) ?: english
}

/** English text in, chosen language out. {0}, {1}… are filled with args. */
fun t(english: String, vararg args: Any?): String =
    Regex("\\{(\\d)\\}").replace(Texts.find(english)) { (args.getOrNull(it.groupValues[1].toInt()) ?: it.value).toString() }

/** Flags are stored in English, joined with "; ". */
fun tFlags(flags: String?): String = flags.orEmpty().split("; ").joinToString("; ") { t(it) }
