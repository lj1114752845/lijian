package com.ljq.nursing.modules.labexam.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.critical.application.CriticalValueService
import com.ljq.nursing.modules.labexam.api.dto.ExamReportVo
import com.ljq.nursing.modules.labexam.api.dto.LabExamBundleVo
import com.ljq.nursing.modules.labexam.api.dto.LabItemVo
import com.ljq.nursing.modules.labexam.api.dto.LabReportVo
import com.ljq.nursing.modules.orderexec.infra.HisLabExamJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

@Service
class LabExamService(
	private val labs: HisLabExamJdbcRepository,
	private val allergyRepo: AllergyJdbcRepository,
	private val wardScope: WardDataScope,
	private val criticalValues: CriticalValueService,
) {
	fun bundle(user: LoginUser, cureNo: String): LabExamBundleVo {
		val cure = cureNo.trim().ifBlank { throw BizException.badRequest("诊疗号不能为空") }
		val visit = allergyRepo.findVisitByCureNo(cure) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, visit.wardCode)
		// 明细一次 IN 查回再分组：原来每份报告一条 SQL，报告多的病人会打出 N+1
		val reportRows = labs.listLabReports(cure)
		val itemsByReport = labs.listLabItemsByReportIds(reportRows.map { it.reportId })
		val labReports = reportRows.map { r ->
			LabReportVo(
				reportId = r.reportId,
				cureNo = r.cureNo,
				applyNo = r.applyNo,
				reportTime = r.reportTime,
				labDoctorName = r.labDoctorName,
				sourceUrl = r.sourceUrl,
				items = itemsByReport[r.reportId].orEmpty().map {
					LabItemVo(
						itemCode = it.itemCode,
						itemName = it.itemName,
						resultValue = it.resultValue,
						resultUnit = it.resultUnit,
						refRange = it.refRange,
						abnormalFlag = it.abnormalFlag,
					)
				},
			)
		}
		val examReports = labs.listExamReports(cure).map {
			ExamReportVo(
				reportId = it.reportId,
				cureNo = it.cureNo,
				applyNo = it.applyNo,
				examCode = it.examCode,
				examName = it.examName,
				findings = it.findings,
				conclusion = it.conclusion,
				reportTime = it.reportTime,
				reportDoctorName = it.reportDoctorName,
				reportImageUrl = it.reportImageUrl,
				imageNo = it.imageNo,
			)
		}
		return LabExamBundleVo(
			labs = labReports,
			exams = examReports,
			criticalValues = criticalValues.records(cure),
		)
	}
}
