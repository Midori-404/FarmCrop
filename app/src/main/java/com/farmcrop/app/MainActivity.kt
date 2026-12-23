package com.farmcrop.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.farmcrop.app.data.newId
import com.farmcrop.app.ui.theme.FarmCropTheme
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FarmCropApp
        setContent {
            FarmCropTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val role = app.cloud.role.collectAsStateWithLifecycle().value
                        Text("FarmCrop", style = MaterialTheme.typography.headlineLarge)
                        if (role == null) SignInScreen(app) else HomeScreen(app, role)
                        Text("Version ${BuildConfig.VERSION_NAME}")
                    }
                }
            }
        }
    }
}

@Composable
private fun SignInScreen(app: FarmCropApp) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Text("Sign in once on this phone.")
    OutlinedTextField(
        value = email,
        onValueChange = { email = it },
        label = { Text("Email") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(
        enabled = !busy && email.isNotBlank() && password.isNotEmpty(),
        onClick = {
            scope.launch {
                busy = true
                error = app.cloud.signIn(email, password)
                busy = false
            }
        },
    ) { Text(if (busy) "Signing in…" else "Sign in") }
}

@Composable
private fun HomeScreen(app: FarmCropApp, role: String) {
    val outbox = remember { app.database.outboxDao() }
    val waiting by remember { outbox.observeCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val error by remember { outbox.observeError() }.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()

    // On opening the app and after each sign-in.
    LaunchedEffect(Unit) { UploadWorker.schedule(app) }

    Text("Signed in as ${if (role == "owner") "Owner" else "Farm"}")
    Text(
        if (waiting == 0) "Everything is uploaded" else "$waiting waiting to upload",
        style = MaterialTheme.typography.titleLarge,
    )
    error?.let { Text("Not accepted online. $it", color = MaterialTheme.colorScheme.error) }
    // Only for trying out offline uploads in Phase 1; time in/out replaces it in Phase 4.
    Button(
        onClick = {
            scope.launch {
                app.queueUpload(
                    "test_notes",
                    JSONObject()
                        .put("id", newId())
                        .put("note", "Test from ${Build.MODEL}")
                        .put("created_at", Instant.now().toString()),
                )
            }
        },
    ) { Text("Save a test note") }
    TextButton(onClick = { app.cloud.signOut() }) { Text("Sign out") }
}
