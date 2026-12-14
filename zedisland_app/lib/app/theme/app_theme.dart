import 'package:flutter/material.dart';

class ZedColors {
  static const bg = Color(0xFF08080C);
  static const surface = Color(0xFF14141B);
  static const surface2 = Color(0xFF1D1D27);
  static const border = Color(0x1FFFFFFF);
  static const accent = Color(0xFF7C5CFF);
  static const good = Color(0xFF30D158);
  static const warn = Color(0xFFFFB020);
  static const bad = Color(0xFFFF453A);
  static const text = Color(0xFFF5F5F7);
  static const muted = Color(0xFF9A9AA8);
}

ThemeData buildTheme() {
  const scheme = ColorScheme.dark(
    primary: ZedColors.accent,
    secondary: ZedColors.good,
    surface: ZedColors.surface,
    error: ZedColors.bad,
    onSurface: ZedColors.text,
  );
  final base = ThemeData(brightness: Brightness.dark, colorScheme: scheme, useMaterial3: true);
  return base.copyWith(
    scaffoldBackgroundColor: ZedColors.bg,
    textTheme: base.textTheme.apply(bodyColor: ZedColors.text, displayColor: ZedColors.text),
    appBarTheme: const AppBarTheme(
      backgroundColor: ZedColors.bg,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: TextStyle(fontSize: 20, fontWeight: FontWeight.w700, color: ZedColors.text),
    ),
    cardTheme: CardThemeData(
      color: ZedColors.surface,
      elevation: 0,
      margin: EdgeInsets.zero,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(20),
        side: const BorderSide(color: ZedColors.border),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        backgroundColor: ZedColors.accent,
        foregroundColor: Colors.white,
        minimumSize: const Size.fromHeight(52),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
        textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        foregroundColor: ZedColors.text,
        minimumSize: const Size.fromHeight(52),
        side: const BorderSide(color: ZedColors.border),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
        textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
      ),
    ),
    switchTheme: SwitchThemeData(
      thumbColor: WidgetStateProperty.all(Colors.white),
      trackColor: WidgetStateProperty.resolveWith(
          (s) => s.contains(WidgetState.selected) ? ZedColors.good : ZedColors.surface2),
      trackOutlineColor: WidgetStateProperty.all(Colors.transparent),
    ),
    dividerColor: ZedColors.border,
  );
}
