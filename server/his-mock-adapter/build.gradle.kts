plugins {
	kotlin("jvm")
	kotlin("plugin.spring")
	id("io.spring.dependency-management")
}

group = "com.ljq"
version = "0.0.1-SNAPSHOT"
base {
	archivesName.set("his-mock-adapter")
}

java {
	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
}

// 本机 JDK 可能高于 25；release 锁死 class major=69，服务器 JDK 25 可加载
tasks.withType<JavaCompile>().configureEach {
	options.release.set(25)
}

repositories {
	maven("https://maven.aliyun.com/repository/public")
}

dependencyManagement {
	imports {
		mavenBom("org.springframework.boot:spring-boot-dependencies:4.1.1")
	}
}

dependencies {
	compileOnly("com.ljq:his-api:0.0.1-SNAPSHOT")
	compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
	compileOnly("com.fasterxml.jackson.module:jackson-module-kotlin")
	compileOnly("org.jetbrains.kotlin:kotlin-reflect")

	testImplementation("com.ljq:his-api:0.0.1-SNAPSHOT")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc")
	testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin")
	testImplementation("org.jetbrains.kotlin:kotlin-reflect")
	testImplementation("org.springframework.boot:spring-boot-starter-test")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testImplementation("org.mockito.kotlin:mockito-kotlin:5.4.0")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
	compilerOptions {
		jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
		freeCompilerArgs.addAll(
			"-Xjsr305=strict",
			"-Xannotation-default-target=param-property",
			"-java-parameters",
		)
	}
}

tasks.withType<Test>().configureEach {
	useJUnitPlatform()
}
