import Flutter
import UIKit
import WebKit

@main
@objc class AppDelegate: FlutterAppDelegate, FlutterImplicitEngineDelegate {
  override func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    return super.application(application, didFinishLaunchingWithOptions: launchOptions)
  }

  func didInitializeImplicitFlutterEngine(_ engineBridge: FlutterImplicitEngineBridge) {
    GeneratedPluginRegistrant.register(with: engineBridge.pluginRegistry)
    let channel = FlutterMethodChannel(
      name: "mobile_nursing/device_info",
      binaryMessenger: engineBridge.applicationRegistrar.messenger()
    )
    channel.setMethodCallHandler { call, result in
      if call.method == "getSystemInfo" || call.method == "getWebViewInfo" {
        result(Self.systemInfo())
      } else {
        result(FlutterMethodNotImplemented)
      }
    }
  }

  private static func systemInfo() -> [String: Any?] {
    let ua = WKWebView().value(forKey: "userAgent") as? String
    let finalMajor = chromeLikeMajor(from: ua)
    let mem = ProcessInfo.processInfo.physicalMemory
    let disk = diskSpace()
    return [
      "platform": "ios",
      "osVersion": UIDevice.current.systemVersion,
      "sdkInt": nil,
      "manufacturer": "Apple",
      "model": deviceModel(),
      "totalMemoryBytes": Int64(mem),
      "availMemoryBytes": nil,
      "totalStorageBytes": disk.total,
      "availStorageBytes": disk.free,
      "packageName": "WebKit",
      "packageVersion": UIDevice.current.systemVersion,
      "userAgent": ua,
      "chromeMajor": finalMajor as Any,
    ]
  }

  private static func diskSpace() -> (total: Int64?, free: Int64?) {
    do {
      let attrs = try FileManager.default.attributesOfFileSystem(
        forPath: NSHomeDirectory()
      )
      let total = attrs[.systemSize] as? Int64
      let free = attrs[.systemFreeSize] as? Int64
      return (total, free)
    } catch {
      return (nil, nil)
    }
  }

  private static func deviceModel() -> String {
    var systemInfo = utsname()
    uname(&systemInfo)
    let mirror = Mirror(reflecting: systemInfo.machine)
    let identifier = mirror.children.reduce("") { acc, element in
      guard let value = element.value as? Int8, value != 0 else { return acc }
      return acc + String(UnicodeScalar(UInt8(value)))
    }
    return identifier.isEmpty ? UIDevice.current.model : identifier
  }

  /// iOS 没有 Chrome 内核；用 AppleWebKit 主版本作对照参考。
  private static func chromeLikeMajor(from ua: String?) -> Int? {
    guard let ua, !ua.isEmpty else { return nil }
    if let chrome = firstInt(after: "Chrome/", in: ua) {
      return chrome
    }
    return firstInt(after: "AppleWebKit/", in: ua)
  }

  private static func firstInt(after prefix: String, in text: String) -> Int? {
    guard let range = text.range(of: prefix) else { return nil }
    let rest = text[range.upperBound...]
    var digits = ""
    for ch in rest {
      if ch.isNumber {
        digits.append(ch)
      } else {
        break
      }
    }
    return Int(digits)
  }
}
