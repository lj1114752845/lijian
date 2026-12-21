import 'package:flutter/material.dart';

/// 冷启动过渡页：与原生开屏共用同一张图，盖住引擎首帧前白屏；会话就绪后由路由切走，无固定计时。
class SplashPage extends StatelessWidget {
  const SplashPage({super.key});

  static const assetPath = 'assets/brand/splash.jpg';

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SizedBox.expand(
        child: Image.asset(
          assetPath,
          fit: BoxFit.cover,
          alignment: Alignment.center,
          filterQuality: FilterQuality.high,
          gaplessPlayback: true,
        ),
      ),
    );
  }
}
