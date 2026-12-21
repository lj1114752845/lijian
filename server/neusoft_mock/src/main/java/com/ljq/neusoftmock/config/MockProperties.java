package com.ljq.neusoftmock.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "neusoft.mock")
public class MockProperties {
	private String hospitalCode = "DEMO_HOSP";
	private String hospitalName = "演示医院";
	private String domain = "NIS";
	private String key = "neusoft-mock-key";
	private boolean headerRequired = false;
	/** json=联调护理（neusoft-mock adapter）；soap/hl7=HIS 模拟器报文形态调试 */
	private String pushFormat = "json";
	private String nursingWebhookUrl = "http://127.0.0.1:8080/api/integration/his/events";
	private String nursingWebhookToken = "CHANGE_ME_HIS_DEV_TOKEN";
	private String senderSystem = "HIS";
	private String receiverSystem = "NIS";
	/** 演示PACS影像基址（托管公开匿名教学影像）；报告 reportImageUrl 指向其查看器。真实部署换院方PACS地址。 */
	private String imageBaseUrl = "http://127.0.0.1:8081/pacs";

	public String getHospitalCode() {
		return hospitalCode;
	}

	public void setHospitalCode(String hospitalCode) {
		this.hospitalCode = hospitalCode;
	}

	public String getHospitalName() {
		return hospitalName;
	}

	public void setHospitalName(String hospitalName) {
		this.hospitalName = hospitalName;
	}

	public String getDomain() {
		return domain;
	}

	public void setDomain(String domain) {
		this.domain = domain;
	}

	public String getKey() {
		return key;
	}

	public void setKey(String key) {
		this.key = key;
	}

	public boolean isHeaderRequired() {
		return headerRequired;
	}

	public void setHeaderRequired(boolean headerRequired) {
		this.headerRequired = headerRequired;
	}

	public String getPushFormat() {
		return pushFormat;
	}

	public void setPushFormat(String pushFormat) {
		this.pushFormat = pushFormat;
	}

	public String getNursingWebhookUrl() {
		return nursingWebhookUrl;
	}

	public void setNursingWebhookUrl(String nursingWebhookUrl) {
		this.nursingWebhookUrl = nursingWebhookUrl;
	}

	public String getNursingWebhookToken() {
		return nursingWebhookToken;
	}

	public void setNursingWebhookToken(String nursingWebhookToken) {
		this.nursingWebhookToken = nursingWebhookToken;
	}

	public String getSenderSystem() {
		return senderSystem;
	}

	public void setSenderSystem(String senderSystem) {
		this.senderSystem = senderSystem;
	}

	public String getReceiverSystem() {
		return receiverSystem;
	}

	public void setReceiverSystem(String receiverSystem) {
		this.receiverSystem = receiverSystem;
	}

	public String getImageBaseUrl() {
		return imageBaseUrl;
	}

	public void setImageBaseUrl(String imageBaseUrl) {
		this.imageBaseUrl = imageBaseUrl;
	}
}
