package studio.hypertext.curfew.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkin.PlaceQr
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** What the scanner says after a read; kept here so tests and screenshots share the words. */
internal object PlaceScanCopy {
    const val WRONG_CODE = "That's a different code."
    const val SAVE_FAILED = "Couldn't save that. Try scanning again."
    const val CAMERA_FAILED = "Couldn't open the camera. Try again."
}

/**
 * Full-screen camera that reads one place code. A code that is not this place's shakes the frame
 * and says so, then the camera keeps looking. [onScan] throws [IllegalArgumentException] for a
 * wrong code; any other failure keeps the screen open with a retry. The close icon calls [onClose],
 * which pops this destination with the standard back transition.
 */
@Composable
internal fun PlaceScanScreen(
    label: String,
    onScan: suspend (String) -> Unit,
    onClose: () -> Unit,
    hasCameraAccess: (() -> Boolean)? = null,
) {
    val context = LocalContext.current
    val checkCamera = { hasCameraAccess?.invoke() ?: cameraGranted(context) }
    var granted by remember { mutableStateOf(checkCamera()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var attempt by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val shakeSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) granted = checkCamera()
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val decoded: (String) -> Unit = { payload ->
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    onScan(payload)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: IllegalArgumentException) {
                    message = PlaceScanCopy.WRONG_CODE
                    shakeFrame(shake, shakeSpec)
                    attempt++
                } catch (_: Exception) {
                    message = PlaceScanCopy.SAVE_FAILED
                    attempt++
                } finally {
                    busy = false
                }
            }
        }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black).semantics { paneTitle = "Scan code" },
    ) {
        if (granted) {
            CameraCodePreview(
                attempt,
                label,
                onError = { message = PlaceScanCopy.CAMERA_FAILED },
                onDecoded = decoded,
                modifier = Modifier.fillMaxSize(),
            )
            ScanFrame(Modifier.align(Alignment.Center).graphicsLayer { translationX = shake.value })
        } else {
            CameraAccessPrompt(
                onAllow = { request.launch(Manifest.permission.CAMERA) },
                onSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
                    )
                },
                modifier = Modifier.align(Alignment.Center).windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
        ScanCaption(
            if (busy) "Checking…" else message ?: "Point the camera at your $label code.",
            error = message != null && !busy,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        FilledIconButton(
            onClick = onClose,
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = .45f),
                    contentColor = Color.White,
                ),
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
                    .padding(16.dp)
                    .size(48.dp),
        ) { Icon(painterResource(R.drawable.ic_close_24), contentDescription = "Close") }
    }
}

/** Shakes [offset] side to side once to show a rejected code without moving the camera feed. */
private suspend fun shakeFrame(
    offset: Animatable<Float, AnimationVector1D>,
    spec: FiniteAnimationSpec<Float>,
) {
    for (target in listOf(-28f, 24f, -16f, 10f, 0f)) offset.animateTo(target, spec)
}

/** Reads whether Curfew may use the camera right now. */
private fun cameraGranted(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** Rounded square that shows where to hold the code. */
@Composable
private fun ScanFrame(modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth(.72f)
            .widthIn(max = 360.dp)
            .aspectRatio(1f)
            .border(4.dp, Color.White, MaterialTheme.shapes.extraLarge),
    )
}

/** Instruction or result text on a dark scrim above the bottom inset. */
@Composable
private fun ScanCaption(
    text: String,
    error: Boolean,
    modifier: Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = if (error) MaterialTheme.colorScheme.errorContainer else Color.White,
        textAlign = TextAlign.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = .45f))
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ).padding(horizontal = 24.dp, vertical = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Shown in place of the camera until access is granted. */
@Composable
private fun CameraAccessPrompt(
    onAllow: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.padding(32.dp).widthIn(max = 360.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Curfew needs the camera to read your code. Pictures stay on this phone.",
            color = Color.White,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            ButtonLeadingIcon(R.drawable.ic_photo_camera_rounded)
            Text("Allow camera")
        }
        TextButton(onClick = onSettings) { Text("Camera settings", color = Color.White) }
    }
}

/**
 * Binds the back camera to [modifier]'s area and decodes frames until one holds a place code.
 * Each new [attempt] rebinds the camera so a rejected code does not stop scanning.
 */
@Composable
private fun CameraCodePreview(
    attempt: Int,
    label: String,
    onError: () -> Unit,
    onDecoded: (String) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view =
        remember {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }
    val decoded by rememberUpdatedState(onDecoded)
    val failed by rememberUpdatedState(onError)
    DisposableEffect(owner, attempt) {
        var alive = true
        var provider: ProcessCameraProvider? = null
        val executor = Executors.newSingleThreadExecutor()
        val delivered = AtomicBoolean(false)
        val main = ContextCompat.getMainExecutor(context)
        val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(executor) { image ->
            try {
                if (!delivered.get()) {
                    val plane = image.planes[0]
                    val buffer = plane.buffer.duplicate()
                    val offset = buffer.position()
                    val pixels = ByteArray(image.width * image.height)
                    for (y in 0 until image.height) {
                        for (x in 0 until image.width) {
                            pixels[y * image.width + x] =
                                buffer.get(offset + y * plane.rowStride + x * plane.pixelStride)
                        }
                    }
                    PlaceQr
                        .decode(pixels, image.width, image.height)
                        ?.takeIf { delivered.compareAndSet(false, true) }
                        ?.let {
                            main.execute { if (alive) decoded(it) }
                        }
                }
            } catch (_: Exception) {
                if (delivered.compareAndSet(false, true)) main.execute { if (alive) failed() }
            } finally {
                image.close()
            }
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (alive) {
                try {
                    check(
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED,
                    )
                    provider = future.get()
                    provider!!.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (_: Exception) {
                    failed()
                }
            }
        }, main)
        onDispose {
            alive = false
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            executor.shutdown()
        }
    }
    AndroidView(
        factory = { view },
        modifier = modifier.semantics { contentDescription = "Camera preview for $label code" },
    )
}
