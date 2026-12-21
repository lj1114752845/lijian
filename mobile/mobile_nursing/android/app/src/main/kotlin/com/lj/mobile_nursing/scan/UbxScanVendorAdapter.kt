package com.lj.mobile_nursing.scan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.util.Log

/**
 * 优博讯激光扫码：只收广播，不走键盘楔入。
 *
 * 官方 Demo 会先 [getParameterString] 读设备当前广播 Action / 数据 key
 *（设置里可改，不一定是默认 `ACTION_DECODE_DATA` / `barcode_string`），再注册接收器。
 * 本类用反射做同样的事，不引入 SDK。
 *
 * 输出模式：0 广播 / 1 键盘 / 2 键盘+广播。
 * 进页强制切 **0（仅广播）**：模式 2 会在扫码成功后弹出系统输入法，扫码页禁止手输。
 */
class UbxScanVendorAdapter(
	private val context: Context,
) : ScanVendorAdapter {
	override val providerId: String = "ubx"

	private var listening = false
	private var onBarcode: ((String) -> Unit)? = null
	private var scanManager: Any? = null
	private var scanManagerClass: Class<*>? = null
	/** 设备配置的广播 Action；空则用默认白名单 */
	private var configuredAction: String? = null
	/** 设备配置的条码 extra key；空则用默认候选 */
	private var configuredDataKey: String? = null

	private val receiver = object : BroadcastReceiver() {
		override fun onReceive(ctx: Context?, intent: Intent?) {
			if (intent == null) {
				Log.i(TAG, "L1 broadcast intent=null")
				return
			}
			val action = intent.action.orEmpty()
			Log.i(TAG, "L1 broadcast action=$action extras=${dumpExtras(intent.extras)}")
			val allowed = buildSet {
				add(ACTION_DECODE)
				add(ACTION_DECODE_ALT)
				add(ACTION_DECODE_ALT2)
				configuredAction?.takeIf { it.isNotBlank() }?.let { add(it) }
			}
			if (action !in allowed) {
				Log.i(TAG, "L1 skip: action 不在白名单 allowed=$allowed")
				return
			}
			val value = extractBarcode(intent, configuredDataKey)
			if (value.isNullOrBlank()) {
				Log.w(TAG, "L1 extract 失败 configuredKey=$configuredDataKey")
				return
			}
			val trimmed = value.trim()
			Log.i(TAG, "L1 extract ok len=${trimmed.length} value=$trimmed")
			val cb = onBarcode
			if (cb == null) {
				Log.w(TAG, "L1 onBarcode=null")
				return
			}
			cb.invoke(trimmed)
			Log.i(TAG, "L1 已回调 Bridge")
		}
	}

	override fun start(onBarcode: (String) -> Unit): Boolean {
		if (listening) {
			this.onBarcode = onBarcode
			Log.i(TAG, "L0 start 已在监听，更新回调")
			return true
		}
		this.onBarcode = onBarcode
		ensureScanManager()
		ensureOutputModeBroadcastOnly()
		readConfiguredBroadcastParams()

		val filter = IntentFilter()
		val actions = linkedSetOf(ACTION_DECODE, ACTION_DECODE_ALT, ACTION_DECODE_ALT2)
		configuredAction?.takeIf { it.isNotBlank() }?.let { actions.add(it) }
		actions.forEach { filter.addAction(it) }

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
		} else {
			@Suppress("UnspecifiedRegisterReceiverFlag")
			context.registerReceiver(receiver, filter)
		}
		listening = true
		Log.i(
			TAG,
			"L0 receiver 已注册 actions=$actions dataKey=${configuredDataKey ?: "(default)"} " +
				"ctx=${context.javaClass.simpleName}",
		)
		return true
	}

	override fun stop() {
		if (!listening) return
		listening = false
		onBarcode = null
		try {
			context.unregisterReceiver(receiver)
			Log.i(TAG, "L0 receiver 已注销")
		} catch (e: Exception) {
			Log.w(TAG, "L0 unregister 异常", e)
		}
		scanManager = null
		scanManagerClass = null
	}

	private fun ensureScanManager() {
		if (scanManager != null) return
		try {
			val clazz = Class.forName("android.device.ScanManager")
			scanManagerClass = clazz
			scanManager = clazz.getDeclaredConstructor().newInstance()
			runCatching { clazz.getMethod("openScanner").invoke(scanManager) }
			Log.i(TAG, "L0 ScanManager 反射实例已创建")
		} catch (e: Exception) {
			Log.w(TAG, "L0 ScanManager 反射失败", e)
		}
	}

	private fun ensureOutputModeBroadcastOnly() {
		val clazz = scanManagerClass ?: return
		val mgr = scanManager ?: return
		try {
			val mode = runCatching {
				clazz.getMethod("getOutputMode").invoke(mgr) as? Int
			}.getOrNull()
			Log.i(TAG, "L0 getOutputMode=$mode (0=广播 1=键盘 2=键盘+广播)")
			if (mode != OUTPUT_BROADCAST) {
				val ok = clazz.getMethod("switchOutputMode", Int::class.javaPrimitiveType)
					.invoke(mgr, OUTPUT_BROADCAST) as? Boolean
				val after = runCatching {
					clazz.getMethod("getOutputMode").invoke(mgr) as? Int
				}.getOrNull()
				Log.i(TAG, "L0 switchOutputMode(0)=$ok after=$after")
			}
		} catch (e: Exception) {
			Log.w(TAG, "L0 switchOutputMode 失败", e)
		}
	}

	/**
	 * 对齐官方 Demo：PropertyID.WEDGE_INTENT_ACTION_NAME=200000、
	 * WEDGE_INTENT_DATA_STRING_TAG=200002。
	 */
	private fun readConfiguredBroadcastParams() {
		val clazz = scanManagerClass ?: return
		val mgr = scanManager ?: return
		try {
			val method = clazz.methods.firstOrNull {
				it.name == "getParameterString" && it.parameterTypes.size == 1 &&
					it.parameterTypes[0].isArray
			} ?: run {
				Log.w(TAG, "L0 无 getParameterString，用默认 Action/key")
				return
			}
			val ids = intArrayOf(PROP_WEDGE_INTENT_ACTION_NAME, PROP_WEDGE_INTENT_DATA_STRING_TAG)
			val values = method.invoke(mgr, ids) as? Array<*>
			val action = values?.getOrNull(0)?.toString()?.trim().orEmpty()
			val key = values?.getOrNull(1)?.toString()?.trim().orEmpty()
			configuredAction = action.ifBlank { null }
			configuredDataKey = key.ifBlank { null }
			Log.i(TAG, "L0 getParameterString action='$action' dataKey='$key'")
		} catch (e: Exception) {
			Log.w(TAG, "L0 getParameterString 失败，用默认 Action/key", e)
		}
	}

	companion object {
		private const val TAG = "ScanPipe"

		const val OUTPUT_BROADCAST = 0
		const val OUTPUT_KEYBOARD = 1
		@Suppress("unused")
		const val OUTPUT_BROADCAST_AND_KEYBOARD = 2

		/** PropertyID.WEDGE_INTENT_ACTION_NAME */
		private const val PROP_WEDGE_INTENT_ACTION_NAME = 200000
		/** PropertyID.WEDGE_INTENT_DATA_STRING_TAG */
		private const val PROP_WEDGE_INTENT_DATA_STRING_TAG = 200002

		private const val ACTION_DECODE = "android.intent.ACTION_DECODE_DATA"
		private const val ACTION_DECODE_ALT = "com.android.server.scannerservice.broadcast"
		private const val ACTION_DECODE_ALT2 = "android.server.scanner.broadcast"

		fun matches(manufacturer: String, brand: String): Boolean {
			val keys = listOf(manufacturer, brand).map { it.trim().lowercase() }
			return keys.any { it == "ubx" || it == "urovo" || it.contains("urovo") }
		}

		fun extractBarcode(intent: Intent, preferredKey: String?): String? {
			if (!preferredKey.isNullOrBlank()) {
				val v = intent.getStringExtra(preferredKey)
				if (!v.isNullOrBlank()) return v
			}
			for (key in listOf(
				"barcode_string", "data", "scan_data", "barcode_data",
				"scannerdata", "scanner_data", "value", "SCAN_BARCODE1",
			)) {
				val v = intent.getStringExtra(key)
				if (!v.isNullOrBlank()) return v
			}
			val bytes = intent.getByteArrayExtra("barcode") ?: return null
			val len = intent.getIntExtra("length", bytes.size).coerceIn(0, bytes.size)
			if (len <= 0) return null
			return String(bytes, 0, len)
		}

		private fun dumpExtras(extras: Bundle?): String {
			if (extras == null) return "null"
			val keys = extras.keySet() ?: return "{}"
			return keys.joinToString(prefix = "{", postfix = "}") { k ->
				val v = extras.get(k)
				val shown = when (v) {
					is ByteArray -> "byte[${v.size}]"
					is String -> if (v.length > 64) "str(${v.length})=${v.take(64)}…" else "str=$v"
					else -> "${v?.javaClass?.simpleName}=$v"
				}
				"$k=$shown"
			}
		}
	}
}
