package com.lj.mobile_nursing.scan

/**
 * 厂家激光头适配。匹配不到厂家时不创建本接口，Flutter 走摄像头。
 * 机型暂不参与分流，仅上报便于排查。
 */
interface ScanVendorAdapter {
	/** 短码，如 ubx；Flutter 用来展示提示文案 */
	val providerId: String

	fun start(onBarcode: (String) -> Unit): Boolean

	fun stop()
}
