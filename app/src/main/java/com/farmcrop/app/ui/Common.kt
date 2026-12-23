package com.farmcrop.app.ui

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.farmcrop.app.FarmCropApp
import com.farmcrop.app.data.Cloud
import com.farmcrop.app.data.CloudException
import com.farmcrop.app.data.ZONE
import com.farmcrop.app.data.instant
import com.farmcrop.app.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What an online screen shows: the data, or why it could not be read. */
class Load<T> {
    var data by mutableStateOf<T?>(null)
    var error by mutableStateOf<String?>(null)
    var turn by mutableIntStateOf(0)
        private set

    fun reload() {
        turn++
    }
}

fun message(e: Exception): String = when (e) {
    is CloudException -> t(e.message.orEmpty())
    is IOException -> t(Cloud.NO_INTERNET)
    else -> e.message ?: e.toString()
}

/** Loads when the screen opens, when a key changes, and on reload(). */
@Composable
fun <T> rememberLoad(vararg keys: Any?, load: suspend () -> T): Load<T> {
    val state = remember { Load<T>() }
    LaunchedEffect(state.turn, *keys) {
        try {
            state.data = load()
            state.error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.error = message(e)
        }
    }
    return state
}

/** Runs one save at a time and keeps its error for the screen to show. */
class Action(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = message(e)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun rememberAction(): Action {
    val scope = rememberCoroutineScope()
    return remember { Action(scope) }
}

@Composable
fun Screen(title: String, onBack: (() -> Unit)? = null, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) TextButton(onClick = onBack) { Text("← " + t("Back")) }
                Text(title, style = MaterialTheme.typography.headlineSmall)
            }
            content()
        }
    }
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 64.dp), enabled, shape = RoundedCornerShape(16.dp)) { Text(text, fontSize = 20.sp) }
}

@Composable
fun ErrorText(text: String?) {
    if (text != null) Text(text, color = MaterialTheme.colorScheme.error)
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp), content = content) }
}

@Composable
fun Input(label: String, value: String, number: Boolean = false, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                number && secret -> KeyboardType.NumberPassword
                secret -> KeyboardType.Password
                number -> KeyboardType.Decimal
                else -> KeyboardType.Text
            },
        ),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

/** A button that opens a list to choose from. */
@Composable
fun <T> Choice(label: String, options: List<T>, chosen: T?, name: (T) -> String, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(label + ": " + (chosen?.let(name) ?: t("Choose…"))) }
        DropdownMenu(open, { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = { open = false; onChoose(option) })
            }
        }
    }
}

@Composable
fun DayField(label: String, day: LocalDate, onChange: (LocalDate) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        DatePickerDialog(context, { _, y, m, d -> onChange(LocalDate.of(y, m + 1, d)) }, day.year, day.monthValue - 1, day.dayOfMonth).show()
    }) { Text("$label: $day") }
}

/** A photo by its saved path. Downloads it when it is not on this phone yet. */
@Composable
fun Photo(app: FarmCropApp, path: String?, name: String, size: Dp = 72.dp) {
    val file = rememberLoad(path) { path?.let { app.store.cloud.photo(it) } }.data
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)), Alignment.Center) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.secondaryContainer) {}
        if (file == null) Text(name.take(1), fontSize = 28.sp) else AsyncImage(file, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Asks for a PIN; onRight runs when check accepts it. */
@Composable
fun PinDialog(title: String, check: (String) -> Boolean, onCancel: () -> Unit, onRight: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column {
                Input("PIN", pin, number = true, secret = true) { pin = it; wrong = false }
                if (wrong) ErrorText(t("Wrong PIN."))
            }
        },
        confirmButton = { TextButton({ if (check(pin)) onRight() else { wrong = true; pin = "" } }) { Text("OK") } },
        dismissButton = { TextButton(onCancel) { Text(t("Cancel")) } },
    )
}

private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
fun time(at: String?): String = if (at == null) "–" else instant(at).atZone(ZONE).format(TIME)
fun dayOf(at: String): String = instant(at).atZone(ZONE).toLocalDate().toString()
fun hours(minutes: Int): String = "%d:%02d".format(Locale.ENGLISH, minutes / 60, minutes % 60)
fun peso(centavos: Long): String = "₱" + String.format(Locale.ENGLISH, "%,.2f", BigDecimal(centavos).movePointLeft(2))
fun amount(value: Double?): String = if (value == null) "" else BigDecimal(value.toString()).stripTrailingZeros().toPlainString()

/** "1,234.50" to 123450; null when it is not an amount. */
fun centavos(pesos: String): Long? = try {
    BigDecimal(pesos.replace(",", "").trim()).movePointRight(2).longValueExact().takeIf { it >= 0 }
} catch (_: ArithmeticException) {
    null
} catch (_: NumberFormatException) {
    null
}

/** Opens Android's share sheet. The file must be in [sharedFile]'s folder. */
fun share(context: Context, file: File, type: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, file.name))
}

fun sharedFile(context: Context, name: String): File = File(context.cacheDir, "shared").apply { mkdirs() }.resolve(name)
