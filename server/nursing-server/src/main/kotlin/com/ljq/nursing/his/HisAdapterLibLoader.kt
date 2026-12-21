package com.ljq.nursing.his

import org.slf4j.LoggerFactory
import org.springframework.boot.SpringApplication
import org.springframework.core.io.DefaultResourceLoader
import java.io.File
import java.net.URLClassLoader
import java.util.jar.JarFile

/**
 * 外置 HIS adapter：从目录加载 `*.jar` 后再启动 Spring。
 *
 * 目录解析顺序：
 * 1. 系统属性 `-Dnursing.his.adapter-lib=...`
 * 2. 环境变量 `NURSING_HIS_ADAPTER_LIB`
 * 3. 默认 `./his-lib`（相对进程工作目录）
 *
 * 目录不存在或无 jar 时不改 ClassLoader（本地 bootRun 仍可用 Gradle 依赖）。
 *
 * 可执行 fat jar 场景下，子 [URLClassLoader] 里的 `@Component` 常扫不到；
 * 因此会读取各外置 jar 的 `AutoConfiguration.imports`，把配置类挂成 primary sources。
 */
object HisAdapterLibLoader {
	const val PROP = "nursing.his.adapter-lib"
	const val ENV = "NURSING_HIS_ADAPTER_LIB"
	const val DEFAULT_DIR = "his-lib"

	private const val AUTO_CONFIG_IMPORTS =
		"META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"

	private val log = LoggerFactory.getLogger(javaClass)

	fun resolveDir(
		prop: String? = System.getProperty(PROP),
		env: String? = System.getenv(ENV),
		defaultDir: String = DEFAULT_DIR,
	): File {
		val raw = prop?.trim()?.ifBlank { null }
			?: env?.trim()?.ifBlank { null }
			?: defaultDir
		return File(raw).absoluteFile
	}

	fun listJars(dir: File): List<File> {
		if (!dir.isDirectory) return emptyList()
		return dir.listFiles { f -> f.isFile && f.extension.equals("jar", ignoreCase = true) }
			?.sortedBy { it.name.lowercase() }
			.orEmpty()
	}

	/**
	 * 只读给定 jar 内的 AutoConfiguration.imports（不走父 ClassLoader，避免把 Boot 全家桶再挂一遍）。
	 */
	fun loadAutoConfigurationClasses(jars: List<File>, loader: ClassLoader): List<Class<*>> {
		val names = LinkedHashSet<String>()
		for (jar in jars) {
			runCatching {
				JarFile(jar).use { jf ->
					val entry = jf.getEntry(AUTO_CONFIG_IMPORTS) ?: return@use
					jf.getInputStream(entry).bufferedReader().useLines { lines ->
						lines
							.map { it.substringBefore('#').trim() }
							.filter { it.isNotEmpty() }
							.forEach { names += it }
					}
				}
			}.onFailure { ex ->
				log.warn("读取 adapter AutoConfiguration.imports 失败 jar={}: {}", jar.name, ex.toString())
			}
		}
		return names.map { name ->
			Class.forName(name, true, loader)
		}
	}

	/**
	 * @return 用于启动 Spring 的 ClassLoader；无外置 jar 时返回 null（沿用默认）。
	 */
	fun installClassLoader(
		appClassLoader: ClassLoader,
		dir: File = resolveDir(),
	): Pair<ClassLoader, List<File>>? {
		val jars = listJars(dir)
		if (jars.isEmpty()) {
			log.info("HIS adapter 外置目录无 jar，跳过加载 dir={}", dir)
			return null
		}
		val urls = jars.map { it.toURI().toURL() }.toTypedArray()
		val loader = URLClassLoader(urls, appClassLoader)
		Thread.currentThread().contextClassLoader = loader
		log.info(
			"已加载外置 HIS adapter jars dir={} count={} files={}",
			dir,
			jars.size,
			jars.joinToString { it.name },
		)
		return loader to jars
	}

	fun <T : Any> runWithOptionalExternalLib(
		applicationClass: Class<T>,
		args: Array<String>,
	) {
		val installed = installClassLoader(applicationClass.classLoader)
		if (installed == null) {
			SpringApplication(applicationClass).run(*args)
			return
		}
		val (loader, jars) = installed
		val autoConfigs = loadAutoConfigurationClasses(jars, loader)
		if (autoConfigs.isEmpty()) {
			log.warn(
				"外置 adapter jar 未声明 {}，HisIntegrationAdapter 可能无法注册 files={}",
				AUTO_CONFIG_IMPORTS,
				jars.joinToString { it.name },
			)
		} else {
			log.info(
				"挂载外置 HIS AutoConfiguration: {}",
				autoConfigs.joinToString { it.name },
			)
		}
		val app = SpringApplication(DefaultResourceLoader(loader), applicationClass)
		if (autoConfigs.isNotEmpty()) {
			app.addPrimarySources(autoConfigs.toSet())
		}
		app.run(*args)
	}
}
