import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

final wardSkinWorksProvider =
    FutureProvider.autoDispose<List<Map<String, dynamic>>>((ref) async {
      final ward = ref.watch(workingWardProvider);
      if (ward.isEmpty) return const [];
      final list = await ref
          .watch(nursingRepositoryProvider)
          .listSkinWorks(wardCode: ward, status: 'PENDING');
      return list.where((e) => bedsideIsPending(e['status'])).toList();
    });
