package com.lj.mobile_nursing.scan

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

/**
 * 按 [Build.MANUFACTURER] / brand 选厂家适配；未匹配 → hardware=false，Flutter 用摄像头。
 * 诊断日志 tag=[ScanPipe]：L2=Bridge→Flutter。
 */
class HardwareScanBridge(
	private val activity: Activity,
) : EventChannel.StreamHandler {
	private val mainHandler = Handler(Looper.getMainLooper())
	private var eventSink: EventChannel.EventSink? = null
	private var adapter: ScanVendorAdapter? = null
	private var started = false

	fun attach(messenger: BinaryMessenger) {
		MethodChannel(messenger, METHOD_CHANNEL).setMethodCallHandler { call, result ->
			when (call.method) {
				"probe" -> result.success(probe())
				"start" -> result.success(startListening())
				"stop" -> {
					stopListening()
					result.success(null)
				}
				else -> result.notImplemented()
			}
		}
		EventChannel(messenger, EVENT_CHANNEL).setStreamHandler(this)
	}

	fun dispose() {
		stopListening()
		eventSink = null
	}

	override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
		eventSink = events
		Log.i(TAG, "L2 EventChannel onListen sink=${events != null}")
	}

	override fun onCancel(arguments: Any?) {
		eventSink = null
		Log.i(TAG, "L2 EventChannel onCancel")
	}

	private fun probe(): Map<String, Any?> {
		val manufacturer = Build.MANUFACTURER.orEmpty()
		val brand = Build.BRAND.orEmpty()
		val model = Build.MODEL.orEmpty()
		val vendor = resolveVendor(manufacturer, brand)
		val map = mapOf(
			"manufacturer" to manufacturer,
			"brand" to brand,
			"model" to model,
			"provider" to (vendor?.providerId ?: "none"),
			"hardware" to (vendor != null),
		)
		Log.i(TAG, "L2 probe $map")
		return map
	}

	private fun resolveVendor(manufacturer: String, brand: String): ScanVendorAdapter? {
		return when {
			// 用 Activity 注册广播，部分固件对 applicationContext 收不到扫码广播
			UbxScanVendorAdapter.matches(manufacturer, brand) -> UbxScanVendorAdapter(activity)
			else -> null
		}
	}

	private fun startListening(): Map<String, Any?> {
		if (started && adapter != null) {
			Log.i(TAG, "L2 start 已在跑 provider=${adapter!!.providerId} sink=${eventSink != null}")
			return mapOf("ok" to true, "provider" to adapter!!.providerId, "hardware" to true)
		}
		val manufacturer = Build.MANUFACTURER.orEmpty()
		val brand = Build.BRAND.orEmpty()
		val vendor = resolveVendor(manufacturer, brand)
		if (vendor == null) {
			Log.w(TAG, "L2 start 未匹配厂家 mfr=$manufacturer brand=$brand")
			return mapOf("ok" to false, "provider" to "none", "hardware" to false)
		}
		Log.i(TAG, "L2 start provider=${vendor.providerId} sinkReady=${eventSink != null}")
		val ok = vendor.start { barcode ->
			mainHandler.post {
				val sink = eventSink
				if (sink == null) {
					Log.w(TAG, "L2 有条码但 eventSink=null，Flutter 未订阅 value=$barcode")
					return@post
				}
				try {
					sink.success(mapOf("value" to barcode))
					Log.i(TAG, "L2 已 eventSink.success value=$barcode")
				} catch (e: Exception) {
					Log.e(TAG, "L2 eventSink.success 失败", e)
				}
			}
		}
		if (!ok) {
			vendor.stop()
			Log.w(TAG, "L2 vendor.start 返回 false")
			return mapOf("ok" to false, "provider" to vendor.providerId, "hardware" to false)
		}
		adapter = vendor
		started = true
		return mapOf("ok" to true, "provider" to vendor.providerId, "hardware" to true)
	}

	private fun stopListening() {
		if (!started) return
		started = false
		try {
			adapter?.stop()
		} catch (_: Exception) {
		}
		adapter = null
		Log.i(TAG, "L2 stopListening")
	}

	companion object {
		private const val TAG = "ScanPipe"
		const val METHOD_CHANNEL = "mobile/mobile_nursing/hardware_scan"
		const val EVENT_CHANNEL = "mobile/mobile_nursing/hardware_scan_events"
	}
}
