package com.ljq.nursing.modules.asr.application

import com.ljq.nursing.modules.asr.api.dto.AsrFieldRequest
import com.ljq.nursing.modules.asr.api.dto.AsrFieldType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class FieldExtractorTest {

	@Test
	fun `提取小数和整数`() {
		val result = FieldExtractor.extract(
			"体温37.2，身高170",
			listOf(AsrFieldRequest("体温"), AsrFieldRequest("身高")),
		)
		assertEquals(BigDecimal("37.2"), result.values["体温"])
		assertEquals(BigDecimal("170"), result.values["身高"])
		assertTrue(result.missing.isEmpty())
		assertTrue(result.outOfRange.isEmpty())
	}

	@Test
	fun `连接词与空白`() {
		val result = FieldExtractor.extract(
			"体温是37.2 身高：170 脉搏 80",
			listOf(AsrFieldRequest("体温"), AsrFieldRequest("身高"), AsrFieldRequest("脉搏")),
		)
		assertEquals(BigDecimal("37.2"), result.values["体温"])
		assertEquals(BigDecimal("170"), result.values["身高"])
		assertEquals(BigDecimal("80"), result.values["脉搏"])
	}

	@Test
	fun `重复出现取最后一次`() {
		val result = FieldExtractor.extract(
			"体温37.2，复测体温38.1",
			listOf(AsrFieldRequest("体温")),
		)
		assertEquals(BigDecimal("38.1"), result.values["体温"])
	}

	@Test
	fun `中文数字兜底`() {
		val result = FieldExtractor.extract(
			"疼痛八，脉搏八十，体温三十七",
			listOf(AsrFieldRequest("疼痛"), AsrFieldRequest("脉搏"), AsrFieldRequest("体温")),
		)
		assertEquals(BigDecimal("8"), result.values["疼痛"])
		assertEquals(BigDecimal("80"), result.values["脉搏"])
		assertEquals(BigDecimal("37"), result.values["体温"])
	}

	@Test
	fun `只有吧没有数字时不猜临床值`() {
		val result = FieldExtractor.extract(
			"疼痛吧。",
			listOf(AsrFieldRequest("疼痛")),
		)
		assertNull(result.values["疼痛"])
		assertEquals(listOf("疼痛"), result.missing)
	}

	@Test
	fun `吧后面还有内容时不兜底`() {
		val result = FieldExtractor.extract(
			"疼痛吧唧",
			listOf(AsrFieldRequest("疼痛")),
		)
		assertNull(result.values["疼痛"])
	}

	@Test
	fun `不跨词误配`() {
		val result = FieldExtractor.extract(
			"体温正常，身高170",
			listOf(AsrFieldRequest("体温"), AsrFieldRequest("身高")),
		)
		assertNull(result.values["体温"])
		assertEquals(listOf("体温"), result.missing)
		assertEquals(BigDecimal("170"), result.values["身高"])
	}

	@Test
	fun `越界返回值并标记`() {
		val result = FieldExtractor.extract(
			"体温45",
			listOf(AsrFieldRequest("体温", min = BigDecimal("34"), max = BigDecimal("42"))),
		)
		assertEquals(BigDecimal("45"), result.values["体温"])
		assertEquals(listOf("体温"), result.outOfRange)
		assertTrue(result.missing.isEmpty())
	}

	@Test
	fun `只有下限时判越界`() {
		val result = FieldExtractor.extract(
			"体温33",
			listOf(AsrFieldRequest("体温", min = BigDecimal("34"))),
		)
		assertEquals(BigDecimal("33"), result.values["体温"])
		assertEquals(listOf("体温"), result.outOfRange)
	}

	@Test
	fun `只有上限时判越界`() {
		val result = FieldExtractor.extract(
			"体温43",
			listOf(AsrFieldRequest("体温", max = BigDecimal("42"))),
		)
		assertEquals(BigDecimal("43"), result.values["体温"])
		assertEquals(listOf("体温"), result.outOfRange)
	}

	@Test
	fun `数字取子句最后一个数字`() {
		val result = FieldExtractor.extract(
			"体温3额37.1度，脉搏80",
			listOf(AsrFieldRequest("体温"), AsrFieldRequest("脉搏")),
		)
		assertEquals(BigDecimal("37.1"), result.values["体温"])
		assertEquals(BigDecimal("80"), result.values["脉搏"])
		assertTrue(result.missing.isEmpty())
	}

	@Test
	fun `数字不跨子句取后续数字`() {
		val result = FieldExtractor.extract(
			"体温37.2，心率80",
			listOf(AsrFieldRequest("体温")),
		)
		assertEquals(BigDecimal("37.2"), result.values["体温"])
	}

	@Test
	fun `文本抽到下一个关键词前`() {
		val result = FieldExtractor.extract(
			"体温37.5，脉搏80，呼吸20，高压120，低压80，血氧98，疼痛。5、病情观察病人病情稳定，护理措施与效果。当前措施并无问题，继续使用。",
			listOf(
				AsrFieldRequest("体温"),
				AsrFieldRequest("脉搏"),
				AsrFieldRequest("呼吸"),
				AsrFieldRequest("高压"),
				AsrFieldRequest("低压"),
				AsrFieldRequest("血氧"),
				AsrFieldRequest("疼痛"),
				AsrFieldRequest("病情观察", type = AsrFieldType.TEXT),
				AsrFieldRequest("护理措施与效果", type = AsrFieldType.TEXT),
			),
		)
		assertEquals(BigDecimal("5"), result.values["疼痛"])
		assertEquals("病人病情稳定", result.values["病情观察"])
		assertEquals("当前措施并无问题，继续使用", result.values["护理措施与效果"])
		assertTrue(result.missing.isEmpty())
	}

	@Test
	fun `text 类型抽取关键词后的文本`() {
		val result = FieldExtractor.extract(
			"备注血压120",
			listOf(AsrFieldRequest("备注", type = AsrFieldType.TEXT)),
		)
		assertEquals("血压120", result.values["备注"])
		assertTrue(result.missing.isEmpty())
		assertTrue(result.outOfRange.isEmpty())
	}

	@Test
	fun `key 含正则字符按字面匹配`() {
		val result = FieldExtractor.extract(
			"血氧(SpO2)98",
			listOf(AsrFieldRequest("血氧(SpO2)")),
		)
		assertEquals(BigDecimal("98"), result.values["血氧(SpO2)"])
	}

	@Test
	fun `关键词与数值之间有停顿标点仍提取`() {
		val result = FieldExtractor.extract(
			"体温37.5，脉搏80，呼吸20，高压120，低压80，血氧98，疼痛。5、病情观察病人病情稳定，护理措施与效果。当前措施并无问题，继续使用。",
			listOf(
				AsrFieldRequest("体温"),
				AsrFieldRequest("脉搏"),
				AsrFieldRequest("呼吸"),
				AsrFieldRequest("高压"),
				AsrFieldRequest("低压"),
				AsrFieldRequest("血氧"),
				AsrFieldRequest("疼痛"),
			),
		)
		assertEquals(BigDecimal("5"), result.values["疼痛"])
		assertEquals(BigDecimal("98"), result.values["血氧"])
		assertTrue(result.missing.isEmpty())
	}

	@Test
	fun `停顿标点后不是数字不跨词误配`() {
		val result = FieldExtractor.extract(
			"体温。身高170",
			listOf(AsrFieldRequest("体温"), AsrFieldRequest("身高")),
		)
		assertNull(result.values["体温"])
		assertEquals(BigDecimal("170"), result.values["身高"])
	}

	@Test
	fun `key 前缀不误配`() {
		val result = FieldExtractor.extract(
			"体温单37",
			listOf(AsrFieldRequest("体温")),
		)
		assertNull(result.values["体温"])
		assertEquals(listOf("体温"), result.missing)
	}
}
