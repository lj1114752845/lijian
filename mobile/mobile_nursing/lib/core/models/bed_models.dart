class BedStaff {
  BedStaff({required this.empNo, required this.name});

  final String empNo;
  final String name;

  factory BedStaff.fromJson(Map<String, dynamic> j) => BedStaff(
        empNo: (j['empNo'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
      );
}

class BedPatient {
  BedPatient({
    required this.id,
    required this.patientId,
    required this.bedNo,
    required this.name,
    required this.age,
    required this.gender,
    required this.cureNo,
    required this.diagnosis,
    required this.admitDate,
    required this.doctors,
    required this.nurses,
    required this.wardId,
    required this.stayStatus,
    required this.careLevel,
    required this.careLevelCode,
    this.riskTags,
    this.deptCode,
    this.deptName,
  });

  final String id;
  final String patientId;
  final String bedNo;
  final String name;
  final String age;
  final String gender;
  final String cureNo;
  final String diagnosis;
  final String admitDate;
  final List<BedStaff> doctors;
  final List<BedStaff> nurses;
  final String wardId;
  final String stayStatus;
  final String careLevel;
  final String careLevelCode;
  final String? riskTags;
  final String? deptCode;
  final String? deptName;

  bool get isFemale => gender == 'female' || gender == '女';

  factory BedPatient.fromJson(Map<String, dynamic> j) => BedPatient(
        id: (j['id'] ?? '').toString(),
        patientId: (j['patientId'] ?? '').toString(),
        bedNo: (j['bedNo'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        age: (j['age'] ?? '').toString(),
        gender: (j['gender'] ?? '').toString(),
        cureNo: (j['cureNo'] ?? '').toString(),
        diagnosis: (j['diagnosis'] ?? '').toString(),
        admitDate: (j['admitDate'] ?? '').toString(),
        doctors: (j['doctors'] as List?)
                ?.whereType<Map>()
                .map((e) => BedStaff.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        nurses: (j['nurses'] as List?)
                ?.whereType<Map>()
                .map((e) => BedStaff.fromJson(e.cast<String, dynamic>()))
                .toList() ??
            const [],
        wardId: (j['wardId'] ?? '').toString(),
        stayStatus: (j['stayStatus'] ?? '').toString(),
        careLevel: (j['careLevel'] ?? '').toString(),
        careLevelCode: (j['careLevelCode'] ?? '').toString(),
        riskTags: j['riskTags']?.toString(),
        deptCode: j['deptCode']?.toString(),
        deptName: j['deptName']?.toString(),
      );
}

class WardTab {
  WardTab({
    required this.id,
    required this.code,
    required this.name,
    this.count,
    this.parentId,
    this.parentName,
  });

  final String id;
  final String code;
  final String name;
  final int? count;
  final String? parentId;
  final String? parentName;

  factory WardTab.fromJson(Map<String, dynamic> j) => WardTab(
        id: (j['id'] ?? '').toString(),
        code: (j['code'] ?? '').toString(),
        name: (j['name'] ?? '').toString(),
        count: (j['count'] as num?)?.toInt(),
        parentId: j['parentId']?.toString(),
        parentName: j['parentName']?.toString(),
      );
}



