class DataScopeData {
  DataScopeData({required this.all, required this.wards, required this.depts});

  final bool all;
  final List<String> wards;
  final List<String> depts;

  factory DataScopeData.fromJson(Map<String, dynamic> j) => DataScopeData(
        all: j['all'] == true,
        wards: (j['wards'] as List?)?.map((e) => e.toString()).toList() ?? const [],
        depts: (j['depts'] as List?)?.map((e) => e.toString()).toList() ?? const [],
      );
}

class CurrentUser {
  CurrentUser({
    required this.id,
    required this.empNo,
    required this.name,
    required this.reserved,
    required this.roles,
    required this.permissions,
    required this.dataScope,
    this.defaultDeptId,
    this.defaultDeptName,
    this.phone,
    this.jobTitle,
    this.email,
    this.avatar,
  });

  final int id;
  final String empNo;
  final String name;
  final bool reserved;
  final List<String> roles;
  final List<String> permissions;
  final DataScopeData dataScope;
  final int? defaultDeptId;
  final String? defaultDeptName;
  final String? phone;
  final String? jobTitle;
  final String? email;
  final String? avatar;

  bool hasPermission(String code) => reserved || permissions.contains(code);

  CurrentUser copyWith({
    String? name,
    String? phone,
    String? jobTitle,
    String? email,
    String? avatar,
    bool clearAvatar = false,
    int? defaultDeptId,
    String? defaultDeptName,
  }) {
    return CurrentUser(
      id: id,
      empNo: empNo,
      name: name ?? this.name,
      reserved: reserved,
      roles: roles,
      permissions: permissions,
      dataScope: dataScope,
      defaultDeptId: defaultDeptId ?? this.defaultDeptId,
      defaultDeptName: defaultDeptName ?? this.defaultDeptName,
      phone: phone ?? this.phone,
      jobTitle: jobTitle ?? this.jobTitle,
      email: email ?? this.email,
      avatar: clearAvatar ? null : (avatar ?? this.avatar),
    );
  }

  factory CurrentUser.fromJson(Map<String, dynamic> j) => CurrentUser(
        id: (j['id'] as num).toInt(),
        empNo: (j['empNo'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        reserved: j['reserved'] == true,
        roles: (j['roles'] as List?)?.map((e) => e.toString()).toList() ?? const [],
        permissions: (j['permissions'] as List?)?.map((e) => e.toString()).toList() ?? const [],
        dataScope: DataScopeData.fromJson(
          (j['dataScope'] as Map?)?.cast<String, dynamic>() ?? {'all': false, 'wards': [], 'depts': []},
        ),
        defaultDeptId: (j['defaultDeptId'] as num?)?.toInt(),
        defaultDeptName: j['defaultDeptName']?.toString(),
        phone: j['phone']?.toString(),
        jobTitle: j['jobTitle']?.toString(),
        email: j['email']?.toString(),
        avatar: j['avatar']?.toString(),
      );

  Map<String, dynamic> toJson() => {
        'id': id,
        'empNo': empNo,
        'name': name,
        'reserved': reserved,
        'roles': roles,
        'permissions': permissions,
        'dataScope': {
          'all': dataScope.all,
          'wards': dataScope.wards,
          'depts': dataScope.depts,
        },
        'defaultDeptId': defaultDeptId,
        'defaultDeptName': defaultDeptName,
        'phone': phone,
        'jobTitle': jobTitle,
        'email': email,
        'avatar': avatar,
      };
}

class AuthSession {
  AuthSession({
    required this.accessToken,
    required this.refreshToken,
    required this.tokenType,
    required this.expiresIn,
    required this.user,
  });

  final String accessToken;
  final String refreshToken;
  final String tokenType;
  final int expiresIn;
  final CurrentUser user;

  factory AuthSession.fromJson(Map<String, dynamic> j) => AuthSession(
        accessToken: (j['accessToken'] ?? '').toString(),
        refreshToken: (j['refreshToken'] ?? '').toString(),
        tokenType: (j['tokenType'] ?? 'Bearer').toString(),
        expiresIn: (j['expiresIn'] as num?)?.toInt() ?? 0,
        user: CurrentUser.fromJson((j['user'] as Map).cast<String, dynamic>()),
      );

  Map<String, dynamic> toJson() => {
        'accessToken': accessToken,
        'refreshToken': refreshToken,
        'tokenType': tokenType,
        'expiresIn': expiresIn,
        'user': user.toJson(),
      };
}

/// 权限码对齐后端 PermissionCodes
abstract class Perm {
  static const bedsView = 'beds:view';
  static const clinicalAssess = 'clinical:assess';
  static const clinicalTasks = 'clinical:tasks';
  static const clinicalBedside = 'clinical:bedside';
  static const clinicalRecords = 'clinical:records';
  static const clinicalVitals = 'clinical:vitals';
  static const qcTasks = 'clinical:qc-tasks';
  static const qcCheck = 'clinical:qc-check';
  static const qcAdverse = 'clinical:qc-adverse';

  /// 移动端底栏临床模块（评估/记录/任务/床旁/体温）
  static const clinicalMobileModules = <String>[
    clinicalAssess,
    clinicalRecords,
    clinicalTasks,
    clinicalBedside,
    clinicalVitals,
  ];
}
