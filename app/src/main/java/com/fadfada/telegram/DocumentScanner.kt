package com.fadfada.telegram

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import kotlin.math.min

@Composable
fun DocumentScannerDialog(onClose: () -> Unit, onSend: (Uri) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val pages = remember { mutableStateListOf<File>() }
    var permissionGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var creatingPdf by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(96)
            .build()
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted = it
    }

    LaunchedEffect(permissionGranted, previewView) {
        val view = previewView
        if (permissionGranted && view != null) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val cameraProvider = future.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    provider = cameraProvider
                }.onFailure { error = "تعذر تشغيل الكاميرا: ${it.localizedMessage ?: "خطأ غير معروف"}" }
            }, ContextCompat.getMainExecutor(context))
        }
    }

    fun capturePage() {
        if (capturing || creatingPdf) return
        val directory = File(context.cacheDir, "document-scan").apply { mkdirs() }
        val file = File(directory, "page_${System.currentTimeMillis()}.jpg")
        capturing = true
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    pages.add(file)
                    capturing = false
                    error = ""
                }
                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    file.delete()
                    error = "تعذر التقاط الصفحة: ${exception.localizedMessage ?: "حاول مجدداً"}"
                }
            }
        )
    }

    fun createPdf() {
        if (pages.isEmpty() || creatingPdf) return
        creatingPdf = true
        scope.launch {
            val outputResult = withContext(Dispatchers.IO) {
                runCatching {
                    val document = PdfDocument()
                    try {
                        pages.toList().forEachIndexed { index, file ->
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(file.absolutePath, bounds)
                            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                                throw IllegalStateException("تعذر قراءة الصفحة ${index + 1}")
                            }
                            var sampleSize = 1
                            while (bounds.outWidth / sampleSize > 2200 || bounds.outHeight / sampleSize > 2200) {
                                sampleSize *= 2
                            }
                            val bitmap = BitmapFactory.decodeFile(
                                file.absolutePath,
                                BitmapFactory.Options().apply {
                                    inSampleSize = sampleSize
                                    inPreferredConfig = Bitmap.Config.ARGB_8888
                                }
                            ) ?: throw IllegalStateException("تعذر تجهيز الصفحة ${index + 1}")
                            try {
                                val pageInfo = PdfDocument.PageInfo.Builder(595, 842, index + 1).create()
                                val page = document.startPage(pageInfo)
                                val scale = min(555f / bitmap.width, 802f / bitmap.height)
                                val width = bitmap.width * scale
                                val height = bitmap.height * scale
                                val left = (595f - width) / 2f
                                val top = (842f - height) / 2f
                                page.canvas.drawBitmap(bitmap, null, RectF(left, top, left + width, top + height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                                document.finishPage(page)
                            } finally {
                                bitmap.recycle()
                            }
                        }
                        val target = File(context.cacheDir, "Fadfada_Scan_${System.currentTimeMillis()}.pdf")
                        FileOutputStream(target).use { document.writeTo(it) }
                        target
                    } finally {
                        document.close()
                    }
                }
            }
            outputResult.onSuccess { output ->
                if (output.isFile && output.length() > 0L) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", output)
                    onSend(uri)
                    onClose()
                } else {
                    creatingPdf = false
                    error = "تعذر إنشاء ملف PDF."
                }
            }.onFailure { failure ->
                creatingPdf = false
                error = "تعذر إنشاء PDF: ${failure.localizedMessage ?: "خطأ غير معروف"}"
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "إغلاق") }
                    Column(Modifier.weight(1f)) {
                        Text("ماسح المستندات", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text("التقط صفحات متعددة واجمعها في ملف PDF", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.PictureAsPdf, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                }
                if (!permissionGranted) {
                    Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.CameraAlt, null, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("يلزم إذن الكاميرا لتصوير صفحات المستند.")
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("السماح بالكاميرا") }
                    }
                } else {
                    AndroidView(
                        factory = { ctx -> PreviewView(ctx).also { it.scaleType = PreviewView.ScaleType.FILL_CENTER; previewView = it } },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("الصفحات: ${pages.size}", Modifier.weight(1f), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        TextButton(onClick = { pages.lastOrNull()?.delete(); if (pages.isNotEmpty()) pages.removeAt(pages.lastIndex) }, enabled = pages.isNotEmpty() && !creatingPdf) {
                            Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("حذف الأخيرة")
                        }
                    }
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 14.dp), fontSize = 12.sp)
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = ::capturePage, enabled = !capturing && !creatingPdf, modifier = Modifier.weight(1f)) {
                            if (capturing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.CameraAlt, null)
                            Spacer(Modifier.width(6.dp))
                            Text("التقاط صفحة")
                        }
                        Button(onClick = ::createPdf, enabled = pages.isNotEmpty() && !creatingPdf && !capturing, modifier = Modifier.weight(1f)) {
                            if (creatingPdf) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.PictureAsPdf, null)
                            Spacer(Modifier.width(6.dp))
                            Text("إنشاء وإرسال PDF")
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(provider) {
        onDispose {
            provider?.unbindAll()
            pages.forEach { it.delete() }
            pages.clear()
        }
    }
}
