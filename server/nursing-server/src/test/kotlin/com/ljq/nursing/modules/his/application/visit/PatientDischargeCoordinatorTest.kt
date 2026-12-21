package com.ljq.nursing.modules.his.application.visit

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CarePlanClosureResult
import com.ljq.nursing.modules.care.application.CarePlanClosureService
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.qc.application.risk.QcRiskLifecycleService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InOrder
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class PatientDischargeCoordinatorTest {

    @Mock
    lateinit var carePlans: CarePlanClosureService

    @Mock
    lateinit var qcRisk: QcRiskService

    @Test
    fun `discharge closes care plans before clearing risk cases`() {
        val actor = AuditActor("HIS", "HIS同步", Instant.parse("2026-11-29T10:00:00Z"))
        whenever(carePlans.closeForDischarge("ZY1", actor)).thenReturn(CarePlanClosureResult(2, 3, 1))
        whenever(qcRisk.clearActiveOnDischarge("ZY1", actor)).thenReturn(1)
        val coordinator = PatientDischargeCoordinator(carePlans, qcRisk)

        coordinator.onDischarge(" ZY1 ", actor)

        val order: InOrder = inOrder(carePlans, qcRisk)
        order.verify(carePlans).closeForDischarge(eq("ZY1"), eq(actor))
        order.verify(qcRisk).clearActiveOnDischarge(eq("ZY1"), eq(actor))
    }

    @Test
    fun `discharge coordinator and risk closure join the HIS transaction`() {
        val coordinator = PatientDischargeCoordinator::class.java.getMethod("onDischarge", String::class.java, AuditActor::class.java)
        val riskClosure = QcRiskLifecycleService::class.java.getMethod("clearActiveOnDischarge", String::class.java, AuditActor::class.java)
        assertEquals(Propagation.REQUIRED, coordinator.getAnnotation(Transactional::class.java).propagation)
        assertEquals(Propagation.REQUIRED, riskClosure.getAnnotation(Transactional::class.java).propagation)
    }

    @Test
    fun `repeat discharge remains safe for both domains`() {
        val actor = AuditActor("HIS", "HIS同步", Instant.parse("2026-11-29T10:00:00Z"))
        whenever(carePlans.closeForDischarge("ZY1", actor)).thenReturn(CarePlanClosureResult(0, 0, 0))
        whenever(qcRisk.clearActiveOnDischarge("ZY1", actor)).thenReturn(0)
        val coordinator = PatientDischargeCoordinator(carePlans, qcRisk)

        coordinator.onDischarge("ZY1", actor)
        coordinator.onDischarge("ZY1", actor)

        verify(carePlans, org.mockito.kotlin.times(2)).closeForDischarge(eq("ZY1"), any())
        verify(qcRisk, org.mockito.kotlin.times(2)).clearActiveOnDischarge(eq("ZY1"), any())
    }
}
