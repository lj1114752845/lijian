import 'package:tdesign_flutter/tdesign_flutter.dart';

Widget vitalsPickRow(BuildContext context, List<Widget> children) {
  final td = context.tTheme;
  return DecoratedBox(
    decoration: BoxDecoration(
      color: td.bgColorContainer,
      borderRadius: BorderRadius.circular(td.radiusLarge),
      border: Border.all(color: td.componentStroke, width: 0.5),
    ),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        for (var i = 0; i < children.length; i++) ...[
          if (i > 0)
            SizedBox(
              height: 36,
              child: VerticalDivider(
                width: 1,
                thickness: 0.5,
                color: td.componentStroke,
              ),
            ),
          children[i],
        ],
      ],
    ),
  );
}

Widget vitalsPickChip({
  required BuildContext context,
  required String label,
  required String value,
  required VoidCallback onTap,
}) {
  final td = context.tTheme;
  return Expanded(
    child: InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text(
              label,
              style: TextStyle(fontSize: 12, color: td.textColorSecondary),
            ),
            const SizedBox(height: 2),
            Row(
              children: [
                Flexible(
                  child: Text(
                    value,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 14,
                      color: td.brandColor,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
                Icon(TIcons.chevron_down, size: 14, color: td.brandColor),
              ],
            ),
          ],
        ),
      ),
    ),
  );
}

Widget vitalsLabeledField(
  BuildContext context, {
  required TextEditingController controller,
  required String label,
  bool number = true,
}) {
  final td = context.tTheme;
  return Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Text(label, style: TextStyle(fontSize: 12, color: td.textColorSecondary)),
      const SizedBox(height: 4),
      SizedBox(
        width: double.infinity,
        child: TInput(
          controller: controller,
          hintText: '请输入',
          inputType: number
              ? const TextInputType.numberWithOptions(decimal: true)
              : TextInputType.text,
          clearButtonMode: TInputClearButtonMode.focused,
        ),
      ),
    ],
  );
}

Widget vitalsNumField(
  TextEditingController c,
  String label, {
  bool number = true,
}) {
  return Padding(
    padding: const EdgeInsets.only(bottom: 8),
    child: TInput(
      controller: c,
      prefix: Text(label),
      hintText: '请输入',
      inputType: number
          ? const TextInputType.numberWithOptions(decimal: true)
          : TextInputType.text,
      clearButtonMode: TInputClearButtonMode.focused,
    ),
  );
}
