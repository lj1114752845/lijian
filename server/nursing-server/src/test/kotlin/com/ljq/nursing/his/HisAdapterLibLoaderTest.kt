package com.ljq.nursing.his

import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class HisAdapterLibLoaderTest {

	@Test
	fun `resolveDir prefers system property`() {
		val dir = HisAdapterLibLoader.resolveDir(prop = "D:/his-lib", env = "E:/other", defaultDir = "his-lib")
		assertEquals(File("D:/his-lib").absoluteFile, dir)
	}

	@Test
	fun `resolveDir falls back to env then default`() {
		val fromEnv = HisAdapterLibLoader.resolveDir(prop = "  ", env = "E:/env-lib", defaultDir = "his-lib")
		assertEquals(File("E:/env-lib").absoluteFile, fromEnv)
		val fromDefault = HisAdapterLibLoader.resolveDir(prop = null, env = null, defaultDir = "his-lib")
		assertEquals(File("his-lib").absoluteFile, fromDefault)
	}

	@Test
	fun `listJars only returns jar files`(@TempDir tmp: File) {
		File(tmp, "his-mock-adapter.jar").writeText("x")
		File(tmp, "readme.txt").writeText("n")
		File(tmp, "sub").mkdirs()
		val jars = HisAdapterLibLoader.listJars(tmp)
		assertEquals(1, jars.size)
		assertTrue(jars[0].name.endsWith(".jar"))
	}

	@Test
	fun `loadAutoConfigurationClasses reads only given jars`(@TempDir tmp: File) {
		val jar = File(tmp, "demo-adapter.jar")
		JarOutputStream(jar.outputStream()).use { out ->
			out.putNextEntry(
				JarEntry("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"),
			)
			out.write("com.ljq.nursing.his.HisAdapterLibLoaderTest\$DummyAutoConfig\n".toByteArray())
			out.closeEntry()
		}
		val loader = java.net.URLClassLoader(arrayOf(jar.toURI().toURL()), javaClass.classLoader)
		val classes = HisAdapterLibLoader.loadAutoConfigurationClasses(listOf(jar), loader)
		assertEquals(1, classes.size)
		assertEquals(DummyAutoConfig::class.java, classes[0])
	}

	class DummyAutoConfig
}
