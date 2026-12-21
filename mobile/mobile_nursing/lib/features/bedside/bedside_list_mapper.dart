import 'package:mobile_nursing/core/models/models.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/bedside/bedside_row.dart';
import 'package:mobile_nursing/features/skin/skin_phase.dart';

const _medCategories = {'MED_ORAL', 'MED_INJECT'};

bool includeByStatusFilter({
  required BedsideStatusFilter filter,
  required bool itemPending,
  required bool itemCancelled,
  required bool itemDone,
}) {
  return switch (filter) {
    BedsideStatusFilter.pending => itemPending,
    BedsideStatusFilter.cancelled => itemCancelled,
    BedsideStatusFilter.done => itemDone,
    BedsideStatusFilter.all => itemPending || itemCancelled || itemDone,
  };
}

/// 将各 work 列表映射为统一 [BedsideRow]，并按状态/逾期/床号排序。
List<BedsideRow> mapWardBedsideRows({
  required BedsideStatusFilter statusFilter,
  required List<BedPatient> patients,
  required List<Map<String, dynamic>> meds,
  required List<Map<String, dynamic>> infusions,
  required List<Map<String, dynamic>> skins,
  required List<Map<String, dynamic>> labs,
  required List<Map<String, dynamic>> careOps,
}) {
  final out = <BedsideRow>[];

  for (final w in meds) {
    final category = '${w['category'] ?? ''}'.trim().toUpperCase();
    final status = w['status'];
    if (!_medCategories.contains(category)) continue;
    final itemPending = bedsideIsPending(status);
    final itemCancelled = bedsideIsCancelled(status);
    final itemDone = bedsideStatusBucket(status) == 'done';
    if (!includeByStatusFilter(
      filter: statusFilter,
      itemPending: itemPending,
      itemCancelled: itemCancelled,
      itemDone: itemDone,
    )) {
      continue;
    }
    final cureNo = '${w['cureNo'] ?? ''}'.trim();
    final title = '${w['title'] ?? ''}'.trim();
    out.add(
      BedsideRow(
        category: BedsideCategory.med,
        id: 'med:${w['id'] ?? title}',
        title: title.isEmpty ? '用药' : title,
        statusLabel: itemPending
            ? bedsideStatusWithOverdue(w, bedsideMedCategoryLabel(category))
            : (itemCancelled ? bedsideWorkStatusLabel(status, work: w) : '已执行'),
        actionLabel: itemPending ? '执行' : '',
        canAct: itemPending,
        cureNo: cureNo,
        bedNo: bedsideBedNo(patients, cureNo),
        raw: w,
      ),
    );
  }

  for (final w in infusions) {
    final status = w['status'];
    final itemPending = bedsideIsPending(status);
    final itemCancelled = bedsideIsCancelled(status);
    final itemDone = bedsideStatusBucket(status) == 'done';
    if (!includeByStatusFilter(
      filter: statusFilter,
      itemPending: itemPending,
      itemCancelled: itemCancelled,
      itemDone: itemDone,
    )) {
      continue;
    }
    final cureNo = '${w['cureNo'] ?? ''}'.trim();
    final title = '${w['title'] ?? ''}'.trim();
    final members = comboMemberNames(w['payload']);
    final bag = '${w['barcode'] ?? ''}'.trim();
    final statusExtra = [
      if (members.length > 1) '组内${members.length}味',
      if (bag.isNotEmpty) '袋码$bag',
    ].join(' · ');
    out.add(
      BedsideRow(
        category: BedsideCategory.infusion,
        id: 'infusion:${w['id'] ?? title}',
        title: title.isEmpty ? '输液' : title,
        statusLabel: [
          bedsideWorkStatusLabel(status, work: w),
          if (statusExtra.isNotEmpty) statusExtra,
          if (itemPending) bedsideOverdueLabel(w),
        ].where((s) => s.isNotEmpty).join(' · '),
        actionLabel: itemPending ? '执行' : '',
        canAct: itemPending,
        cureNo: cureNo,
        bedNo: bedsideBedNo(patients, cureNo),
        raw: w,
      ),
    );
  }

  for (final w in skins) {
    final status = w['status'];
    final itemPending = bedsideIsPending(status);
    final itemCancelled = bedsideIsCancelled(status);
    final itemDone = bedsideStatusBucket(status) == 'done';
    if (!includeByStatusFilter(
      filter: statusFilter,
      itemPending: itemPending,
      itemCancelled: itemCancelled,
      itemDone: itemDone,
    )) {
      continue;
    }
    final cureNo = '${w['cureNo'] ?? ''}'.trim();
    final title = '${w['title'] ?? ''}'.trim();
    final actionName = '${w['nextActionName'] ?? ''}'.trim();
    out.add(
      BedsideRow(
        category: BedsideCategory.skin,
        id: 'skin:${w['id'] ?? title}',
        title: title.isEmpty ? '皮试' : title,
        statusLabel: itemPending
            ? bedsideStatusWithOverdue(w, currentActionLabelOf(w))
            : (itemCancelled ? bedsideWorkStatusLabel(status) : '已执行'),
        actionLabel: itemPending ? (actionName.isEmpty ? '执行' : actionName) : '',
        canAct: itemPending,
        cureNo: cureNo,
        bedNo: bedsideBedNo(patients, cureNo),
        raw: w,
      ),
    );
  }

  for (final w in labs) {
    final status = w['status'];
    final itemPending = bedsideIsPending(status);
    final itemCancelled = bedsideIsCancelled(status);
    final itemDone = bedsideStatusBucket(status) == 'done';
    if (!includeByStatusFilter(
      filter: statusFilter,
      itemPending: itemPending,
      itemCancelled: itemCancelled,
      itemDone: itemDone,
    )) {
      continue;
    }
    final cureNo = '${w['cureNo'] ?? ''}'.trim();
    final title = '${w['title'] ?? ''}'.trim();
    out.add(
      BedsideRow(
        category: BedsideCategory.specimen,
        id: 'specimen:${w['id'] ?? title}',
        title: title.isEmpty ? '标本采集' : title,
        statusLabel: itemPending
            ? bedsideStatusWithOverdue(w, '待采集')
            : (itemCancelled ? bedsideWorkStatusLabel(status) : '已执行'),
        actionLabel: itemPending ? '执行' : '',
        canAct: itemPending,
        cureNo: cureNo,
        bedNo: bedsideBedNo(patients, cureNo),
        raw: w,
      ),
    );
  }

  for (final w in careOps) {
    final category = '${w['category'] ?? ''}'.trim().toUpperCase();
    final status = w['status'];
    final itemPending = bedsideIsPending(status);
    final itemCancelled = bedsideIsCancelled(status);
    final itemDone = bedsideStatusBucket(status) == 'done';
    if (!includeByStatusFilter(
      filter: statusFilter,
      itemPending: itemPending,
      itemCancelled: itemCancelled,
      itemDone: itemDone,
    )) {
      continue;
    }
    final isScan = category == 'CARE_OP_SCAN';
    final cureNo = '${w['cureNo'] ?? ''}'.trim();
    final title = '${w['title'] ?? ''}'.trim();
    out.add(
      BedsideRow(
        category: isScan ? BedsideCategory.careOpScan : BedsideCategory.careOp,
        id: 'careop:${w['id'] ?? title}',
        title: title.isEmpty ? '护理治疗' : title,
        statusLabel: itemPending
            ? bedsideStatusWithOverdue(w, '待执行')
            : (itemCancelled ? bedsideWorkStatusLabel(status) : '已执行'),
        actionLabel: itemPending ? '执行' : '',
        canAct: itemPending,
        cureNo: cureNo,
        bedNo: bedsideBedNo(patients, cureNo),
        raw: w,
      ),
    );
  }

  out.sort((a, b) {
    // 未执行置顶 → 已执行 → 已取消 → 逾期先于未逾期 → 床号 → 类别 → 标题
    final ar = bedsideStatusRank(a);
    final br = bedsideStatusRank(b);
    if (ar != br) return ar.compareTo(br);
    final ao = bedsideOverdueLabel(a.raw).isEmpty ? 1 : 0;
    final bo = bedsideOverdueLabel(b.raw).isEmpty ? 1 : 0;
    if (ao != bo) return ao.compareTo(bo);
    final bedCmp = a.bedNo.compareTo(b.bedNo);
    if (bedCmp != 0) return bedCmp;
    final catCmp = a.category.sortOrder.compareTo(b.category.sortOrder);
    if (catCmp != 0) return catCmp;
    return a.title.compareTo(b.title);
  });
  return out;
}

/// 待执行置顶 → 已完成 → 已取消。
int bedsideStatusRank(BedsideRow row) {
  return switch (bedsideStatusBucket(row.raw['status'])) {
    'pending' => 0,
    'done' => 1,
    _ => 2,
  };
}

List<String> comboMemberNames(dynamic payload) {
  if (payload is! Map) return const [];
  final raw = payload['comboMembers'];
  if (raw is! List) return const [];
  return [
    for (final m in raw)
      if (m is Map) '${m['itemName'] ?? ''}'.trim(),
  ].where((e) => e.isNotEmpty).toList();
}

/// 全部 → 未执行 → 已执行 → 已取消。
enum BedsideStatusFilter {
  all,
  pending,
  done,
  cancelled,
}
