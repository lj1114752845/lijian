package com.ljq.asr

/**
 * 轻量 ITN：把口述里的中文数字归一为阿拉伯数字，供字段抽取。
 * 只转换长度 >= 2 的数字串，或紧跟单位的单字（如「二度」），
 * 避免把「一直」「一起」这类词误转成数字。
 */
object Itn {
    private val DIGIT = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '幺' to 1, '二' to 2, '两' to 2,
        '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )
    private val UNIT = mapOf('十' to 10, '百' to 100, '千' to 1000, '万' to 10000, '亿' to 100000000)
    private const val NUM_CHARS = "零〇一幺二两三四五六七八九十百千万亿"
    private const val NUM_RUN = "[$NUM_CHARS]+"
    private const val UNIT_AFTER = "度点厘公分毫斤克岁次分秒个元升摩"

    fun normalize(input: String): String {
        var text = toHalfWidth(input)
        // 口语小数：三十七度二 / 三十七点二 → 37.2；体温37度2 → 37.2
        text = Regex("($NUM_RUN)[度点]([零〇一幺二两三四五六七八九])").replace(text) { m ->
            val base = parseRun(m.groupValues[1]) ?: return@replace m.value
            "$base.${DIGIT.getValue(m.groupValues[2][0])}"
        }
        text = Regex("(\\d+)[度点]([零〇一幺二两三四五六七八九\\d])").replace(text) { m ->
            val tail = m.groupValues[2][0]
            val digit = if (tail.isDigit()) tail.toString() else DIGIT.getValue(tail).toString()
            m.groupValues[1] + "." + digit
        }
        // 其余中文数字串
        val src = text
        text = Regex(NUM_RUN).replace(src) { m ->
            val run = m.value
            val next = src.getOrNull(m.range.last + 1)
            val shouldConvert = run.length > 1 || (next != null && next in UNIT_AFTER)
            if (shouldConvert) parseRun(run) ?: run else run
        }
        return text
    }

    fun parseRun(run: String): String? {
        if (run.isEmpty()) return null
        if (run.all { it in DIGIT }) return run.map { DIGIT.getValue(it) }.joinToString("")

        var total = 0L
        var section = 0L
        var number = 0L
        var lastUnit = 0L
        for (c in run) {
            val d = DIGIT[c]
            when {
                d != null -> number = d.toLong()
                c in UNIT -> {
                    val unit = UNIT.getValue(c).toLong()
                    if (unit >= 10000) {
                        section = (section + number) * unit
                        total += section
                        section = 0
                    } else {
                        section += (if (number == 0L) 1L else number) * unit
                    }
                    number = 0
                    lastUnit = unit
                }
                else -> return null
            }
        }
        // 口语省略单位：一百二=120，两千三=2300，三万五=35000
        if (number > 0 && lastUnit >= 100) number *= lastUnit / 10
        return (total + section + number).toString()
    }

    private fun toHalfWidth(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            sb.append(
                when (c) {
                    in '０'..'９' -> ('0' + (c - '０'))
                    '．' -> '.'
                    '％' -> '%'
                    else -> c
                }
            )
        }
        return sb.toString()
    }
}
