package com.lj.mobile_nursing

import android.Manifest
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.webkit.WebView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.lj.mobile_nursing.scan.HardwareScanBridge
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
	private var capturePermissionResult: MethodChannel.Result? = null
	private val pendingPermissions = ArrayDeque<String>()
	private var requestingPermission = false
	private var startupChecked = false
	private var hardwareScanBridge: HardwareScanBridge? = null
	private var scanTestChannel: MethodChannel? = null
	private var scanTestReceiver: BroadcastReceiver? = null

	override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
		super.configureFlutterEngine(flutterEngine)
		MethodChannel(flutterEngine.dartExecutor.binaryMessenger, DEVICE_CHANNEL)
			.setMethodCallHandler { call, result ->
				when (call.method) {
					"getSystemInfo", "getWebViewInfo" -> result.success(systemInfo())
					"requestCapturePermissions" -> requestCapturePermissions(result)
					else -> result.notImplemented()
				}
			}
		MethodChannel(flutterEngine.dartExecutor.binaryMessenger, FEEDBACK_CHANNEL)
			.setMethodCallHandler { call, result ->
				when (call.method) {
					"vibrate" -> {
						val ms = (call.argument<Number>("ms")?.toLong() ?: 80L).coerceIn(20L, 500L)
						vibrate(ms)
						result.success(null)
					}
					else -> result.notImplemented()
				}
			}
		val scanBridge = HardwareScanBridge(this)
		scanBridge.attach(flutterEngine.dartExecutor.binaryMessenger)
		hardwareScanBridge = scanBridge
		// 不依赖 BuildConfig（AGP 默认可能不生成）；debuggable 包才挂 DEV 扫码注入
		val debuggable =
			(applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
		if (debuggable) {
			scanTestChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, SCAN_TEST_CHANNEL)
			registerScanTestReceiver()
		}
	}

	override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
		unregisterScanTestReceiver()
		scanTestChannel = null
		hardwareScanBridge?.dispose()
		hardwareScanBridge = null
		super.cleanUpFlutterEngine(flutterEngine)
	}

	/** Debug：ADB broadcast → Flutter ScanTestHook（等同真扫注入）。 */
	private fun registerScanTestReceiver() {
		if (scanTestReceiver != null) return
		val receiver = object : BroadcastReceiver() {
			override fun onReceive(context: Context?, intent: Intent?) {
				if (intent?.action != SCAN_TEST_ACTION) return
				val useExpected = intent.getBooleanExtra("useExpected", false)
				val confirm = intent.getBooleanExtra("confirm", true)
				val value = intent.getStringExtra("value")
				val args = hashMapOf<String, Any?>(
					"useExpected" to useExpected,
					"confirm" to confirm,
					"value" to value,
				)
				runOnUiThread {
					scanTestChannel?.invokeMethod("inject", args)
				}
			}
		}
		scanTestReceiver = receiver
		val filter = IntentFilter(SCAN_TEST_ACTION)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
		} else {
			@Suppress("UnspecifiedRegisterReceiverFlag")
			registerReceiver(receiver, filter)
		}
	}

	private fun unregisterScanTestReceiver() {
		val receiver = scanTestReceiver ?: return
		try {
			unregisterReceiver(receiver)
		} catch (_: Exception) {
		}
		scanTestReceiver = null
	}

	override fun onResume() {
		super.onResume()
		if (startupChecked) return
		startupChecked = true
		window.decorView.post { ensureRuntimePermissions(null) }
	}

	/** 逐项申请未授权的运行时权限。一次塞多项时，部分系统只弹出麦克风。 */
	private fun ensureRuntimePermissions(result: MethodChannel.Result?) {
		val missing = runtimePermissions().filter { !isGranted(it) }
		if (missing.isEmpty()) {
			result?.success(true)
			return
		}
		if (requestingPermission) {
			result?.success(false)
			return
		}
		capturePermissionResult = result
		pendingPermissions.clear()
		pendingPermissions.addAll(missing)
		requestNextPermission()
	}

	private fun requestCapturePermissions(result: MethodChannel.Result) {
		ensureRuntimePermissions(result)
	}

	private fun requestNextPermission() {
		val next = pendingPermissions.removeFirstOrNull()
		if (next == null) {
			requestingPermission = false
			val granted = runtimePermissions().all { isGranted(it) }
			capturePermissionResult?.success(granted)
			capturePermissionResult = null
			return
		}
		requestingPermission = true
		ActivityCompat.requestPermissions(this, arrayOf(next), REQ_CAPTURE_PERMISSIONS)
	}

	private fun isGranted(permission: String): Boolean {
		return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
	}

	private fun runtimePermissions(): List<String> {
		val permissions = mutableListOf(
			Manifest.permission.CAMERA,
			Manifest.permission.RECORD_AUDIO,
		)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			permissions += Manifest.permission.READ_MEDIA_IMAGES
			permissions += Manifest.permission.READ_MEDIA_VIDEO
		} else {
			permissions += Manifest.permission.READ_EXTERNAL_STORAGE
		}
		return permissions
	}

	override fun onRequestPermissionsResult(
		requestCode: Int,
		permissions: Array<out String>,
		grantResults: IntArray,
	) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode != REQ_CAPTURE_PERMISSIONS) return
		requestNextPermission()
	}

	@Suppress("DEPRECATION")
	private fun vibrate(ms: Long) {
		try {
			val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				val mgr = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
				mgr.defaultVibrator
			} else {
				getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
			}
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
			} else {
				vibrator.vibrate(ms)
			}
		} catch (_: Exception) {
			// PDA / 模拟器可能无震动硬件
		}
	}

	private fun systemInfo(): Map<String, Any?> {
		val packageName = currentWebViewPackageName()
		val packageVersion = packageName?.let { versionNameOf(it) }
		val userAgent = try {
			WebView(this).settings.userAgentString
		} catch (_: Exception) {
			null
		}
		val chrome = chromeFromUserAgent(userAgent)
		val mem = memoryInfo()
		val disk = storageInfo()
		return mapOf(
			"platform" to "android",
			"osVersion" to Build.VERSION.RELEASE,
			"sdkInt" to Build.VERSION.SDK_INT,
			"manufacturer" to Build.MANUFACTURER,
			"model" to Build.MODEL,
			"totalMemoryBytes" to mem.first,
			"availMemoryBytes" to mem.second,
			"totalStorageBytes" to disk.first,
			"availStorageBytes" to disk.second,
			"packageName" to packageName,
			"packageVersion" to packageVersion,
			"userAgent" to userAgent,
			"chromeMajor" to chrome,
		)
	}

	private fun memoryInfo(): Pair<Long?, Long?> {
		return try {
			val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
			val info = ActivityManager.MemoryInfo()
			am.getMemoryInfo(info)
			Pair(info.totalMem, info.availMem)
		} catch (_: Exception) {
			Pair(null, null)
		}
	}

	private fun storageInfo(): Pair<Long?, Long?> {
		return try {
			val path = Environment.getDataDirectory()
			val stat = StatFs(path.path)
			val blockSize = stat.blockSizeLong
			val total = stat.blockCountLong * blockSize
			val avail = stat.availableBlocksLong * blockSize
			Pair(total, avail)
		} catch (_: Exception) {
			Pair(null, null)
		}
	}

	private fun currentWebViewPackageName(): String? {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			return WebView.getCurrentWebViewPackage()?.packageName
		}
		return null
	}

	private fun versionNameOf(packageName: String): String? {
		return try {
			val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
				packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
			} else {
				@Suppress("DEPRECATION")
				packageManager.getPackageInfo(packageName, 0)
			}
			info.versionName
		} catch (_: Exception) {
			null
		}
	}

	private fun chromeFromUserAgent(ua: String?): Int? {
		if (ua.isNullOrBlank()) return null
		val m = Regex("""Chrome/(\d+)""").find(ua) ?: return null
		return m.groupValues[1].toIntOrNull()
	}

	companion object {
		private const val DEVICE_CHANNEL = "mobile/mobile_nursing/device_info"
		private const val FEEDBACK_CHANNEL = "mobile/mobile_nursing/scan_feedback"
		private const val SCAN_TEST_CHANNEL = "mobile/mobile_nursing/scan_test"
		private const val SCAN_TEST_ACTION = "com.lj.mobile_nursing.DEBUG_SCAN"
		private const val REQ_CAPTURE_PERMISSIONS = 4101
	}
}
