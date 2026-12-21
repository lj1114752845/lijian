package com.ljq.nursing.modules.his.application.visit

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.his.application.sync.HisJson
import com.ljq.nursing.modules.metadata.domain.DangerLevelCodes
import com.ljq.nursing.modules.metadata.domain.NurseLevelCodes
import java.time.Instant
import java.time.LocalDate

/** HIS 就诊报文解析及状态、危险等级语义；不持有 Spring 依赖。 */
object HisVisitPayloadCodec {
    fun text(node: JsonNode, field: String): String? {
        val value = node.path(field)
        if (value.isMissingNode || value.isNull) return null
        return value.asText("").trim().ifBlank { null }
    }

    fun parseDate(raw: String?): LocalDate? = HisJson.parseDate(raw)

    fun parseInstant(raw: String?): Instant? = HisJson.parseInstant(raw)

    fun toObjectNode(mapper: ObjectMapper, body: Any?): JsonNode? = HisJson.toObjectNode(mapper, body)

    fun normalizeStatus(raw: String?): String? {
        val status = raw?.trim()?.uppercase().orEmpty()
        if (status.isEmpty()) return null
        return when (status) {
            "IN", "0", "在院", "IN_HOSPITAL" -> VisitStatuses.IN
            "OUT", "1", "出院", "DISCHARGED" -> VisitStatuses.OUT
            "WARD_IN", "入病区" -> VisitStatuses.WARD_IN
            "WARD_OUT", "出病区" -> VisitStatuses.WARD_OUT
            "TRANSFER", "转科" -> VisitStatuses.TRANSFER
            "CANCEL_WARD_OUT" -> VisitStatuses.CANCEL_WARD_OUT
            "CANCEL_WARD_IN" -> VisitStatuses.CANCEL_WARD_IN
            else -> status
        }
    }

    /** adapter 已写出现行码；非法则丢弃，不在护理侧猜 HIS 别名。 */
    fun normalizeNurseLevel(raw: String?): String? = NurseLevelCodes.canonicalOrNull(raw)

    /** danger_level 只存 DANGER/SERIOUS；厂家中文/杂码由 adapter 入站前换算。 */
    fun normalizeDangerLevel(raw: String?): String? = DangerLevelCodes.canonicalOrNull(raw)

    fun isExplicitNone(raw: String?): Boolean = DangerLevelCodes.isExplicitNone(raw)

    /** 终态语义：出院/取消入院未带时间时补当前时刻。 */
    fun terminalTime(status: String?): Instant? =
        if (status == VisitStatuses.OUT || status == VisitStatuses.CANCEL_WARD_IN) Instant.now() else null

    /**
     * 规则用危险等级三态：DANGER/SERIOUS、显式 NONE、未涉及或未识别的 null。
     * 缺字段不能被解释为“HIS 说这病人不危重”。
     */
    fun dangerKindOf(visit: JsonNode): String? {
        if (!visit.has("dangerLevel")) return null
        val raw = text(visit, "dangerLevel")
        return normalizeDangerLevel(raw) ?: if (isExplicitNone(raw)) "NONE" else null
    }
}
