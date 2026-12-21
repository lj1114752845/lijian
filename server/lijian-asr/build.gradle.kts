plugins {
    kotlin("jvm")
}

group = "com.ljq"
version = "0.0.1-SNAPSHOT"

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

repositories {
    maven("https://maven.aliyun.com/repository/public")
    maven("https://jitpack.io")
}

dependencies {
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx-jvm:v2.0.1")
    runtimeOnly("com.github.k2-fsa.sherpa-onnx:sherpa-onnx-native-lib-win-x64:v2.0.1")
    runtimeOnly("com.github.k2-fsa.sherpa-onnx:sherpa-onnx-native-lib-linux-x64:v2.0.1")

    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.14.1")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // JDK 24+ 加载 JNI 原生库需要显式放行
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
