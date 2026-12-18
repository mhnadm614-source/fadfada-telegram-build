package com.fadfada.telegram

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private data class CameraLook(val id: String, val title: String, val matrix: FloatArray)

private fun cameraMatrix(saturation: Float = 1f, contrast: Float = 1f, brightness: Float = 0f, warmth: Float = 0f): FloatArray {
    val sr = (1f - saturation) * 0.213f
    val sg = (1f - saturation) * 0.715f
    val sb = (1f - saturation) * 0.072f
    val c = contrast
    val t = (1f - c) * 128f + brightness
    return floatArrayOf(
        (0.213f + sr) * c, (0.715f - 0.715f * saturation) * c, (0.072f - 0.072f * saturation) * c, 0f, t + warmth,
        (0.213f - 0.213f * saturation) * c, (0.715f + sg) * c, (0.072f - 0.072f * saturation) * c, 0f, t,
        (0.213f - 0.213f * saturation) * c, (0.715f - 0.715f * saturation) * c, (0.072f + sb) * c, 0f, t - warmth,
        0f, 0f, 0f, 1f, 0f
    )
}

private val cameraLooks = listOf(
    CameraLook("original", "طبيعي", cameraMatrix()),
    CameraLook("vivid", "حيوي", cameraMatrix(1.35f, 1.08f, 2f)),
    CameraLook("warm", "دافئ", cameraMatrix(1.12f, 1.03f, 2f, 13f)),
    CameraLook("cool", "بارد", cameraMatrix(1.08f, 1.04f, 1f, -12f)),
    CameraLook("mono", "أبيض وأسود", cameraMatrix(0f, 1.08f, 3f)),
    CameraLook("soft", "ناعم", cameraMatrix(0.92f, 0.92f, 8f)),
    CameraLook("film", "سينمائي", cameraMatrix(0.82f, 1.18f, -3f, 5f))
)

@Composable
fun CameraStudioDialog(onClose: () -> Unit, onSend: (Uri) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var boundCameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var capturedFile by remember { mutableStateOf<File?>(null) }
    val latestCapture by rememberUpdatedState(capturedFile)
    var selectedLook by remember { mutableStateOf(cameraLooks.first()) }
    var useSmartEnhance by remember { mutableStateOf(false) }
    var facingFront by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf("") }
    var capturing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(95)
            .build()
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPermission = it
    }

    LaunchedEffect(hasCameraPermission, facingFront, previewView) {
        val view = previewView
        if (hasCameraPermission && view != null && capturedFile == null) {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                runCatching {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                    val selector = if (facingFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                    boundCameraProvider = provider
                }.onFailure { captureError = "تعذر تشغيل الكاميرا: ${it.localizedMessage ?: "خطأ غير معروف"}" }
            }, ContextCompat.getMainExecutor(context))
        }
    }

    val sourceBitmap by produceState<Bitmap?>(initialValue = null, capturedFile) {
        value = capturedFile?.let { file ->
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(file.absolutePath)?.let { source ->
                    val maxSide = 1800
                    val ratio = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
                    if (ratio < 1f) Bitmap.createScaledBitmap(source, (source.width * ratio).toInt(), (source.height * ratio).toInt(), true).also { source.recycle() } else source
                }
            }
        }
    }

    fun saveEditedBitmap(bitmap: Bitmap): File {
        val output = File(context.cacheDir, "fadfada_camera_${System.currentTimeMillis()}.jpg")
        FileOutputStream(output).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)
        }
        return output
    }

    fun capture() {
        if (capturing) return
        val directory = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(directory, "capture_${System.currentTimeMillis()}.jpg")
        capturing = true
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                capturedFile = file
                capturing = false
                captureError = ""
            }
            override fun onError(exception: ImageCaptureException) {
                capturing = false
                captureError = "فشل التقاط الصورة: ${exception.localizedMessage ?: "حاول مجدداً"}"
            }
        })
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "إغلاق", tint = Color.White) }
                    Text(if (capturedFile == null) "كاميرا فضفضة" else "تحرير الصورة", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (capturedFile == null && hasCameraPermission) {
                        IconButton(onClick = { facingFront = !facingFront }) { Icon(Icons.Default.FlipCameraAndroid, "تبديل الكاميرا", tint = Color.White) }
                    }
                }
                if (!hasCameraPermission) {
                    Column(Modifier.weight(1f).fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.CameraAlt, null, tint = Color.White, modifier = Modifier.size(54.dp))
                        Spacer(Modifier.height(14.dp))
                        Text("نحتاج إذن الكاميرا لالتقاط الصور من داخل فضفضة.", color = Color.White)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("السماح بالكاميرا") }
                    }
                } else if (capturedFile == null) {
                    AndroidView(
                        factory = { ctx -> PreviewView(ctx).also { it.scaleType = PreviewView.ScaleType.FILL_CENTER; previewView = it } },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    if (captureError.isNotBlank()) Text(captureError, color = Color(0xFFFF8A80), modifier = Modifier.padding(8.dp), fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(18.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = ::capture, enabled = !capturing, modifier = Modifier.size(76.dp), shape = RoundedCornerShape(50)) {
                            if (capturing) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White) else Icon(Icons.Default.CameraAlt, "التقاط", modifier = Modifier.size(30.dp))
                        }
                    }
                } else if (sourceBitmap != null) {
                    Image(
                        bitmap = sourceBitmap!!.asImageBitmap(),
                        contentDescription = "معاينة الصورة",
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix(if (useSmartEnhance) cameraMatrix(1.16f, 1.14f, 5f) else selectedLook.matrix))
                    )
                    Text("الفلاتر تُطبّق على نسخة الإرسال، وتبقى الصورة الأصلية دون تغيير.", color = Color.White.copy(alpha = .75f), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        cameraLooks.forEach { look ->
                            FilterChip(
                                selected = selectedLook.id == look.id && !useSmartEnhance,
                                onClick = { selectedLook = look; useSmartEnhance = false },
                                label = { Text(look.title) }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { useSmartEnhance = !useSmartEnhance }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.AutoFixHigh, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (useSmartEnhance) "إلغاء التحسين" else "تحسين ذكي محلي")
                        }
                    }
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { capturedFile?.delete(); capturedFile = null; useSmartEnhance = false }, modifier = Modifier.weight(1f)) { Text("إعادة التصوير") }
                        Button(
                            onClick = {
                                val source = sourceBitmap ?: return@Button
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        val matrix = if (useSmartEnhance) cameraMatrix(1.16f, 1.14f, 5f) else selectedLook.matrix
                                        val filtered = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                                        val canvas = Canvas(filtered)
                                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(matrix)) }
                                        canvas.drawBitmap(source, 0f, 0f, paint)
                                        saveEditedBitmap(filtered).also { filtered.recycle() }
                                    }
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result)
                                    onSend(uri)
                                    onClose()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Send, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("إرسال")
                        }
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }
        }
    }

    DisposableEffect(boundCameraProvider) {
        onDispose {
            boundCameraProvider?.unbindAll()
            latestCapture?.delete()
        }
    }
}
