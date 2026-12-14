package com.minecraftvtuber.studio

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor

class MainActivity : ComponentActivity() {
    private var pendingWebPermission: PermissionRequest? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 8, 18)
        window.navigationBarColor = android.graphics.Color.rgb(9, 8, 18)
        AndroidLanServer.start(applicationContext)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        setContent {
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                val request = pendingWebPermission
                pendingWebPermission = null
                if (request != null) {
                    val allowed = request.resources.filter { resource ->
                        when (resource) {
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                                ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            else -> false
                        }
                    }
                    if (allowed.isNotEmpty()) request.grant(allowed.toTypedArray()) else request.deny()
                }
            }
            val requestPermissions = {
                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            }
            StudioTheme {
                StudioShell(
                    activity = this,
                    onRequestPermissions = requestPermissions,
                    onWebViewReady = { webView = it },
                    onRunJs = { script -> webView?.evaluateJavascript(script, null) }
                )
            }
        }
    }

    override fun onStop() {
        webView?.evaluateJavascript("window.dispatchEvent(new Event('mcvt-lifecycle-pause'));", null)
        super.onStop()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7412) {
            val callback = fileChooserCallback
            fileChooserCallback = null
            val uri = if (resultCode == Activity.RESULT_OK) data?.data else null
            callback?.onReceiveValue(if (uri == null) null else arrayOf(uri))
        }
    }

    private fun buildWebView(context: Context, permissionLauncher: () -> Unit): WebView {
        return WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString = settings.userAgentString + " MinecraftVTuberStudio/Android"
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url ?: return false
                    return url.scheme != "http" || url.host != "127.0.0.1"
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    this@MainActivity.runOnUiThread {
                        val cameraOk = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        val micOk = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (cameraOk && micOk) request.grant(request.resources)
                        else {
                            pendingWebPermission = request
                            permissionLauncher()
                        }
                    }
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    fileChooserCallback?.onReceiveValue(null)
                    fileChooserCallback = filePathCallback
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "image/*", "video/*", "application/json"))
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                    }
                    return try {
                        this@MainActivity.startActivityForResult(intent, 7412)
                        true
                    } catch (_: Exception) {
                        fileChooserCallback = null
                        false
                    }
                }
            }
            loadUrl("http://127.0.0.1:" + AndroidLanServer.PORT + "/")
        }
    }

    @Composable
    private fun StudioShell(
        activity: MainActivity,
        onRequestPermissions: () -> Unit,
        onWebViewReady: (WebView) -> Unit,
        onRunJs: (String) -> Unit
    ) {
        val pages = listOf("Studio", "Avatar", "Tracking", "Face Designer", "Background", "OBS & Streaming", "Settings")
        var selected by remember { mutableStateOf("Studio") }
        var keepAwake by remember { mutableStateOf(true) }
        val clipboard = LocalClipboardManager.current
        var pairingToken by remember { mutableStateOf(AndroidLanServer.token()) }
        val obsUrl = remember(pairingToken) { AndroidLanServer.localUrl(activity) }
        val qr = remember(obsUrl) { makeQr(obsUrl) }

        LaunchedEffect(keepAwake) {
            if (keepAwake) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        Row(Modifier.fillMaxSize().background(Color(0xFF090812))) {
            NavigationRail(
                modifier = Modifier.fillMaxHeight().width(94.dp),
                containerColor = Color(0xFF141222),
                contentColor = Color(0xFFEDEBFA)
            ) {
                pages.forEachIndexed { index, page ->
                    val icon = when (index) {
                        0 -> Icons.Default.ViewInAr
                        1 -> Icons.Default.Person
                        2 -> Icons.Default.Face
                        3 -> Icons.Default.Brush
                        4 -> Icons.Default.Wallpaper
                        5 -> Icons.Default.Cast
                        else -> Icons.Default.Settings
                    }
                    NavigationRailItem(
                        selected = selected == page,
                        onClick = { selected = page },
                        icon = { Icon(icon, contentDescription = page) },
                        label = { Text(page.substringBefore(" &"), fontSize = 10.sp, maxLines = 1) },
                        alwaysShowLabel = true
                    )
                }
            }
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().height(58.dp).background(Color(0xFF141222)).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("MINECRAFT VTUBER STUDIO", color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    Text("LAN SERVER  •  :8417", color = Color(0xFFB36BFF), fontSize = 12.sp)
                    Spacer(Modifier.width(14.dp))
                    Button(onClick = onRequestPermissions, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF853BFF))) {
                        Text("Camera / Mic")
                    }
                }
                Row(Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        factory = { context ->
                            activity.buildWebView(context, onRequestPermissions).also(onWebViewReady)
                        },
                        update = { }
                    )
                    if (selected != "Studio") {
                        Surface(
                            modifier = Modifier.width(286.dp).fillMaxHeight(),
                            color = Color(0xFF141222),
                            shape = RoundedCornerShape(16.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF33264F))
                        ) {
                            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(selected.uppercase(), color = Color(0xFFB36BFF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                when (selected) {
                                    "Avatar" -> {
                                        Text("Minecraft skin and avatar appearance", color = Color(0xFFBDB8D0), fontSize = 12.sp)
                                        ActionButton("Import skin PNG") { onRunJs("document.getElementById('file-skin').click()") }
                                        ActionButton("Reset to default skin") { onRunJs("window.app?.resetSkin?.()") }
                                        ActionButton("Open face editor") { onRunJs("window.app?.editor?.toggle(true)") }
                                    }
                                    "Tracking" -> {
                                        Text("Real MediaPipe face and body tracking", color = Color(0xFFBDB8D0), fontSize = 12.sp)
                                        ActionButton("Start webcam") { onRunJs("window.app?.startCamera?.()") }
                                        ActionButton("Stop webcam") { onRunJs("window.app?.stopCamera?.()") }
                                        ActionButton("Calibrate face") { onRunJs("window.app?.calibrate?.()") }
                                        ActionButton("Microphone mouth movement") { onRunJs("window.app?.toggleMic?.()") }
                                    }
                                    "Face Designer" -> {
                                        Text("Edit the original pixel-face rig", color = Color(0xFFBDB8D0), fontSize = 12.sp)
                                        ActionButton("Paint expressions") { onRunJs("window.app?.editor?.toggle(true)") }
                                        ActionButton("Open face designer") { onRunJs("window.app?.studio?.toggle(true)") }
                                    }
                                    "Background" -> {
                                        Text("Choose a local image or looping video background", color = Color(0xFFBDB8D0), fontSize = 12.sp)
                                        ActionButton("Import image / video") { onRunJs("document.getElementById('file-bg').click()") }
                                        ActionButton("Open background controls") { onRunJs("document.querySelector('.lil-gui')?.open(true)") }
                                    }
                                    "OBS & Streaming" -> {
                                        Text("Scan this QR code in OBS or open the URL on the streaming PC. Both devices must be on the same Wi-Fi network.", color = Color(0xFFBDB8D0), fontSize = 12.sp)
                                        qr?.let { Image(it.asImageBitmap(), contentDescription = "Authenticated OBS overlay QR", modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).padding(8.dp)) }
                                        Text("OBS Browser Source URL", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text(obsUrl, color = Color(0xFFBDB8D0), fontSize = 10.sp)
                                        ActionButton("Copy OBS URL") { clipboard.setText(AnnotatedString(obsUrl)) }
                                        ActionButton("Rotate pairing token") {
                                            pairingToken = AndroidLanServer.rotateToken(activity)
                                            onRunJs("window.location.reload()")
                                            selected = "OBS & Streaming"
                                        }
                                    }
                                    else -> {
                                        Text("App lifecycle and local performance", color = Color(0xFFBDB8D0), fontSize = 12.sp)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Switch(checked = keepAwake, onCheckedChange = { keepAwake = it })
                                            Spacer(Modifier.width(8.dp))
                                            Text("Keep screen awake", color = Color.White, fontSize = 12.sp)
                                        }
                                        ActionButton("Open performance and quality settings") { onRunJs("document.querySelector('.lil-gui')?.open(true)") }
                                        ActionButton("Stop camera and microphone") {
                                            onRunJs("window.app?.stopCamera?.();window.app?.stopMic?.()")
                                        }
                                        Text("Tracking runs locally on the tablet. Android may pause camera capture when the app leaves the foreground.", color = Color(0xFF9D96B2), fontSize = 11.sp)
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                Text("Original Three.js + MediaPipe engine", color = Color(0xFF7D748F), fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ActionButton(label: String, action: () -> Unit) {
        OutlinedButton(
            onClick = action,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF60418A)),
            shape = RoundedCornerShape(10.dp)
        ) { Text(label, fontSize = 12.sp) }
    }

    private fun makeQr(value: String): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 360, 360)
        Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 360) for (y in 0 until 360) {
                setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
    }.getOrNull()
}

@Composable
private fun StudioTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Color(0xFF853BFF),
        secondary = Color(0xFFB36BFF),
        background = Color(0xFF090812),
        surface = Color(0xFF141222),
        onSurface = Color(0xFFEDEBFA)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
