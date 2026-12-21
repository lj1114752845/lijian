package com.ljq.nursing.modules.his.application.visit

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import org.springframework.stereotype.Component

/** HIS 就诊科室/病区字典补全；病区写入使用 WARD 类型并关联所属科室。 */
@Component
class HisVisitOrgSync(
    private val depts: DeptJdbcRepository,
) {
    /** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
    private val actor: AuditActor
        get() = AuditActor(empNo = "HIS", name = "HIS同步")

    fun ensure(wardCode: String?, wardName: String?, deptCode: String?, deptName: String?) {
        val ward = wardCode?.trim()?.ifBlank { null } ?: return
        if (depts.findByHisCode(ward) != null || depts.findByCode(ward) != null) return
        var parentId: Long? = null
        val dept = deptCode?.trim()?.ifBlank { null }
        if (dept != null) {
            val existingDept = depts.findByHisCode(dept) ?: depts.findByCode(dept)
            parentId = existingDept?.id ?: depts.insertHis(
                code = dept,
                hisCode = dept,
                name = deptName?.trim()?.ifBlank { null } ?: dept,
                type = "DEPT",
                parentId = null,
                enabled = 1,
                sortOrder = 0,
                actor = actor,
            )
        }
        depts.insertHis(
            code = ward,
            hisCode = ward,
            name = wardName?.trim()?.ifBlank { null } ?: ward,
            type = "WARD",
            parentId = parentId,
            enabled = 1,
            sortOrder = 0,
            actor = actor,
        )
    }
}
