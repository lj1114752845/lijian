package com.ljq.neusoftmock.domain;

/** 常用业务域常量；只是预置值，分类本身是开放字符串，配置可新增任意分类。 */
public final class IntentCategories {
	public static final String PATIENT = "PATIENT";
	public static final String VISIT = "VISIT";
	public static final String MASTER_DATA = "MASTER_DATA";
	public static final String ORDER = "ORDER";
	public static final String EXECUTION = "EXECUTION";
	public static final String NURSING_TASK = "NURSING_TASK";
	public static final String CRITICAL = "CRITICAL";
	public static final String LAB = "LAB";
	public static final String EXAM = "EXAM";
	public static final String BLOOD = "BLOOD";
	public static final String SURGERY = "SURGERY";
	/** 厂家自定义长尾事件域：护理业务不变，仅规则监听（与护理侧 his-api 同口径）。 */
	public static final String CUSTOM = "CUSTOM";

	private IntentCategories() {}
}
