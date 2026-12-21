package com.ljq.neusoftmock.config;

import com.ljq.neusoftmock.domain.IntentAction;
import com.ljq.neusoftmock.domain.IntentActionRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 启动时把 {@link IntentActionProperties} 里声明的动作写入注册中心。
 *
 * 采用「先全量校验、再统一注册」两段式：配置第 N 项写错时，前面几项不能已经写进
 * 静态注册表，否则同一 JVM 里重启/测试会残留半套定义。
 *
 * 覆盖内置项时保留 `builtIn=true`：它表示「随产品出厂」，不因配置改了分类或方向而变成配置新增项。
 * 校验失败直接抛错终止启动：动作定义是路由与校验的依据，不能静默降级。
 */
@Component
public class IntentActionSeeder implements ApplicationRunner {
	private static final Logger log = LoggerFactory.getLogger(IntentActionSeeder.class);

	private final IntentActionProperties properties;

	public IntentActionSeeder(IntentActionProperties properties) {
		this.properties = properties;
	}

	@Override
	public void run(ApplicationArguments args) {
		apply(properties);
	}

	/** 抽成静态方法便于单测直接验证，不依赖 Spring 容器。 */
	public static List<IntentAction> apply(IntentActionProperties properties) {
		if (properties == null) {
			return List.of();
		}
		List<IntentAction> validated = new ArrayList<>();
		List<IntentActionProperties.Definition> defs = properties.getDefinitions();
		for (int i = 0; i < defs.size(); i++) {
			IntentActionProperties.Definition def = defs.get(i);
			String where = "neusoft.mock.intent-actions.definitions[" + i + "]";
			String code = def.getCode() == null ? "" : def.getCode().trim();
			if (code.isEmpty()) {
				throw new IllegalStateException(where + ".code 不能为空");
			}
			String category = def.getCategory() == null ? "" : def.getCategory().trim();
			if (category.isEmpty()) {
				throw new IllegalStateException(where + ".category 不能为空（动作 " + code + "）");
			}
			Set<String> directions = normalizeDirections(def.getDirection(), where, code);
			Set<String> requiredFields = new LinkedHashSet<>();
			for (String f : def.getRequiredFields()) {
				if (f != null && !f.isBlank()) {
					requiredFields.add(f.trim());
				}
			}
			IntentAction existing = IntentActionRegistry.find(code);
			boolean builtIn = existing != null && existing.builtIn();
			validated.add(new IntentAction(
					code,
					category.toUpperCase(Locale.ROOT),
					directions,
					requiredFields,
					def.getDescription() == null ? "" : def.getDescription(),
					builtIn));
		}
		// 全部通过校验后才落注册表
		validated.forEach(IntentActionRegistry::register);
		if (!validated.isEmpty()) {
			log.info("已从配置注册 {} 个 HIS 动作：{}",
					validated.size(),
					validated.stream().map(a -> a.code() + "(" + a.category() + ")").toList());
		}
		return List.copyOf(validated);
	}

	/** 接收 `IN` / `OUT` / `IN,OUT`（逗号分隔，大小写不敏感）。 */
	private static Set<String> normalizeDirections(String raw, String where, String code) {
		Set<String> out = new LinkedHashSet<>();
		if (raw != null) {
			for (String piece : raw.split(",")) {
				String v = piece.trim().toUpperCase(Locale.ROOT);
				if (v.isEmpty()) {
					continue;
				}
				if (!v.equals("IN") && !v.equals("OUT")) {
					throw new IllegalStateException(
							where + ".direction 只能是 IN / OUT，实际：" + piece.trim() + "（动作 " + code + "）");
				}
				out.add(v);
			}
		}
		if (out.isEmpty()) {
			throw new IllegalStateException(where + ".direction 不能为空（动作 " + code + "，取值 IN / OUT）");
		}
		return out;
	}
}
