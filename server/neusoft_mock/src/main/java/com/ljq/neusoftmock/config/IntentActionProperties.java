package com.ljq.neusoftmock.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 配置化动作定义：让「从配置新增 ACTION」在模拟器侧也成立，而不只是代码里调注册中心。
 *
 * <pre>
 * neusoft.mock.intent-actions.definitions[0].code=PATIENT_PRE_DISCHARGE
 * neusoft.mock.intent-actions.definitions[0].category=PATIENT
 * neusoft.mock.intent-actions.definitions[0].direction=IN
 * neusoft.mock.intent-actions.definitions[0].required-fields[0]=expectedDate
 * neusoft.mock.intent-actions.definitions[0].description=明日出院预告
 * </pre>
 *
 * 键名与护理侧 `nursing.his.intent-actions.*` 保持一致（`direction` 接收 `IN` / `OUT` / `IN,OUT`），
 * 同一份定义两侧可直接复用。同 code 会覆盖内置项的分类 / 方向 / 必填字段，由
 * {@link IntentActionSeeder} 在启动时写入注册中心。
 *
 * 注意：新增动作只解决「模型层开放」；要让它真的能推给护理，还需要
 * {@link com.ljq.neusoftmock.domain.IntentActionRegistry#fromVendorAction} 里有对应厂家动作。
 */
@ConfigurationProperties(prefix = "neusoft.mock.intent-actions")
public class IntentActionProperties {
	private List<Definition> definitions = new ArrayList<>();

	public List<Definition> getDefinitions() {
		return definitions;
	}

	public void setDefinitions(List<Definition> definitions) {
		this.definitions = definitions == null ? new ArrayList<>() : definitions;
	}

	/** 单条配置动作定义。字段全部为可空 + setter，便于 properties 宽松绑定。 */
	public static class Definition {
		private String code;
		private String category;
		/** 逗号分隔：IN / OUT / IN,OUT。 */
		private String direction = "IN";
		private List<String> requiredFields = new ArrayList<>();
		private String description = "";

		public String getCode() {
			return code;
		}

		public void setCode(String code) {
			this.code = code;
		}

		public String getCategory() {
			return category;
		}

		public void setCategory(String category) {
			this.category = category;
		}

		public String getDirection() {
			return direction;
		}

		public void setDirection(String direction) {
			this.direction = direction;
		}

		public List<String> getRequiredFields() {
			return requiredFields;
		}

		public void setRequiredFields(List<String> requiredFields) {
			this.requiredFields = requiredFields == null ? new ArrayList<>() : requiredFields;
		}

		public String getDescription() {
			return description;
		}

		public void setDescription(String description) {
			this.description = description;
		}
	}
}
