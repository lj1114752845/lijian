package com.ljq.his.adapter.neusoftmock

import com.ljq.his.api.integration.IntegrationCategories

/** 标准 category + action → HIS 模拟器 HTTP path / methodName。 */
object NeusoftMockOutboundRoutes {
    fun pathFor(category: String, action: String): String = when (category.trim().uppercase()) {
        IntegrationCategories.ORDER -> "/RegOrder/review"
        IntegrationCategories.BLOOD -> "/BloodPoint/BloodEvent"
        IntegrationCategories.MED_ORAL,
        IntegrationCategories.MED_INJECT,
        IntegrationCategories.INFUSION,
        IntegrationCategories.SKIN,
        IntegrationCategories.SPECIMEN,
        IntegrationCategories.CARE_OP,
        IntegrationCategories.CARE_OP_SCAN,
        -> "/Order/OrderExecuteEvent"
        else -> throw IllegalArgumentException("未知 outbound category: $category action=$action")
    }

    fun actionFor(category: String, action: String): String = when (category.trim().uppercase()) {
        IntegrationCategories.ORDER -> "regOrderOpenReview"
        IntegrationCategories.BLOOD -> "createBloodEvent"
        IntegrationCategories.MED_ORAL,
        IntegrationCategories.MED_INJECT,
        IntegrationCategories.INFUSION,
        IntegrationCategories.SKIN,
        IntegrationCategories.SPECIMEN,
        IntegrationCategories.CARE_OP,
        IntegrationCategories.CARE_OP_SCAN,
        -> "createOrderExecuteEvent"
        else -> throw IllegalArgumentException("未知 outbound category: $category action=$action")
    }
}
