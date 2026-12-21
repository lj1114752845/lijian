/// 院内通知（重要消息走强制弹窗确认，普通消息只进列表）。
class AppNotice {
  const AppNotice({
    required this.id,
    required this.title,
    this.content,
    this.level = 'NORMAL',
    this.scope = '',
    this.wardCode,
    this.read = false,
    this.ackAt,
    this.createTime,
    this.createName,
    this.createBy,
  });

  final int id;
  final String title;
  final String? content;

  /// NORMAL 普通 / IMPORTANT 重要
  final String level;
  final String scope;
  final String? wardCode;
  final bool read;
  final String? ackAt;
  final String? createTime;
  final String? createName;
  final String? createBy;

  bool get isImportant => level.toUpperCase() == 'IMPORTANT';

  factory AppNotice.fromJson(Map<String, dynamic> j) => AppNotice(
        id: (j['id'] as num?)?.toInt() ?? 0,
        title: (j['title'] ?? '').toString(),
        content: j['content']?.toString(),
        level: (j['level'] ?? 'NORMAL').toString(),
        scope: (j['scope'] ?? '').toString(),
        wardCode: j['wardCode']?.toString(),
        read: j['read'] == true,
        ackAt: j['ackAt']?.toString(),
        createTime: j['createTime']?.toString(),
        createName: j['createName']?.toString(),
        createBy: j['createBy']?.toString(),
      );
}
