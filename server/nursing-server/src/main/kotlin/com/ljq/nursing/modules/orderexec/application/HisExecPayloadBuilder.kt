package com.ljq.nursing.modules.orderexec.application

/** 出站报文就诊定位快照。 */
data class HisVisitLocate(
	val patientId: String,
	val visitId: String?,
	val wardCode: String?,
	val wardName: String?,
	val deptCode: String?,
	val deptName: String?,
	val bedNo: String?,
	val visitSqNo: String?,
	val visitTypeCode: String?,
	val visitTypeName: String?,
)
