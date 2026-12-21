package com.ljq.nursing.modules.his.application.visit

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.patient.infra.core.CorePatientJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Instant

/** 患者/就诊写库与字段映射；事务由 HisPatientVisitSyncService 公开入口持有。 */
@Component
class HisPatientVisitWriter(
    private val patients: CorePatientJdbcRepository,
    private val visits: CoreVisitJdbcRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
    private val actor: AuditActor
        get() = AuditActor(empNo = "HIS", name = "HIS同步")

    internal fun write(eventCode: String, cureNo: String, body: JsonNode): VisitWriteResult {
        val patient = body.path("patient")
        val visit = body.path("visit")
        val patientIdProvided = patient.has("patientId")
        var createdPatient = false
        var pendingPatientId = HisVisitPayloadCodec.text(patient, "patientId")
            ?: HisVisitPayloadCodec.text(visit, "patientId")
            ?: HisVisitPayloadCodec.text(body, "patientId")
        if (patientIdProvided) {
            val pid = HisVisitPayloadCodec.text(patient, "patientId")
                ?: throw BizException.badRequest("patient.patientId 不能为空")
            createdPatient = patients.upsertPatient(
                patientId = pid,
                medicalRecordNo = HisVisitPayloadCodec.text(patient, "medicalRecordNo"),
                name = HisVisitPayloadCodec.text(patient, "name") ?: pid,
                sex = HisVisitPayloadCodec.text(patient, "genderName"),
                sexCode = HisVisitPayloadCodec.text(patient, "genderCode"),
                birthDate = HisVisitPayloadCodec.parseDate(HisVisitPayloadCodec.text(patient, "birthDate")),
                ageText = HisVisitPayloadCodec.text(patient, "ageText"),
                phone = HisVisitPayloadCodec.text(patient, "phone"),
                idNo = HisVisitPayloadCodec.text(patient, "idCardNo"),
                sensitivity = HisVisitPayloadCodec.text(patient, "allergyText"),
                actor = actor,
            )
            pendingPatientId = pid
        }
        val patientId = pendingPatientId ?: visits.findPatientIdByCureNo(cureNo)
            ?: throw BizException.badRequest("patientId 不能为空（须带 patientId 或已有就诊）")
        val fields = VisitFields.of(eventCode, visit, body)
        val existingVisitId = visits.findVisitIdByCureNo(cureNo)
        var createdVisit = false
        val visitId: Long
        if (existingVisitId == null) {
            // 入院形状才允许建就诊：患者完整 + 病区齐备；否则拒绝，避免半截就诊。
            if (HisVisitPayloadCodec.text(patient, "patientId") == null ||
                HisVisitPayloadCodec.text(patient, "name") == null ||
                fields.wardCode == null
            ) {
                throw BizException.badRequest("就诊不存在且报文非入院形状（须带 patient 块与 wardCode）：$cureNo")
            }
            visitId = insertVisit(patientId, cureNo, fields)
            createdVisit = true
        } else {
            visitId = existingVisitId
            updateVisit(visitId, patientId, fields)
        }
        return VisitWriteResult(
            patientId = patientId,
            visitId = visitId,
            createdPatient = createdPatient,
            createdVisit = createdVisit,
            patientIdProvided = patientIdProvided,
            wardCode = fields.wardCode,
            wardName = fields.wardName,
            deptCode = fields.deptCode,
            deptName = fields.deptName,
        )
    }

    /** 保持组织补全后的既有调整顺序：危险等级、出院时间清空、值班医护。 */
    internal fun applyPostWrite(visitId: Long, body: JsonNode) {
        val visit = body.path("visit")
        clearDangerIfExplicit(visitId, visit)
        // 取消出院报文带显式清空标记，out_time 置 NULL；COALESCE 更新表达不了清空。
        if (visit.path("clearOutTime").asBoolean(false)) {
            visits.clearOutTime(visitId)
        }
        if (body.path("staff").isArray) {
            applyDutyStaff(visitId, body.path("staff"))
        }
    }

    internal data class VisitWriteResult(
        val patientId: String,
        val visitId: Long,
        val createdPatient: Boolean,
        val createdVisit: Boolean,
        val patientIdProvided: Boolean,
        val wardCode: String?,
        val wardName: String?,
        val deptCode: String?,
        val deptName: String?,
    )

    private data class VisitFields(
        val hisVisitId: String?,
        val status: String?,
        val deptCode: String?,
        val deptName: String?,
        val wardCode: String?,
        val wardName: String?,
        val bedNo: String?,
        val roomNo: String?,
        val inTime: Instant?,
        val outTime: Instant?,
        val wardInTime: Instant?,
        val inDiag: String?,
        val inDiagCode: String?,
        val admitSource: String?,
        val insuranceType: String?,
        val nurseLevel: String?,
        val dangerLevel: String?,
        val dietCode: String?,
        val dietName: String?,
        val visitTimes: Int?,
        val visitSqNo: String?,
        val visitTypeCode: String?,
        val visitTypeName: String?,
    ) {
        companion object {
            fun of(eventCode: String, visit: JsonNode, body: JsonNode): VisitFields {
                val wardCode = HisVisitPayloadCodec.text(visit, "wardCode")
                    ?: HisVisitPayloadCodec.text(body, "wardCode")
                // 转科必须携带新病区，否则按当前病区归集的读路径会继续沿用旧病区。
                if (eventCode == VisitActions.TRANSFERRED && wardCode.isNullOrBlank()) {
                    throw BizException.badRequest("转科报文必须携带新病区 wardCode")
                }
                val status = HisVisitPayloadCodec.normalizeStatus(
                    HisVisitPayloadCodec.text(visit, "status") ?: HisVisitPayloadCodec.text(body, "status"),
                )
                val inDiag = HisVisitPayloadCodec.text(visit, "diagnosis")
                return VisitFields(
                    hisVisitId = HisVisitPayloadCodec.text(visit, "visitId"),
                    status = status,
                    deptCode = HisVisitPayloadCodec.text(visit, "deptCode") ?: HisVisitPayloadCodec.text(body, "deptCode"),
                    deptName = HisVisitPayloadCodec.text(visit, "deptName") ?: HisVisitPayloadCodec.text(body, "deptName"),
                    wardCode = wardCode,
                    wardName = HisVisitPayloadCodec.text(visit, "wardName") ?: HisVisitPayloadCodec.text(body, "wardName"),
                    bedNo = HisVisitPayloadCodec.text(visit, "bedNo") ?: HisVisitPayloadCodec.text(body, "bedNo"),
                    roomNo = HisVisitPayloadCodec.text(visit, "roomNo"),
                    inTime = HisVisitPayloadCodec.parseInstant(HisVisitPayloadCodec.text(visit, "admitTime")),
                    outTime = HisVisitPayloadCodec.parseInstant(
                        HisVisitPayloadCodec.text(visit, "dischargeTime") ?: HisVisitPayloadCodec.text(body, "dischargeTime"),
                    ) ?: HisVisitPayloadCodec.terminalTime(status),
                    wardInTime = HisVisitPayloadCodec.parseInstant(HisVisitPayloadCodec.text(visit, "wardInTime")),
                    inDiag = inDiag,
                    inDiagCode = HisVisitPayloadCodec.text(visit, "diagnosisCode"),
                    admitSource = HisVisitPayloadCodec.text(visit, "admitSource"),
                    insuranceType = HisVisitPayloadCodec.text(visit, "insuranceType"),
                    nurseLevel = HisVisitPayloadCodec.normalizeNurseLevel(HisVisitPayloadCodec.text(visit, "nurseLevel")),
                    dangerLevel = HisVisitPayloadCodec.normalizeDangerLevel(HisVisitPayloadCodec.text(visit, "dangerLevel")),
                    dietCode = HisVisitPayloadCodec.text(visit, "dietCode"),
                    dietName = HisVisitPayloadCodec.text(visit, "dietName"),
                    visitTimes = visit.path("visitTimes").takeIf { it.isNumber }?.asInt(),
                    visitSqNo = HisVisitPayloadCodec.text(visit, "visitSqNo"),
                    visitTypeCode = HisVisitPayloadCodec.text(visit, "visitTypeCode"),
                    visitTypeName = HisVisitPayloadCodec.text(visit, "visitTypeName"),
                )
            }
        }
    }

    private fun insertVisit(patientId: String, cureNo: String, fields: VisitFields): Long = visits.insertVisit(
        patientId = patientId,
        hisVisitId = fields.hisVisitId,
        cureNo = cureNo,
        status = fields.status ?: VisitStatuses.IN,
        deptCode = fields.deptCode,
        deptName = fields.deptName,
        wardCode = fields.wardCode,
        wardName = fields.wardName,
        bedNo = fields.bedNo,
        roomNo = fields.roomNo,
        inTime = fields.inTime,
        outTime = fields.outTime,
        wardInTime = fields.wardInTime ?: fields.inTime,
        inDiag = fields.inDiag,
        inDiagCode = fields.inDiagCode,
        mainDiag = fields.inDiag,
        mainDiagCode = fields.inDiagCode,
        admitSource = fields.admitSource,
        insuranceType = fields.insuranceType,
        nurseLevel = fields.nurseLevel,
        dangerLevel = fields.dangerLevel,
        dietCode = fields.dietCode,
        dietName = fields.dietName,
        visitTimes = fields.visitTimes,
        actor = actor,
        visitSqNo = fields.visitSqNo,
        visitTypeCode = fields.visitTypeCode,
        visitTypeName = fields.visitTypeName,
    )

    private fun updateVisit(visitId: Long, patientId: String, fields: VisitFields) = visits.updateVisit(
        visitId = visitId,
        patientId = patientId,
        hisVisitId = fields.hisVisitId,
        status = fields.status,
        deptCode = fields.deptCode,
        deptName = fields.deptName,
        wardCode = fields.wardCode,
        wardName = fields.wardName,
        bedNo = fields.bedNo,
        roomNo = fields.roomNo,
        inTime = fields.inTime,
        outTime = fields.outTime,
        wardInTime = fields.wardInTime,
        inDiag = fields.inDiag,
        inDiagCode = fields.inDiagCode,
        mainDiag = fields.inDiag,
        mainDiagCode = fields.inDiagCode,
        admitSource = fields.admitSource,
        insuranceType = fields.insuranceType,
        nurseLevel = fields.nurseLevel,
        dangerLevel = fields.dangerLevel,
        dietCode = fields.dietCode,
        dietName = fields.dietName,
        visitTimes = fields.visitTimes,
        actor = actor,
        visitSqNo = fields.visitSqNo,
        visitTypeCode = fields.visitTypeCode,
        visitTypeName = fields.visitTypeName,
    )

    /** HIS 显式无危重时置空；未识别值只告警并保留原值。 */
    private fun clearDangerIfExplicit(visitId: Long, visit: JsonNode) {
        if (!visit.has("dangerLevel")) return
        val raw = HisVisitPayloadCodec.text(visit, "dangerLevel").orEmpty()
        if (HisVisitPayloadCodec.normalizeDangerLevel(raw) != null) return
        if (HisVisitPayloadCodec.isExplicitNone(raw)) {
            visits.clearDangerLevel(visitId)
        } else {
            log.warn("未识别的 HIS dangerLevel={}，visitId={} 保留原值", raw, visitId)
        }
    }

    private fun applyDutyStaff(visitId: Long, staffNode: JsonNode) {
        var doctorEmpNo: String? = null
        var doctorName: String? = null
        var nurseEmpNo: String? = null
        var nurseName: String? = null
        var setDoctor = false
        var setNurse = false
        for (item in staffNode) {
            val role = HisVisitPayloadCodec.text(item, "role")?.uppercase() ?: continue
            val empNo = HisVisitPayloadCodec.text(item, "staffId")
            val name = HisVisitPayloadCodec.text(item, "staffName")
            when {
                role.contains("DOC") || role == "ATTENDING" || role == "RESIDENT" -> {
                    setDoctor = true
                    doctorEmpNo = empNo
                    doctorName = name
                }
                role.contains("NUR") -> {
                    setNurse = true
                    nurseEmpNo = empNo
                    nurseName = name
                }
            }
        }
        visits.updateDutyStaff(
            visitId = visitId,
            doctorEmpNo = doctorEmpNo,
            doctorName = doctorName,
            nurseEmpNo = nurseEmpNo,
            nurseName = nurseName,
            setDoctor = setDoctor,
            setNurse = setNurse,
            actor = actor,
        )
    }
}
