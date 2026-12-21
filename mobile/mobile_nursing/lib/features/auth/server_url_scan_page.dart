import 'package:mobile_nursing/core/api/api_config.dart';
import 'package:mobile_scanner/mobile_scanner.dart';
import 'package:tdesign_flutter/tdesign_flutter.dart';

/// 摄像头扫码，识别到合法服务器 URL 后 pop 返回规范化地址。
class ServerUrlScanPage extends StatefulWidget {
  const ServerUrlScanPage({super.key});

  @override
  State<ServerUrlScanPage> createState() => _ServerUrlScanPageState();
}

class _ServerUrlScanPageState extends State<ServerUrlScanPage> {
  late final MobileScannerController _camera;
  bool _handled = false;
  DateTime? _lastInvalidTip;

  @override
  void initState() {
    super.initState();
    _camera = MobileScannerController(
      detectionSpeed: DetectionSpeed.normal,
      facing: CameraFacing.back,
      formats: const [BarcodeFormat.qrCode],
    );
  }

  @override
  void dispose() {
    _camera.dispose();
    super.dispose();
  }

  void _onDetect(BarcodeCapture capture) {
    if (_handled || !mounted) return;
    final raw = capture.barcodes.isEmpty ? null : capture.barcodes.first.rawValue;
    final url = parseServerUrlCandidate(raw);
    if (url == null) {
      final now = DateTime.now();
      if (_lastInvalidTip == null || now.difference(_lastInvalidTip!) > const Duration(seconds: 2)) {
        _lastInvalidTip = now;
        TToast.showText('请扫描包含 http(s):// 的服务器地址二维码', context: context);
      }
      return;
    }
    _handled = true;
    Navigator.of(context).pop(url);
  }

  @override
  Widget build(BuildContext context) {
    final td = context.tTheme;
    return Scaffold(
      appBar: AppBar(
        title: const Text('扫描服务器地址'),
        centerTitle: false,
      ),
      body: Stack(
        fit: StackFit.expand,
        children: [
          MobileScanner(
            controller: _camera,
            onDetect: _onDetect,
            errorBuilder: (context, error) {
              return Center(
                child: Padding(
                  padding: const EdgeInsets.all(24),
                  child: TText(
                    '摄像头不可用，请返回手动填写服务器地址',
                    textAlign: TextAlign.center,
                    style: TextStyle(color: td.textColorSecondary),
                  ),
                ),
              );
            },
          ),
          Align(
            alignment: Alignment.bottomCenter,
            child: SafeArea(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    color: Colors.black.withValues(alpha: 0.55),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: const Padding(
                    padding: EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                    child: Text(
                      '将二维码对准框内，识别后自动填入',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: Colors.white, fontSize: 13),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
