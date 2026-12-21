package com.ljq.neusoftmock.service;

import com.ljq.neusoftmock.domain.NeusoftAction;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 按预集成样例生成 HL7 V3 XML 骨架：
 * id / creationTime / interactionId / processingCode / acceptAckCode / sender / receiver / controlActProcess
 * 业务关键字段以 id(root=字段名) / code(code=字段名,displayName=值) 扁平嵌入，便于桥解包。
 */
@Component
public class Hl7V3Builder {
	private static final DateTimeFormatter HL7_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
	private static final String OID_MSG = "2.16.156.10011.0.1.1";
	private static final String OID_INTERACTION = "2.16.156.10011.0.1.2";
	private static final String OID_SENDER = "2.16.156.10011.0.1.3";
	private static final String OID_RECEIVER = "2.16.156.10011.0.1.4";

	/** 以 id/@extension 承载的键 */
	private static final String[] ID_KEYS = {
			"patientId", "inpatientNo", "visitId", "visitSqNo", "medicalRecordNo",
			"orderId", "execPlanId",
			"criticalId", "applyNo", "dispenseNo", "relatedDispenseNo", "surgeryId", "reportId", "specimenId", "noticeId",
			"barcode", "fromBedNo", "toBedNo", "fromWardCode", "toWardCode",
			"fromDeptCode", "toDeptCode"
	};

	/** 以 code/@displayName 承载的键 */
	private static final String[] TEXT_KEYS = {
			"wardCode", "wardName", "deptCode", "deptName", "bedNo", "roomNo", "toDeptName", "toWardName",
			"itemCode", "itemName", "orderStatus", "execStatus", "orderClass",
			"resultValue", "unit", "allergenName", "allergenCode", "reaction", "allergyText",
			"diagnosis", "diagnosisName", "diagnosisCode",
			"genderName", "genderCode", "ageText", "birthDate", "phone",
			"visitStatus", "visitTypeCode", "visitTypeName",
			"nurseLevel", "careLevelCode", "admitTime", "inTime", "wardInTime",
			"insuranceType", "admitSource", "dietCode", "dietName", "dangerLevel",
			"dose", "doseUnit", "freqCode", "freqName",
			"routeCode", "routeName", "usageText", "longTempFlag", "priorityCode", "comboId", "comboNo",
			"skinTestRequired", "plannedExecTime",
			"bagNo", "productName", "productCode", "bloodType", "rh", "volumeText", "hisIssueId", "applyNo",
			"dealResult", "conclusion",
			"surgeryName", "status", "op", "doctorCode", "doctorName", "nurseCode", "nurseName",
			"planName", "content",
			"execNurseCode", "execNurseName", "ackNurseCode", "resultFlag",
			"dischargeTime", "outTime"
	};

	public String build(NeusoftAction action, Map<String, Object> business, String sender, String receiver) {
		String root = action.interactionId();
		String msgId = UUID.randomUUID().toString();
		String now = LocalDateTime.now().format(HL7_TIME);
		StringBuilder body = new StringBuilder();
		body.append(controlActProcess(action, business));
		return """
				<%s ITSVersion="XML_1.0" xmlns="urn:hl7-org:v3" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
				  <id root="%s" extension="%s"/>
				  <creationTime value="%s"/>
				  <interactionId root="%s" extension="%s"/>
				  <processingCode code="P"/>
				  <processingModeCode/>
				  <acceptAckCode code="AL"/>
				  <receiver typeCode="RCV">
				    <device classCode="DEV" determinerCode="INSTANCE">
				      <id>
				        <item root="%s" extension="%s"/>
				      </id>
				    </device>
				  </receiver>
				  <sender typeCode="SND">
				    <device classCode="DEV" determinerCode="INSTANCE">
				      <id>
				        <item root="%s" extension="%s"/>
				      </id>
				    </device>
				  </sender>
				%s
				</%s>
				""".formatted(
				root,
				OID_MSG,
				msgId,
				now,
				OID_INTERACTION,
				root,
				OID_RECEIVER,
				xml(receiver),
				OID_SENDER,
				xml(sender),
				body,
				root
		).replace("\t", "  ");
	}

	private String controlActProcess(NeusoftAction action, Map<String, Object> biz) {
		StringBuilder sb = new StringBuilder();
		sb.append("  <controlActProcess classCode=\"CACT\" moodCode=\"EVN\">\n");
		sb.append("    <code code=\"").append(xml(action.action())).append("\"/>\n");
		sb.append("    <subject typeCode=\"SUBJ\">\n");
		sb.append("      <registrationEvent classCode=\"REG\" moodCode=\"EVN\">\n");
		sb.append("        <statusCode code=\"active\"/>\n");
		sb.append("        <subject1 typeCode=\"SBJ\">\n");
		sb.append("          <patient classCode=\"PAT\">\n");
		appendId(sb, "            ", "patientId", str(biz, "patientId"));
		appendName(sb, "            ", str(biz, "patientName"));
		sb.append("          </patient>\n");
		sb.append("        </subject1>\n");
		sb.append("        <custodian typeCode=\"CST\">\n");
		sb.append("          <assignedEntity classCode=\"ASSIGNED\">\n");
		for (String k : ID_KEYS) {
			appendId(sb, "            ", k, str(biz, k));
		}
		for (String k : TEXT_KEYS) {
			appendText(sb, "            ", k, str(biz, k));
		}
		appendPlans(sb, "            ", biz.get("plans"));
		sb.append("          </assignedEntity>\n");
		sb.append("        </custodian>\n");
		sb.append("      </registrationEvent>\n");
		sb.append("    </subject>\n");
		sb.append("  </controlActProcess>");
		return sb.toString();
	}

	@SuppressWarnings("unchecked")
	private static void appendPlans(StringBuilder sb, String indent, Object plans) {
		if (!(plans instanceof List<?> list) || list.isEmpty()) {
			return;
		}
		int i = 0;
		for (Object item : list) {
			if (!(item instanceof Map<?, ?> m)) {
				continue;
			}
			String prefix = "plan" + i + "_";
			appendId(sb, indent, prefix + "execPlanId", strMap(m, "execPlanId"));
			appendId(sb, indent, prefix + "orderId", strMap(m, "orderId"));
			appendId(sb, indent, prefix + "barcode", strMap(m, "barcode"));
			appendText(sb, indent, prefix + "itemName", strMap(m, "itemName"));
			appendText(sb, indent, prefix + "routeCode", strMap(m, "routeCode"));
			appendText(sb, indent, prefix + "longTempFlag", strMap(m, "longTempFlag"));
			i++;
		}
		appendText(sb, indent, "planCount", String.valueOf(i));
	}

	private static void appendId(StringBuilder sb, String indent, String root, String extension) {
		if (extension == null || extension.isBlank()) {
			return;
		}
		sb.append(indent)
				.append("<id root=\"")
				.append(xml(root))
				.append("\" extension=\"")
				.append(xml(extension))
				.append("\"/>\n");
	}

	private static void appendName(StringBuilder sb, String indent, String name) {
		if (name == null || name.isBlank()) {
			return;
		}
		sb.append(indent).append("<name><item><part value=\"").append(xml(name)).append("\"/></item></name>\n");
	}

	private static void appendText(StringBuilder sb, String indent, String code, String value) {
		if (value == null || value.isBlank()) {
			return;
		}
		sb.append(indent)
				.append("<code code=\"")
				.append(xml(code))
				.append("\" displayName=\"")
				.append(xml(value))
				.append("\"/>\n");
	}

	private static String str(Map<String, Object> biz, String key) {
		if (biz == null || biz.get(key) == null) {
			return "";
		}
		return String.valueOf(biz.get(key));
	}

	private static String strMap(Map<?, ?> m, String key) {
		Object v = m.get(key);
		return v == null ? "" : String.valueOf(v);
	}

	public static String xml(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("&", "&amp;")
				.replace("<", "&lt;")
				.replace(">", "&gt;")
				.replace("\"", "&quot;")
				.replace("'", "&apos;");
	}

	public static String escapeForSoapText(String xml) {
		return xml(xml);
	}
}
