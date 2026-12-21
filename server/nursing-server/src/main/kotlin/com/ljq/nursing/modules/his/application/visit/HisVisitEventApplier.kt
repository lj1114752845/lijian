package com.ljq.nursing.modules.his.application.visit

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.springframework.stereotype.Component

/** 就诊事件入口编排；本身不持有事务，由 Spring 注入的同步服务公开入口统一开启。 */
@Component
class HisVisitEventApplier(
    private val writer: HisPatientVisitWriter,
    private val orgSync: HisVisitOrgSync,
    private val sideEffects: HisVisitSideEffects,
    private val visits: CoreVisitJdbcRepository,
) {
    internal fun apply(eventCode: String, body: JsonNode): HisApplySummary {
        val patient = body.path("patient")
        val visit = body.path("visit")
        val visitWritable = visit.isObject && visit.size() > 0
        val cureNo = HisVisitPayloadCodec.text(visit, "visitNo")
            ?: HisVisitPayloadCodec.text(body, "visitNo")
            ?: throw BizException.badRequest("visitNo 不能为空")
        val wardBefore = visits.findWardCodeByCureNo(cureNo)

        if (!visitWritable) {
            if (eventCode == VisitActions.TRANSFER_OUT_NOTIFIED) {
                return notificationSummary(eventCode, body, cureNo, wardBefore)
            }
            throw BizException.badRequest("$eventCode 必须携带非空 visit 块")
        }

        val written = writer.write(eventCode, cureNo, body)
        orgSync.ensure(
            wardCode = written.wardCode,
            wardName = written.wardName,
            deptCode = written.deptCode,
            deptName = written.deptName,
        )
        writer.applyPostWrite(written.visitId, body)
        sideEffects.applyEventEffects(eventCode, cureNo)

        // 写后病区以库内为准，新就诊/库内暂缺时回落报文值。
        val wardAfter = visits.findWardCodeByCureNo(cureNo) ?: written.wardCode
        val op = sideEffects.realtimeOp(eventCode)
        sideEffects.notifyWardChange(cureNo, wardBefore, wardAfter, op)
        val trigger = sideEffects.writtenTrigger(
            eventCode = eventCode,
            patientId = written.patientId,
            visitId = written.visitId,
            cureNo = cureNo,
            wardBefore = wardBefore,
            wardAfter = wardAfter,
            dangerLevel = HisVisitPayloadCodec.text(visit, "dangerLevel"),
            dangerKind = HisVisitPayloadCodec.dangerKindOf(visit),
        )
        return HisApplySummary(
            created = (if (written.createdPatient) 1 else 0) + (if (written.createdVisit) 1 else 0),
            updated = (if (written.patientIdProvided && !written.createdPatient) 1 else 0) +
                (if (!written.createdVisit) 1 else 0),
            ruleTrigger = trigger,
        )
    }

    private fun notificationSummary(
        eventCode: String,
        body: JsonNode,
        cureNo: String,
        wardBefore: String?,
    ): HisApplySummary {
        val patient = body.path("patient")
        val visit = body.path("visit")
        val patientId = HisVisitPayloadCodec.text(patient, "patientId")
            ?: HisVisitPayloadCodec.text(visit, "patientId")
            ?: HisVisitPayloadCodec.text(body, "patientId")
            ?: visits.findPatientIdByCureNo(cureNo)
            ?: throw BizException.badRequest("patientId 不能为空（须带 patientId 或已有就诊）")
        val existing = visits.findVisitIdByCureNo(cureNo)
            ?: throw BizException.badRequest("就诊不存在: $cureNo")
        val fromWard = HisVisitPayloadCodec.text(body.path("from"), "wardCode") ?: wardBefore
        val toWard = HisVisitPayloadCodec.text(body.path("to"), "wardCode")
            ?: HisVisitPayloadCodec.text(body, "wardCode")
        return HisApplySummary(
            ruleTrigger = sideEffects.notificationTrigger(
                eventCode = eventCode,
                patientId = patientId,
                visitId = existing,
                cureNo = cureNo,
                fromWard = fromWard,
                toWard = toWard,
            ),
        )
    }
}
