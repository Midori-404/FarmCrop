package com.farmcrop.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.farmcrop.app.data.DeviceMode
import com.farmcrop.app.farm.CheckReceiver
import com.farmcrop.app.ui.AdvanceScreen
import com.farmcrop.app.ui.BigButton
import com.farmcrop.app.ui.CheckScreen
import com.farmcrop.app.ui.ErrorText
import com.farmcrop.app.ui.FarmHome
import com.farmcrop.app.ui.Input
import com.farmcrop.app.ui.ManualScreen
import com.farmcrop.app.ui.OwnerHome
import com.farmcrop.app.ui.OwnerSection
import com.farmcrop.app.ui.PunchScreen
import com.farmcrop.app.ui.Screen
import com.farmcrop.app.ui.TasksScreen
import com.farmcrop.app.ui.rememberAction
import com.farmcrop.app.ui.theme.FarmCropTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FarmCropApp
        setContent {
            FarmCropTheme {
                val role = app.store.cloud.role.collectAsStateWithLifecycle().value
                var mode by remember { mutableStateOf(app.settings.deviceMode) }
                val ready = mode == DeviceMode.OWNER && role == "owner" || mode == DeviceMode.FARM && app.settings.hasPin
                when {
                    role == null -> SignInScreen(app)
                    !ready -> SetupScreen(app, role) { mode = app.settings.deviceMode }
                    else -> Main(app, mode!!)
                }
            }
        }
    }
}

/** Opened by the photo-check alarm, over the lock screen. It shows nothing but the check. */
class CheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FarmCropTheme { CheckScreen(application as FarmCropApp) { finish() } } }
    }
}

@Composable
private fun Main(app: FarmCropApp, mode: DeviceMode) {
    val nav = rememberNavController()
    // A second quick tap must not close the home screen too: that would leave an empty screen.
    val back: () -> Unit = { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    LaunchedEffect(Unit) {
        UploadWorker.scheduleRegular(app)
        while (true) {
            // While the app is open, changes made online appear within minutes.
            UploadWorker.schedule(app)
            CheckReceiver.schedule(app)
            delay(300_000)
        }
    }
    // The shared farm phone never stays in the owner area.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (mode == DeviceMode.FARM) nav.popBackStack("home", false) }

    NavHost(nav, startDestination = "home") {
        composable("home") {
            if (mode == DeviceMode.FARM) FarmHome(app, go) else OwnerHome(app, null, go)
        }
        composable("punch/{worker}") { PunchScreen(app, it.arguments!!.getString("worker")!!, back) }
        composable("manual") { ManualScreen(app, back) }
        composable("tasks") { TasksScreen(app, back) }
        composable("advance") { AdvanceScreen(app, back) }
        composable("check") { CheckScreen(app, back) }
        composable("owner") { OwnerHome(app, back, go) }
        composable("owner/{section}") { OwnerSection(app, it.arguments!!.getString("section")!!, back) }
    }
}

@Composable
private fun SignInScreen(app: FarmCropApp) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val action = rememberAction()
    Screen("FarmCrop") {
        Text(t("Sign in once on this phone."))
        Input(t("Email"), email) { email = it }
        Input(t("Password"), password, secret = true) { password = it }
        ErrorText(action.error)
        BigButton(if (action.busy) t("Signing in…") else t("Sign in"), !action.busy && email.isNotBlank() && password.isNotEmpty()) {
            action.run { app.store.cloud.signIn(email, password)?.let { action.error = t(it) } }
        }
        LanguageButton(app)
        Text(t("Version {0}", BuildConfig.VERSION_NAME))
    }
}

/** First launch: farm phone or owner phone. The farm phone gets an owner PIN. */
@Composable
private fun SetupScreen(app: FarmCropApp, role: String, onDone: () -> Unit) {
    // The farm login can only be used on a farm phone.
    var farm by remember { mutableStateOf(role == "farm") }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    Screen(t("Set up this phone")) {
        if (!farm) {
            BigButton(t("Farm phone – shared by the workers")) { farm = true }
            BigButton(t("Owner phone – only for me")) {
                app.settings.deviceMode = DeviceMode.OWNER
                onDone()
            }
        } else {
            Text(t("Choose an owner PIN. It protects the owner area on this phone."))
            Input(t("Owner PIN (4 to 8 numbers)"), pin, number = true, secret = true) { pin = it }
            Input(t("The same PIN again"), again, number = true, secret = true) { again = it }
            if (again.isNotEmpty() && again != pin) ErrorText(t("The PINs are not the same."))
            BigButton(t("Save"), Regex("\\d{4,8}").matches(pin) && pin == again) {
                app.settings.setPin(pin)
                app.settings.deviceMode = DeviceMode.FARM
                onDone()
            }
        }
    }
}

@Composable
fun LanguageButton(app: FarmCropApp) {
    TextButton(onClick = {
        app.settings.filipino = !app.settings.filipino
        Texts.filipino = app.settings.filipino
    }) { Text(if (Texts.filipino) "English" else "Filipino") }
}

@Composable
fun UpdateBanner() {
    var update by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { update = findUpdate() }
    update?.let { version ->
        Column {
            Text(t("Update available: {0}", version))
            TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE))) }) { Text(t("Download")) }
        }
    }
}
