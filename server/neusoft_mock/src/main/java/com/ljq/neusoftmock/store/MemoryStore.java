package com.ljq.neusoftmock.store;

import com.ljq.neusoftmock.domain.DemoCatalog;
import com.ljq.neusoftmock.domain.NeusoftAction;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;

@Component
public class MemoryStore {
	public static final int MAX = 200;

	private final HisStore his;
	private final CopyOnWriteArrayList<PushRecord> pushes = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<CallbackRecord> callbacks = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<AckRecord> acks = new CopyOnWriteArrayList<>();
	private final Map<String, Object> context = new LinkedHashMap<>();

	public MemoryStore(HisStore his) {
		this.his = his;
		resetContext();
	}

	public synchronized void resetContext() {
		context.clear();
		Map<String, Object> p1 = DemoCatalog.patient("P1");
		if (p1 != null) {
			context.putAll(p1);
		}
		context.put("orderId", "");
		context.put("execPlanId", "");
		context.put("criticalId", "");
		context.put("updatedAt", Instant.now().toString());
	}

	public synchronized Map<String, Object> contextSnapshot() {
		return new LinkedHashMap<>(context);
	}

	public synchronized void putContext(String key, Object value) {
		context.put(key, value);
		context.put("updatedAt", Instant.now().toString());
	}

	public synchronized String ensureOrderId() {
		Object o = context.get("orderId");
		if (o != null && !String.valueOf(o).isBlank()) {
			return String.valueOf(o);
		}
		String id = "O" + System.currentTimeMillis();
		context.put("orderId", id);
		return id;
	}

	/**
	 * 收发日志：detail 保持原文，分类/动作走列（{@link PushRecord#category()} / {@link PushRecord#actionCode()}）。
	 * 不再往 detail 里塞前缀——操作台会把它当业务消息返回，且流水列已经能看分类与动作。
	 */
	public PushRecord addPush(NeusoftAction action, Map<String, Object> envelope, boolean ok, int httpStatus, String detail) {
		Map<String, Object> safeEnvelope = envelope == null ? Map.of() : envelope;
		// 只查注册表取分类/动作，不构造 IntentData：推送信封不是业务载荷，
		// 配置若给动作声明了必填字段，不该让收发日志拖垮整条推送。
		var intentAction = com.ljq.neusoftmock.domain.IntentActionRegistry.findForVendor(action);
		PushRecord r = new PushRecord(
				"P" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
				Instant.now().toString(),
				action.action(),
				action.path(),
				action.label(),
				envelope,
				ok,
				httpStatus,
				intentAction == null ? "" : intentAction.category(),
				intentAction == null ? "" : intentAction.code(),
				detail
		);
		pushes.add(0, r);
		trim(pushes);
		Object body = safeEnvelope.get("bodySent");
		his.insertIo(r.id(), "OUT", action.action(), action.path(), ok, httpStatus, detail,
				body == null ? String.valueOf(envelope) : String.valueOf(body));
		return r;
	}

	public CallbackRecord addCallback(String path, String action, Map<String, Object> payload) {
		CallbackRecord r = new CallbackRecord(
				"C" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
				Instant.now().toString(),
				path,
				action,
				payload
		);
		callbacks.add(0, r);
		trim(callbacks);
		return r;
	}

	public AckRecord addAck(Map<String, Object> body) {
		AckRecord r = new AckRecord(
				"A" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
				Instant.now().toString(),
				body
		);
		acks.add(0, r);
		trim(acks);
		return r;
	}

	public List<PushRecord> listPushes(int limit) {
		return slice(pushes, limit);
	}

	public List<CallbackRecord> listCallbacks(int limit) {
		return slice(callbacks, limit);
	}

	public List<AckRecord> listAcks(int limit) {
		return slice(acks, limit);
	}

	/** 清空推送/回写内存列表与 SQLite his_io。 */
	public int clearTraffic() {
		pushes.clear();
		callbacks.clear();
		acks.clear();
		return his.clearIo();
	}

	/** 清空演示上下文、收发内存、以及 HIS 临床账（病人/医嘱等）。组织字典保留。 */
	public int resetClinical() {
		int n = his.clearClinical();
		pushes.clear();
		callbacks.clear();
		acks.clear();
		resetContext();
		return n;
	}

	/** 清空 HIS 临床业务（医嘱/执行/发药/输血等）与收发；保留已推送病人、就诊与组织。 */
	public int resetClinicalBusiness() {
		int n = his.clearClinicalBusiness();
		pushes.clear();
		callbacks.clear();
		acks.clear();
		resetContext();
		return n;
	}

	public List<Map<String, Object>> seedDepts() {
		List<Map<String, Object>> fromDb = his.seedDeptsView();
		return fromDb.isEmpty() ? List.of(
				Map.of("deptId", "D01", "deptCode", "D01", "deptName", "呼吸内科", "hospitalCode", "DEMO_HOSP"),
				Map.of("deptId", "D02", "deptCode", "D02", "deptName", "普通外科", "hospitalCode", "DEMO_HOSP"),
				Map.of("deptId", "D03", "deptCode", "D03", "deptName", "心血管内科", "hospitalCode", "DEMO_HOSP")
		) : fromDb;
	}

	public List<Map<String, Object>> seedWards() {
		List<Map<String, Object>> fromDb = his.seedWardsView();
		return fromDb.isEmpty() ? List.of(
				Map.of("wardId", "W01", "wardCode", "W01", "wardName", "呼吸一病区", "deptCode", "D01"),
				Map.of("wardId", "W02", "wardCode", "W02", "wardName", "呼吸二病区", "deptCode", "D01"),
				Map.of("wardId", "W03", "wardCode", "W03", "wardName", "普外一病区", "deptCode", "D02"),
				Map.of("wardId", "W04", "wardCode", "W04", "wardName", "普外二病区", "deptCode", "D02"),
				Map.of("wardId", "W05", "wardCode", "W05", "wardName", "心内一病区", "deptCode", "D03"),
				Map.of("wardId", "W06", "wardCode", "W06", "wardName", "心内二病区", "deptCode", "D03")
		) : fromDb;
	}

	public List<Map<String, Object>> seedEmployees() {
		List<Map<String, Object>> fromDb = his.seedEmployeesView();
		return fromDb.isEmpty() ? DemoCatalog.orgEmployees() : fromDb;
	}

	private static <T> void trim(CopyOnWriteArrayList<T> list) {
		while (list.size() > MAX) {
			list.remove(list.size() - 1);
		}
	}

	private static <T> List<T> slice(List<T> list, int limit) {
		int n = Math.min(Math.max(limit, 1), MAX);
		return new ArrayList<>(list.subList(0, Math.min(n, list.size())));
	}

	public record PushRecord(
			String id,
			String createdAt,
			String action,
			String path,
			String label,
			Map<String, Object> envelope,
			boolean success,
			int httpStatus,
			String category,
			String actionCode,
			String detail
	) {}

	public record CallbackRecord(
			String id,
			String receivedAt,
			String path,
			String action,
			Map<String, Object> payload
	) {}

	public record AckRecord(String id, String receivedAt, Map<String, Object> body) {}
}
