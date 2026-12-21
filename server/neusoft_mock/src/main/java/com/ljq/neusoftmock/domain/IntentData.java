package com.ljq.neusoftmock.domain;

import java.util.Map;
import java.util.Objects;

/**
 * 模拟器侧出入站统一业务模型（与护理侧 his-api 的 IntentData 形状一致）。
 *
 * 阶段一只用于动作分类与校验：对外推送仍组装现行 JSON 信封
 * （action / message / eventId），护理 adapter 与护理程序完全无感。
 * obj 在模拟器中是待推送的字段快照，字段名沿用现行 message 白名单。
 * category / action 均为开放集合，动作定义由 [IntentActionRegistry] 运行时管理。
 */
public record IntentData(String category, IntentAction action, Map<String, Object> obj) {
	public IntentData {
		Objects.requireNonNull(category, "category 不能为空");
		Objects.requireNonNull(action, "action 不能为空");
		Objects.requireNonNull(obj, "obj 不能为空");
		if (!action.category().equals(category)) {
			throw new IllegalArgumentException(
					"category/action 不匹配: " + category + " / " + action.code());
		}
		for (String required : action.requiredFields()) {
			Object value = obj.get(required);
			if (value == null || value.toString().isBlank()) {
				throw new IllegalArgumentException(
						"HIS 动作 " + action.code() + " 缺必填字段: " + required);
			}
		}
	}

	/** 由厂家动作直接构造，分类只有一处来源。 */
	public static IntentData of(NeusoftAction vendorAction, Map<String, Object> obj) {
		IntentAction a = IntentActionRegistry.fromVendorAction(vendorAction);
		return new IntentData(a.category(), a, obj);
	}
}
