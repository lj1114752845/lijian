/// 皮试/床旁当前动作：只认服务端指针与动作名（流程可配置，禁止写死动作码集合）。
///
/// 详情权威字段：`nextAction`；列表使用 `currentAction`，展示优先 `nextActionName`。
String currentActionOf(Map<String, dynamic> work) {
  final current = '${work['nextAction'] ?? work['currentAction'] ?? ''}'.trim();
  return current.isEmpty ? '' : current.toUpperCase();
}

/// 列表文案：优先流程配置的动作名，再退回动作码本身。
String currentActionLabelOf(Map<String, dynamic> work) {
  final name = '${work['nextActionName'] ?? ''}'.trim();
  if (name.isNotEmpty) return name;
  final action = currentActionOf(work);
  return action.isEmpty ? '—' : action;
}

/// 仅有动作码时的展示（无动作名时不要臆造业务文案）。
String currentActionLabel(String action) {
  final value = action.trim();
  return value.isEmpty ? '—' : value;
}
