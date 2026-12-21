package com.ljq.neusoftmock.domain;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 联调演示模板：3 科室 / 6 病区（字典不变）+ 可开立医嘱等。
 * 呼吸内科-呼吸一病区（W01）推 20 病人与完整职工；其余 5 病区各 1 病人 + 3 职工。
 * 共 25 病人 / 28 职工，见 {@link #patients()} 与 {@link #orgEmployees()}。
 */
public final class DemoCatalog {
	private DemoCatalog() {}

	/** 与护理侧 AppTimeZone 同口径：报文本地时间按 Asia/Shanghai 解析。 */
	private static final ZoneId MOCK_ZONE = ZoneId.of("Asia/Shanghai");
	private static final DateTimeFormatter LOCAL_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
	/** 入院时间相对入院事件推送时刻往前推的天数（演示病人在院 11 天）。 */
	private static final int ADMIT_DAYS_AGO = 11;

	/** 病区主责医/护（入院报文默认责任人）；护士工号取该病区护士列表首个。 */
	private static final List<WardSlot> WARDS = List.of(
			new WardSlot("D01", "呼吸内科", "W01", "呼吸一病区", "D1001", "钱医生", "N2001", "赵护士"),
			new WardSlot("D01", "呼吸内科", "W02", "呼吸二病区", "D1002", "孙医生", "N2011", "钱护士"),
			new WardSlot("D02", "普通外科", "W03", "普外一病区", "D1003", "周医生", "N2021", "孙护士"),
			new WardSlot("D02", "普通外科", "W04", "普外二病区", "D1004", "吴医生", "N2031", "李护士"),
			new WardSlot("D03", "心血管内科", "W05", "心内一病区", "D1005", "郑医生", "N2041", "王护士"),
			new WardSlot("D03", "心血管内科", "W06", "心内二病区", "D1006", "冯医生", "N2051", "陈护士")
	);

	/** 演示重点病区：WARDS 中的呼吸内科-呼吸一病区；只有它给全量病人与职工。 */
	private static final int FOCUS_WARD_INDEX = 0;
	private static final int FOCUS_PATIENT_COUNT = 20;

	/** 仅重点病区配副医；其余病区 1 医生 + 1 护士长 + 1 护士。 */
	private static final String[] SECOND_DOCTOR = {"韩医生"};
	private static final String[] HEAD_NURSE = {"刘护士长", "何护士长", "吕护士长", "施护士长", "孔护士长", "严护士长"};
	/** 重点病区除首名护士外的补充护士，共 9 人 → N2002–N2010。 */
	private static final String[] NURSE_EXTRA = {
			"周敏", "吴静", "郑丽", "冯艳", "褚霞", "卫芳", "蒋娜", "沈秀英", "韩超"
	};

	private static final String[] SURNAMES = {
			"张", "李", "王", "赵", "陈", "周", "吴", "郑", "冯", "褚",
			"卫", "蒋", "沈", "韩", "杨", "朱", "秦", "尤", "许", "何",
			"吕", "施", "孔", "曹", "严", "华", "金", "魏", "陶", "姜"
	};
	private static final String[] GIVEN = {
			"伟", "芳", "娜", "敏", "静", "丽", "强", "磊", "军", "洋",
			"勇", "艳", "杰", "涛", "明", "超", "秀英", "霞", "平", "刚"
	};

	/** 诊断池：名称 / ICD / 默认护理级别 / 病情 */
	private static final String[][] DX = {
			{"社区获得性肺炎", "J18.900", "II", "病重"},
			{"慢性心力衰竭", "I50.900", "I", "病危"},
			{"2型糖尿病伴血糖控制不佳", "E11.900", "II", "普通"},
			{"脑梗死", "I63.900", "I", "病重"},
			{"急性胆囊炎", "K81.000", "II", "普通"},
			{"高血压病3级 极高危", "I10.x00", "II", "普通"},
			{"慢性阻塞性肺疾病急性加重", "J44.100", "I", "病重"},
			{"甲状腺功能亢进症", "E05.900", "III", "普通"},
			{"急性胰腺炎", "K85.900", "I", "病重"},
			{"系统性红斑狼疮", "M32.900", "II", "普通"},
			{"帕金森病", "G20.x00", "I", "普通"},
			{"支气管哮喘急性发作", "J45.901", "II", "病重"},
			{"慢性肾脏病5期", "N18.500", "I", "病危"},
			{"肝硬化失代偿期", "K74.600", "I", "病重"},
			{"溃疡性结肠炎", "K51.900", "II", "普通"},
			{"急性心肌梗死", "I21.900", "特级", "病危"},
			{"股骨颈骨折", "S72.000", "I", "普通"},
			{"急性阑尾炎", "K35.800", "II", "普通"},
			{"乳腺癌术后化疗", "C50.900", "II", "普通"},
			{"消化道出血", "K92.200", "I", "病危"},
	};

	private static final String[] ALLERGIES = {
			"", "青霉素", "磺胺", "阿司匹林", "碘造影剂", "头孢类", "海鲜", "酒精", "乳制品", "紫杉醇"
	};
	private static final String[][] DIETS = {
			{"REGULAR", "普食"}, {"SOFT", "半流食"}, {"LOW_SALT", "低盐饮食"}, {"DIABETIC", "糖尿病饮食"},
			{"LOW_FAT", "低脂饮食"}, {"NPO", "禁食"}, {"LOW_PROTEIN", "低蛋白饮食"}, {"HIGH_PROTEIN", "高蛋白饮食"}
	};
	private static final String[] INSURANCE = {"职工医保", "居民医保", "自费", "职工医保", "居民医保"};
	private static final String[] ADMIT_SRC = {"门诊", "急诊", "门诊", "转院", "急诊"};

	/**
	 * HIS 一键推组织用的职工清单：科室病区字典不变，仅精简人员。
	 * 呼吸一病区（W01）全量 13 人 = 2 DOCTOR + 1 HEAD_NURSE + 10 NURSE；
	 * 其余 5 病区各 3 人 = 1 DOCTOR + 1 HEAD_NURSE + 1 NURSE，合计 28 人。
	 * 工号：主医 D1001–D1006，副医仅 D1011，护士长 H3001–H3006，
	 * 护士 W01 为 N2001–N2010，其余病区沿用 WARDS 的 nurseCode。
	 * 病人报文引用的 doctorCode / nurseCode 必须能在本清单里找到。
	 */
	public static List<Map<String, Object>> orgEmployees() {
		List<Map<String, Object>> out = new ArrayList<>(13 + (WARDS.size() - 1) * 3);
		for (int wi = 0; wi < WARDS.size(); wi++) {
			WardSlot w = WARDS.get(wi);
			boolean full = wi == FOCUS_WARD_INDEX;
			out.add(emp(w.doctorCode, w.doctorName, w.deptCode, w.wardCode, "DOCTOR"));
			if (full) {
				out.add(emp("D1011", SECOND_DOCTOR[0], w.deptCode, w.wardCode, "DOCTOR"));
			}
			out.add(emp("H300" + (wi + 1), HEAD_NURSE[wi], w.deptCode, w.wardCode, "HEAD_NURSE"));
			if (full) {
				out.add(emp(w.nurseCode, w.nurseName, w.deptCode, w.wardCode, "NURSE"));
				for (int ni = 0; ni < NURSE_EXTRA.length; ni++) {
					out.add(emp(String.format("N2%03d", ni + 2),
							NURSE_EXTRA[ni] + "护士", w.deptCode, w.wardCode, "NURSE"));
				}
			} else {
				out.add(emp(w.nurseCode, w.nurseName, w.deptCode, w.wardCode, "NURSE"));
			}
		}
		return out;
	}

	private static Map<String, Object> emp(
			String code, String name, String dept, String ward, String staffType) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("emplId", code);
		m.put("emplCode", code);
		m.put("emplName", name);
		m.put("deptCode", dept);
		m.put("wardCode", ward);
		m.put("staffType", staffType);
		return m;
	}

	/** 呼吸一病区 20 人，其余 5 病区各 1 人，共 25 人；科室病区字典不变。 */
	public static List<Map<String, Object>> patients() {
		List<Map<String, Object>> out = new ArrayList<>(FOCUS_PATIENT_COUNT + WARDS.size() - 1);
		int seq = 1;
		for (int wi = 0; wi < WARDS.size(); wi++) {
			WardSlot w = WARDS.get(wi);
			int count = wi == FOCUS_WARD_INDEX ? FOCUS_PATIENT_COUNT : 1;
			for (int i = 1; i <= count; i++) {
				out.add(buildPatient(seq, w, i));
				seq++;
			}
		}
		return out;
	}

	public static Map<String, Object> patient(String id) {
		for (Map<String, Object> p : patients()) {
			if (id.equals(p.get("id"))) {
				return new LinkedHashMap<>(p);
			}
		}
		return null;
	}

	public static List<Map<String, Object>> orders() {
		List<Map<String, Object>> out = new ArrayList<>();
		out.add(order("skin", "药品·皮试", "青霉素皮试", "DRUG", "YP_QMS", "0.1", "ml", "ONCE", "立即", "ID", "皮内", true));
		out.add(order("oral", "药品·口服", "阿莫西林胶囊", "DRUG", "YP_AMX", "0.5", "g", "ONCE", "立即", "PO", "口服", false));
		out.add(orderSt());
		out.add(order("im", "药品·肌注", "庆大霉素注射液", "DRUG", "YP_GM", "80", "mg", "ONCE", "立即", "IM", "肌内注射", false));
		out.add(order("im2", "药品·肌注·二", "维生素B12注射液", "DRUG", "YP_B12", "0.5", "mg", "ONCE", "立即", "IM", "肌内注射", false));
		out.add(ivCombo());
		out.add(ivCombo2());
		out.add(order("care", "护理·翻身", "翻身拍背 q2h", "CARE", "CARE_TURN", "1", "次", "Q2H", "每2小时", "CARE", "护理", false));
		// 护理治疗两类演示：无器具码→CARE_OP；带器具码→CARE_OP_SCAN（分类归 adapter）
		out.add(order("care_op", "护理·体位", "体位摆放 q2h", "CARE", "CARE_POS", "1", "次", "Q2H", "每2小时", "CARE", "护理", false));
		Map<String, Object> neb = order("care_scan", "护理·雾化", "雾化吸入操作", "CARE", "CARE_NEB", "1", "次", "BID", "每日2次", "CARE", "护理", false);
		neb.put("barcode", "BCNEB001");
		out.add(neb);
		out.add(order("lab", "检验·血钾", "血钾测定", "LAB", "K", "1", "项", "ONCE", "立即", "DRAW", "抽血", false));
		out.add(order("lab2", "检验·血常规", "血常规", "LAB", "CBC", "1", "项", "ONCE", "立即", "DRAW", "抽血", false));
		out.add(order("exam", "检查·胸部CT", "胸部CT平扫", "EXAM", "CT_CHEST", "1", "项", "ONCE", "立即", "EXAM", "检查", false));
		out.addAll(bloodOrderTemplates());
		return out;
	}

	/**
	 * 床旁联调一键包：药品闭环模板 + 抽血执行单模板 + 用血成分。
	 * 同病人多条，覆盖口服/注射/两组输液/皮试/多管抽血/多袋血。
	 */
	public static List<String> bedsideDrugTemplateIds() {
		// 含用血医嘱：输血执行虽独立 lmn_blood_*，但执行单/作废仍挂钩医嘱（OD0084 级联血袋）
		// 含护理治疗两类：care_op(无码)/care_scan(带器具码)，分类归 adapter
		return List.of("oral", "oral_st", "im", "im2", "iv", "iv2", "skin", "blood_rbc", "care_op", "care_scan");
	}

	public static List<String> bedsideLabTemplateIds() {
		return List.of("lab", "lab2");
	}

	public static List<String> bedsideBloodProductIds() {
		return bloodProducts().stream().map(p -> String.valueOf(p.get("id"))).toList();
	}

	/** 用血成分小目录（申请 / 发血共用）。 */
	public static List<Map<String, Object>> bloodProducts() {
		return List.of(
				bloodProduct("rbc", "去白悬浮红细胞", "RBC-LW", "A", "POS", "1.5U"),
				bloodProduct("plasma", "新鲜冰冻血浆", "FFP", "A", "POS", "200ml"),
				bloodProduct("plt", "单采血小板", "PLT-A", "A", "POS", "1治疗量")
		);
	}

	public static Map<String, Object> bloodProduct(String id) {
		if (id != null && !id.isBlank()) {
			for (Map<String, Object> p : bloodProducts()) {
				if (id.equals(p.get("id"))) {
					return new LinkedHashMap<>(p);
				}
			}
		}
		return new LinkedHashMap<>(bloodProducts().get(0));
	}

	private static List<Map<String, Object>> bloodOrderTemplates() {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> p : bloodProducts()) {
			Map<String, Object> o = order(
					"blood_" + p.get("id"),
					"用血·" + p.get("productName"),
					String.valueOf(p.get("productName")),
					"BLOOD",
					String.valueOf(p.get("productCode")),
					String.valueOf(p.get("volumeText")),
					"",
					"ONCE",
					"立即",
					"IV",
					"静脉输血",
					false);
			o.put("bloodProductId", p.get("id"));
			o.put("bloodType", p.get("bloodType"));
			o.put("rh", p.get("rh"));
			o.put("volumeText", p.get("volumeText"));
			out.add(o);
		}
		return out;
	}

	private static Map<String, Object> bloodProduct(
			String id, String productName, String productCode, String bloodType, String rh, String volumeText) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", id);
		m.put("label", "用血·" + productName);
		m.put("productName", productName);
		m.put("productCode", productCode);
		m.put("bloodType", bloodType);
		m.put("rh", rh);
		m.put("volumeText", volumeText);
		m.put("orderTemplateId", "blood_" + id);
		return m;
	}

	public static Map<String, Object> order(String id) {
		if (id != null && !id.isBlank()) {
			for (Map<String, Object> o : orders()) {
				if (id.equals(o.get("id"))) {
					return new LinkedHashMap<>(o);
				}
			}
		}
		return new LinkedHashMap<>(orders().get(0));
	}

	public static List<Map<String, Object>> criticals() {
		return List.of(
				Map.of("id", "k", "label", "检验危急值·血钾", "action", "createLabCrisis", "kind", "LAB", "itemName", "血钾", "resultValue", "6.8"),
				Map.of("id", "ct", "label", "检查危急值·占位", "action", "createExaminationCrisis", "kind", "EXAM", "itemName", "胸部CT", "resultValue", "占位性病变")
		);
	}

	public static List<Map<String, Object>> labReports() {
		return List.of(
				labReportTpl(
						"cbc",
						"检验报告·血常规",
						List.of(
								labItem("WBC", "白细胞", "11.2", "10^9/L", "3.5-9.5", "H"),
								labItem("HGB", "血红蛋白", "128", "g/L", "115-150", "N"),
								labItem("PLT", "血小板", "210", "10^9/L", "125-350", "N"))),
				labReportTpl(
						"k",
						"检验报告·电解质",
						List.of(
								labItem("K", "血钾", "4.2", "mmol/L", "3.5-5.5", "N"),
								labItem("NA", "血钠", "140", "mmol/L", "137-147", "N"),
								labItem("CL", "氯", "102", "mmol/L", "99-110", "N"))));
	}

	public static Map<String, Object> labReport(String id) {
		for (Map<String, Object> r : labReports()) {
			if (id != null && id.equals(r.get("id"))) {
				return new LinkedHashMap<>(r);
			}
		}
		return new LinkedHashMap<>(labReports().get(0));
	}

	public static List<Map<String, Object>> examReports() {
		return List.of(
				examReportTpl(
						"ct",
						"检查报告·胸部CT",
						"CT_CHEST",
						"胸部CT平扫",
						"双肺纹理清晰，未见明显实变及占位。",
						"未见明显异常"),
				examReportTpl(
						"abd",
						"检查报告·腹部B超",
						"US_ABD",
						"腹部超声",
						"胆囊壁稍增厚，肝胆胰脾未见明显占位。",
						"胆囊炎待排"));
	}

	public static Map<String, Object> examReport(String id) {
		for (Map<String, Object> r : examReports()) {
			if (id != null && id.equals(r.get("id"))) {
				return new LinkedHashMap<>(r);
			}
		}
		return new LinkedHashMap<>(examReports().get(0));
	}

	public static List<Map<String, Object>> allergies() {
		return List.of(
				Map.of("id", "pnc", "label", "青霉素过敏", "allergenCode", "ALG_PNC", "allergenName", "青霉素", "reaction", "皮疹"),
				Map.of("id", "sulfa", "label", "磺胺过敏", "allergenCode", "ALG_SULFA", "allergenName", "磺胺", "reaction", "瘙痒")
		);
	}

	public static Map<String, Object> allergy(String id) {
		for (Map<String, Object> a : allergies()) {
			if (id != null && id.equals(a.get("id"))) {
				return new LinkedHashMap<>(a);
			}
		}
		return new LinkedHashMap<>(allergies().get(0));
	}

	/** 手术安排演示模板 → createOperationPlan。 */
	public static List<Map<String, Object>> surgeries() {
		return List.of(
				Map.of(
						"id", "appendectomy",
						"label", "阑尾切除术",
						"surgeryName", "阑尾切除术",
						"orName", "手术室1",
						"surgeonName", "周医生",
						"preOpPrep", "禁食禁饮、备皮、术前评估"),
				Map.of(
						"id", "cholecystectomy",
						"label", "胆囊切除术",
						"surgeryName", "腹腔镜胆囊切除术",
						"orName", "手术室2",
						"surgeonName", "吴医生",
						"preOpPrep", "禁食禁饮、备皮、术前评估、备血"));
	}

	public static Map<String, Object> surgeryById(String id) {
		for (Map<String, Object> s : surgeries()) {
			if (id != null && id.equals(s.get("id"))) {
				return new LinkedHashMap<>(s);
			}
		}
		return new LinkedHashMap<>(surgeries().get(0));
	}

	public static Map<String, Object> asApi() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patients", summaries(patients()));
		m.put("orders", orders());
		// 与「一键开医嘱」同一批模板 id；操作台目录据此分区
		m.put("bedsideDrugTemplateIds", bedsideDrugTemplateIds());
		m.put("bloodProducts", bloodProducts());
		m.put("criticals", criticals());
		m.put("labReports", labReports());
		m.put("examReports", examReports());
		m.put("allergies", allergies());
		m.put("surgeries", surgeries());
		return m;
	}

	private static List<Map<String, Object>> summaries(List<Map<String, Object>> full) {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> p : full) {
			Map<String, Object> s = new LinkedHashMap<>();
			s.put("id", p.get("id"));
			s.put("patientName", p.get("patientName"));
			s.put("genderName", p.get("genderName"));
			s.put("ageText", p.get("ageText"));
			s.put("inpatientNo", p.get("inpatientNo"));
			s.put("bedNo", p.get("bedNo"));
			s.put("roomNo", p.get("roomNo"));
			s.put("deptCode", p.get("deptCode"));
			s.put("deptName", p.get("deptName"));
			s.put("wardCode", p.get("wardCode"));
			s.put("wardName", p.get("wardName"));
			s.put("diagnosis", p.get("diagnosis"));
			s.put("nurseLevel", p.get("nurseLevel"));
			s.put("dangerLevel", p.get("dangerLevel"));
			s.put("allergyText", p.get("allergyText"));
			s.put("insuranceType", p.get("insuranceType"));
			s.put("dietName", p.get("dietName"));
			s.put("doctorName", p.get("doctorName"));
			s.put("nurseName", p.get("nurseName"));
			out.add(s);
		}
		return out;
	}

	private static Map<String, Object> buildPatient(int seq, WardSlot w, int bedInWard) {
		String id = "P" + seq;
		boolean male = seq % 2 == 1;
		String gender = male ? "男" : "女";
		int age = 22 + (seq * 7) % 60;
		int birthYear = 2026 - age;
		int birthMonth = 1 + (seq % 12);
		int birthDay = 1 + (seq % 27);
		String birth = String.format("%04d-%02d-%02d", birthYear, birthMonth, birthDay);
		String name = SURNAMES[(seq - 1) % SURNAMES.length] + GIVEN[(seq * 3) % GIVEN.length];
		String patientId = String.format("P10086%03d", seq);
		String inpatientNo = String.format("ZY20261012%03d", seq);
		String bed = String.format("%02d", bedInWard);
		String room = String.format("%02d", (bedInWard + 1) / 2);
		String[] dx = DX[(seq - 1) % DX.length];
		String allergy = ALLERGIES[seq % ALLERGIES.length];
		String[] diet = DIETS[seq % DIETS.length];
		String insurance = INSURANCE[seq % INSURANCE.length];
		String admitSource = ADMIT_SRC[seq % ADMIT_SRC.length];
		int hour = 8 + ((seq - 1) % 10);
		int minute = ((seq * 5) % 60);
		String admitTime = dynamicAdmitTime(hour, minute);
		// 首推自带病情：其余病人按诊断池（心衰/心梗/消化道出血=病危，肺炎/脑梗等=病重）；
		// 重点演示病人 P1（张敏）显式病危，保证首次推送即有危重展示
		String danger = seq == 1 ? "病危" : dx[3];
		return patient(
				id, name, gender, age + "岁", birth, patientId, inpatientNo, bed, room,
				dx[0], dx[1], dx[2], allergy, danger, insurance, admitSource,
				diet[0], diet[1], admitTime,
				w.doctorCode, w.doctorName, w.nurseCode, w.nurseName,
				w.deptCode, w.deptName, w.wardCode, w.wardName
		);
	}

	/**
	 * 入院时间以「本次生成时刻（即入院事件推送时刻）往前推 11 天」为基准日，
	 * 保留模板的时分让同一批演示病人错开；入区时间再顺延 25 分钟。
	 * 勿写死日期：床位卡按 in_time/out_time 区间过滤，旧日期会让新入院病人查不到、住院天数失真。
	 */
	private static String dynamicAdmitTime(int hour, int minute) {
		LocalDateTime base = LocalDateTime.now(MOCK_ZONE).minusDays(ADMIT_DAYS_AGO);
		return base.withHour(hour).withMinute(minute).withSecond(0).withNano(0).format(LOCAL_TS);
	}

	private static Map<String, Object> labReportTpl(String id, String label, List<Map<String, Object>> items) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", id);
		m.put("label", label);
		m.put("action", "createCommonLabReport");
		m.put("items", items);
		return m;
	}

	private static Map<String, Object> labItem(
			String code, String name, String value, String unit, String ref, String flag) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("itemCode", code);
		m.put("itemName", name);
		m.put("resultValue", value);
		m.put("unit", unit);
		m.put("refRange", ref);
		m.put("abnormalFlag", flag);
		return m;
	}

	private static Map<String, Object> examReportTpl(
			String id, String label, String examCode, String examName, String findings, String conclusion) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", id);
		m.put("label", label);
		m.put("action", "createExaminationReport");
		m.put("examCode", examCode);
		m.put("examName", examName);
		m.put("findings", findings);
		m.put("conclusion", conclusion);
		return m;
	}

	private static Map<String, Object> patient(
			String id, String name, String gender, String age, String birth, String patientId,
			String inpatientNo, String bed, String room, String dx, String dxCode, String nurse,
			String allergy, String dangerLevel, String insurance, String admitSource,
			String dietCode, String dietName, String admitTime,
			String doctorCode, String doctorName, String nurseCode, String nurseName,
			String deptCode, String deptName, String wardCode, String wardName
	) {
		int seq = Integer.parseInt(id.substring(1));
		String wardIn = plusMinutes(admitTime, 25);
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", id);
		m.put("patientId", patientId);
		m.put("patientName", name);
		m.put("genderName", gender);
		m.put("genderCode", "男".equals(gender) ? "1" : "2");
		m.put("ageText", age);
		m.put("birthDate", birth);
		m.put("phone", String.format("138%08d", seq));
		m.put("idCardNo", "110101" + birth.replace("-", "") + String.format("%03d", seq % 1000) + "X");
		m.put("medicalRecordNo", "MR" + patientId.substring(1));
		m.put("visitId", "V" + inpatientNo.substring(2));
		m.put("visitSqNo", "SQ" + inpatientNo.substring(2));
		m.put("visitTypeCode", "03");
		m.put("visitTypeName", "住院");
		m.put("inpatientNo", inpatientNo);
		m.put("wardCode", wardCode);
		m.put("wardName", wardName);
		m.put("deptCode", deptCode);
		m.put("deptName", deptName);
		m.put("bedNo", bed);
		m.put("roomNo", room);
		m.put("diagnosis", dx);
		m.put("diagnosisCode", dxCode);
		m.put("nurseLevel", nurse);
		m.put("admitTime", admitTime);
		m.put("wardInTime", wardIn);
		m.put("insuranceType", insurance);
		m.put("admitSource", admitSource);
		m.put("dangerLevel", dangerLevel);
		m.put("dietCode", dietCode);
		m.put("dietName", dietName);
		m.put("allergyText", allergy == null ? "" : allergy);
		m.put("doctorCode", doctorCode);
		m.put("doctorName", doctorName);
		m.put("nurseCode", nurseCode);
		m.put("nurseName", nurseName);
		return m;
	}

	private static Map<String, Object> order(
			String id, String label, String itemName, String orderClass, String itemCode,
			String dose, String doseUnit, String freqCode, String freqName, String routeCode, String routeName,
			boolean skin
	) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", id);
		m.put("label", label);
		m.put("itemName", itemName);
		m.put("orderClass", orderClass);
		m.put("itemCode", itemCode);
		m.put("dose", dose);
		m.put("doseUnit", doseUnit);
		m.put("freqCode", freqCode);
		m.put("freqName", freqName);
		m.put("routeCode", routeCode);
		m.put("routeName", routeName);
		m.put("usageText", routeName + " " + dose + doseUnit);
		m.put("skinTestRequired", skin);
		m.put("longTempFlag", longTempFlag(freqCode));
		return m;
	}

	private static Map<String, Object> orderSt() {
		Map<String, Object> m = order("oral_st", "药品·口服·立即", "硝酸甘油片", "DRUG", "YP_NTG", "0.5", "mg", "ST", "立即", "PO", "口服", false);
		m.put("priorityCode", "ST");
		return m;
	}

	private static Map<String, Object> ivCombo() {
		Map<String, Object> m = order("iv", "药品·一组静滴", "0.9%氯化钠注射液", "DRUG", "YP_NS",
				"100", "ml", "QD", "每日一次", "IVGTT", "静脉滴注", false);
		// 成组含溶媒：开立/发药都有；执行单仅非溶媒行（模拟 HIS 模拟器侧消化）
		m.put("lines", List.of(
				line("YP_NS", "0.9%氯化钠注射液", "100", "ml", true),
				line("YP_CTX", "头孢曲松钠", "1", "g", false),
				line("YP_KCL", "氯化钾注射液", "10", "ml", false)
		));
		return m;
	}

	/** 第二组静滴：同病人多袋输液联调。 */
	private static Map<String, Object> ivCombo2() {
		Map<String, Object> m = order("iv2", "药品·二组静滴", "5%葡萄糖注射液", "DRUG", "YP_GS",
				"250", "ml", "QD", "每日一次", "IVGTT", "静脉滴注", false);
		m.put("lines", List.of(
				line("YP_GS", "5%葡萄糖注射液", "250", "ml", true),
				line("YP_LVX", "左氧氟沙星注射液", "0.5", "g", false)
		));
		return m;
	}

	/** 发血袋号现造模板；成分/申请号须来自已配血申请，勿在此现造 applyNo。 */
	public static Map<String, Object> bloodIssue() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("bagNo", "BAG" + System.currentTimeMillis());
		return m;
	}

	private static Map<String, Object> line(
			String itemCode, String itemName, String dose, String doseUnit, boolean solvent) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("itemCode", itemCode);
		m.put("itemName", itemName);
		m.put("dose", dose);
		m.put("doseUnit", doseUnit);
		m.put("solvent", solvent);
		return m;
	}

	/** 频次 → 长临：ONCE/ST/STAT/SOS=TEMP，其余 LONG。护理入站非属性医嘱必填。 */
	public static String longTempFlag(String freqCode) {
		if (freqCode == null) {
			return "TEMP";
		}
		String u = freqCode.trim().toUpperCase();
		if (u.equals("ONCE") || u.equals("ST") || u.equals("STAT") || u.equals("SOS")) {
			return "TEMP";
		}
		return "LONG";
	}

	/** admitTime 形如 yyyy-MM-ddTHH:mm:ss（动态生成），入区时间顺延若干分钟。 */
	private static String plusMinutes(String isoLocal, int minutes) {
		int t = isoLocal.indexOf('T');
		if (t < 0 || isoLocal.length() < t + 9) {
			return isoLocal;
		}
		String date = isoLocal.substring(0, t);
		int h = Integer.parseInt(isoLocal.substring(t + 1, t + 3));
		int min = Integer.parseInt(isoLocal.substring(t + 4, t + 6));
		int sec = Integer.parseInt(isoLocal.substring(t + 7, t + 9));
		min += minutes;
		h += min / 60;
		min = min % 60;
		h = h % 24;
		return String.format("%sT%02d:%02d:%02d", date, h, min, sec);
	}

	private record WardSlot(
			String deptCode,
			String deptName,
			String wardCode,
			String wardName,
			String doctorCode,
			String doctorName,
			String nurseCode,
			String nurseName
	) {}
}
