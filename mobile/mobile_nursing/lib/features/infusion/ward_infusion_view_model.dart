import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

final wardInfusionWorksProvider =
    FutureProvider.autoDispose<List<Map<String, dynamic>>>((ref) async {
      final ward = ref.watch(workingWardProvider);
      if (ward.isEmpty) return const [];
      final repo = ref.watch(nursingRepositoryProvider);
      // 输注中也在未完成（-1）里，是否已开始看 payload.infusionPhase
      return repo.listInfusionWorks(wardCode: ward, status: 'PENDING');
    });
