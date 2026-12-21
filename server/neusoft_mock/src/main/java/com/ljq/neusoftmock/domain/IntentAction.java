package com.ljq.neusoftmock.domain;

import java.util.Set;

/**
 * 一个可注册的 HIS 动作定义（开放集合，不是 enum）。
 *
 * code 对内置项保持护理侧现行契约字符串值（HisEventCodes / HisOutboundIntents），
 * 规则引擎 source_code、种子规则、前端下拉与流水表都按这些值工作，不得改名。
 * 自定义动作可由程序在运行时通过 [IntentActionRegistry.register] 新增。
 */
public record IntentAction(
		String code,
		String category,
		Set<String> directions,
		Set<String> requiredFields,
		String description,
		boolean builtIn) {

	public IntentAction {
		if (code == null || code.isBlank()) {
			throw new IllegalArgumentException("action code 不能为空");
		}
		if (category == null || category.isBlank()) {
			throw new IllegalArgumentException("category 不能为空");
		}
		if (directions == null || directions.isEmpty()) {
			throw new IllegalArgumentException("directions 不能为空");
		}
		requiredFields = requiredFields == null ? Set.of() : Set.copyOf(requiredFields);
		directions = Set.copyOf(directions);
		description = description == null ? "" : description;
	}

	/** 便于构造自定义动作的工厂。 */
	public static IntentAction custom(String code, String category, String... directions) {
		return new IntentAction(code, category, Set.of(directions), Set.of(), "", false);
	}
}
