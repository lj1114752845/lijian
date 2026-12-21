/// 检查结果 / 证据类型文案（详情 VM 与列表共用，禁止各写一套）。

const checkResultOpts = <(String, String)>[
  ('PASS', '合格'),
  ('FAIL', '不合格'),
  ('NA', '不适用'),
];

const checkEvidencePartOpts = <(String, String)>[
  ('note', '说明'),
  ('photo', '拍照'),
  ('video', '视频'),
  ('file', '附件'),
];

String checkResultLabel(String? result) {
  switch ((result ?? '').trim().toUpperCase()) {
    case 'PASS':
      return '合格';
    case 'FAIL':
      return '不合格';
    case 'NA':
      return '不适用';
    default:
      return (result ?? '').trim().isEmpty ? '—' : result!.trim();
  }
}

String checkEvidencePartLabel(String part) {
  switch (part.trim().toLowerCase()) {
    case 'note':
      return '说明';
    case 'photo':
      return '拍照';
    case 'video':
      return '视频';
    case 'file':
      return '附件';
    default:
      return part;
  }
}
