import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:mobile_nursing/core/api/nursing_repository.dart';
import 'package:mobile_nursing/features/bedside/bedside_labels.dart';
import 'package:mobile_nursing/features/patients/patients_provider.dart';

const _medCategories = {'MED_ORAL', 'MED_INJECT'};

final wardMedWorksProvider =
    FutureProvider.autoDispose<List<Map<String, dynamic>>>((ref) async {
      final ward = ref.watch(workingWardProvider);
      if (ward.isEmpty) return const [];
      final list = await ref
          .watch(nursingRepositoryProvider)
          .listMedWorks(wardCode: ward, status: 'PENDING');
      return list.where((e) {
        final kind = '${e['category'] ?? ''}'.trim().toUpperCase();
        return bedsideIsPending(e['status']) && _medCategories.contains(kind);
      }).toList();
    });
