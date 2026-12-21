package com.ljq.neusoftmock.service;

import com.ljq.neusoftmock.domain.NeusoftAction;
import org.springframework.stereotype.Component;

/**
 * HIS 模拟器交互服务 SOAP 包装：HIPMessageServer(action, message)。
 * 对齐《Java/C# 调用 WebService》样例。
 */
@Component
public class SoapHipEnvelopeBuilder {
	public String build(NeusoftAction action, String hl7Xml) {
		String escaped = Hl7V3Builder.escapeForSoapText(hl7Xml);
		return """
				<?xml version="1.0" encoding="UTF-8"?>
				<soap:Envelope xmlns:soap="http://www.w3.org/2003/05/soap-envelope" xmlns:urn="urn:hl7-org:v3">
				  <soap:Header/>
				  <soap:Body>
				    <urn:HIPMessageServer>
				      <urn:action>%s</urn:action>
				      <urn:message>%s</urn:message>
				    </urn:HIPMessageServer>
				  </soap:Body>
				</soap:Envelope>
				""".formatted(Hl7V3Builder.xml(action.action()), escaped);
	}
}
