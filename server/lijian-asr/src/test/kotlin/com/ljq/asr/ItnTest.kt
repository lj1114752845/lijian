package com.ljq.asr

import kotlin.test.Test
import kotlin.test.assertEquals

class ItnTest {
    @Test
    fun `中文数字转阿拉伯数字`() {
        assertEquals("体温37，身高180。", Itn.normalize("体温三十七，身高一百八。"))
    }

    @Test
    fun `口语小数转成小数点`() {
        assertEquals("体温37.2", Itn.normalize("体温三十七度二"))
        assertEquals("体温37.2", Itn.normalize("体温三十七点二"))
        assertEquals("体温37.2", Itn.normalize("体温37度2"))
    }

    @Test
    fun `单字不误转`() {
        assertEquals("一直疼，一会儿就好", Itn.normalize("一直疼，一会儿就好"))
    }

    @Test
    fun `口语省略单位`() {
        assertEquals("120", Itn.normalize("一百二"))
        assertEquals("2300", Itn.normalize("两千三"))
        assertEquals("125", Itn.normalize("一百二十五"))
    }

    @Test
    fun `已归一文本保持不变`() {
        assertEquals("体温37.2，心率78。", Itn.normalize("体温37.2，心率78。"))
    }
}
