package com.farmcrop.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.farmcrop.app.FarmCropApp
import com.farmcrop.app.farm.shrinkPhoto
import com.farmcrop.app.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Asks once for the camera, GPS and notifications. Records made without GPS are flagged, not blocked. */
@Composable
fun AskPermissions() {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        val wanted = listOfNotNull(
            Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 },
        ).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) ask.launch(wanted.toTypedArray())
    }
}

/** Live camera only, never the gallery. The small photo is saved at `path` before onPhoto runs. */
@Composable
fun LiveCamera(app: FarmCropApp, button: String, face: Boolean, enabled: Boolean = true, path: () -> String, onPhoto: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember { PreviewView(context) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    var front by remember { mutableStateOf(face) }
    var ready by remember { mutableStateOf(false) }
    var taking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var taken by remember { mutableStateOf<File?>(null) }
    val problem = t("The camera cannot be opened. Allow it in the phone's settings, or use the manual log.")
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; if (!it) error = problem }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }

    DisposableEffect(front, allowed) {
        var provider: ProcessCameraProvider? = null
        var closed = false
        if (allowed) {
            val starting = ProcessCameraProvider.getInstance(context)
            starting.addListener({
                if (!closed) try {
                    val cameras = starting.get()
                    provider = cameras
                    val wanted = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    val other = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    cameras.unbindAll()
                    cameras.bindToLifecycle(
                        owner, if (cameras.hasCamera(wanted)) wanted else other,
                        Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }, capture,
                    )
                    ready = true
                } catch (_: Exception) {
                    error = problem
                }
            }, ContextCompat.getMainExecutor(context))
        }
        onDispose {
            closed = true
            ready = false
            provider?.unbindAll()
        }
    }
    LaunchedEffect(taken) {
        val file = taken ?: return@LaunchedEffect
        try {
            val saved = path()
            withContext(Dispatchers.IO) { shrinkPhoto(file, File(app.store.photos, saved)) }
            onPhoto(saved)
        } catch (e: java.io.IOException) {
            error = t("This photo cannot be read.")
        }
        taken = null
        taking = false
    }

    AndroidView({ preview }, Modifier.fillMaxWidth().height(360.dp))
    ErrorText(error)
    BigButton(button, enabled && ready && !taking) {
        taking = true
        val file = File.createTempFile("camera", ".jpg", context.cacheDir)
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    taken = file
                }

                override fun onError(e: ImageCaptureException) {
                    taking = false
                    error = t("This photo cannot be read.")
                }
            },
        )
    }
    TextButton({ front = !front }) { Text(t("Switch camera")) }
}
