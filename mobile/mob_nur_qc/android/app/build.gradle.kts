import java.util.Properties
import java.util.Base64
import java.io.FileInputStream

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")
val hasReleaseKeystore = keystorePropertiesFile.exists()
if (hasReleaseKeystore) {
    FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
}

android {
    namespace = "com.lijian.mob_nur_qc"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        // TODO: Specify your own unique Application ID (https://developer.android.com/studio/build/application-id.html).
        applicationId = "com.lijian.mob_nur_qc"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        // ABI 按 buildType 区分（见下）：debug=arm64+x86_64 便于模拟器；release 仅 arm64 减包体。
        // 32 位（armeabi-v7a/x86）不支持：当前 Flutter 引擎已无 32 位 ARM 产物。
    }

    packaging {
        jniLibs {
            excludes += setOf(
                "**/armeabi/**",
                "**/armeabi-v7a/**",
                "**/x86/**",
            )
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        }
    }

    // 把 APP_CHANNEL 以 base64(KEY=VALUE) 写入 Flutter 的 dart-defines 属性（逗号分隔）。
    // 同键幂等替换：两个 buildType 先后配置时不互相追加，保证各 variant 只含自己的渠道。
    fun appendAppChannelDefine(channel: String) {
        val decoder = Base64.getDecoder()
        val encoded = Base64.getEncoder()
            .encodeToString("APP_CHANNEL=$channel".toByteArray(Charsets.UTF_8))
        val existing = (project.findProperty("dart-defines") as String?)
            ?.split(",")?.filter { it.isNotEmpty() } ?: emptyList()
        val kept = existing.filter {
            !String(decoder.decode(it), Charsets.UTF_8).startsWith("APP_CHANNEL=")
        }
        project.extensions.extraProperties["dart-defines"] = (kept + encoded).joinToString(",")
    }

    buildTypes {
        debug {
            // 调试包带 x86_64：PC 模拟器可直接 flutter run / 安装
            ndk {
                abiFilters.clear()
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
            // 测试版渠道：我的页版本号显示 1.0.0.dev
            appendAppChannelDefine("dev")
        }
        release {
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            // 正式包仅 arm64（真机/PDA 全为 arm64；x86 不再支持）
            ndk {
                abiFilters.clear()
                abiFilters += listOf("arm64-v8a")
            }
            // 正式版渠道：我的页版本号显示 1.0.0
            appendAppChannelDefine("release")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}


flutter {
    source = "../.."
}
