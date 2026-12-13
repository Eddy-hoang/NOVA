import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// NOVA AIoT Design Tokens aligned with the Web Console (`apps/web/src/index.css`).
abstract final class NovaColors {
  // Brand accents
  static const Color cyanLight = Color(0xFF1198D0);
  static const Color cyanDark = Color(0xFF11A8E3);
  static const Color indigoLight = Color(0xFF394FE0);
  static const Color indigoDark = Color(0xFF6575EB);

  // Light surfaces
  static const Color lightBackground = Color(0xFFF7FAFC);
  static const Color lightSurface = Color(0xFFFFFFFF);
  static const Color lightSurfaceAlt = Color(0xFFEAF0F6);
  static const Color lightBorder = Color(0xFFD8E1EA);
  static const Color lightText = Color(0xFF0F172A);
  static const Color lightTextMuted = Color(0xFF5F6E82);

  // Dark surfaces
  static const Color darkBackground = Color(0xFF090F1A);
  static const Color darkSurface = Color(0xFF111827);
  static const Color darkSurfaceAlt = Color(0xFF1C2536);
  static const Color darkBorder = Color(0xFF242E3D);
  static const Color darkText = Color(0xFFF1F5F9);
  static const Color darkTextMuted = Color(0xFF94A3B8);

  // Semantic statuses
  static const Color success = Color(0xFF10B981);
  static const Color warning = Color(0xFFF59E0B);
  static const Color danger = Color(0xFFE53955);
}

class ThemeModeNotifier extends Notifier<ThemeMode> {
  @override
  ThemeMode build() => ThemeMode.dark;

  void setThemeMode(ThemeMode mode) {
    state = mode;
  }

  void toggle() {
    state = state == ThemeMode.dark ? ThemeMode.light : ThemeMode.dark;
  }
}

final themeModeProvider = NotifierProvider<ThemeModeNotifier, ThemeMode>(
  ThemeModeNotifier.new,
);

abstract final class NovaTheme {
  static ThemeData get lightTheme {
    const colorScheme = ColorScheme(
      brightness: Brightness.light,
      primary: NovaColors.indigoLight,
      onPrimary: Colors.white,
      secondary: NovaColors.cyanLight,
      onSecondary: Colors.white,
      error: NovaColors.danger,
      onError: Colors.white,
      surface: NovaColors.lightSurface,
      onSurface: NovaColors.lightText,
      surfaceContainerHighest: NovaColors.lightSurfaceAlt,
      outline: NovaColors.lightBorder,
    );

    return ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      scaffoldBackgroundColor: NovaColors.lightBackground,
      appBarTheme: const AppBarTheme(
        backgroundColor: NovaColors.lightSurface,
        foregroundColor: NovaColors.lightText,
        elevation: 0,
        scrolledUnderElevation: 1,
        centerTitle: false,
      ),
      cardTheme: CardThemeData(
        color: NovaColors.lightSurface,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: const BorderSide(color: NovaColors.lightBorder),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: NovaColors.lightSurface,
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: NovaColors.lightBorder),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: NovaColors.lightBorder),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: NovaColors.indigoLight, width: 1.6),
        ),
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size.fromHeight(48),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
          ),
        ),
      ),
      navigationBarTheme: const NavigationBarThemeData(
        backgroundColor: NovaColors.lightSurface,
        indicatorColor: Color(0xFFE0EAFF),
      ),
    );
  }

  static ThemeData get darkTheme {
    const colorScheme = ColorScheme(
      brightness: Brightness.dark,
      primary: NovaColors.cyanDark,
      onPrimary: NovaColors.darkBackground,
      secondary: NovaColors.indigoDark,
      onSecondary: Colors.white,
      error: NovaColors.danger,
      onError: Colors.white,
      surface: NovaColors.darkSurface,
      onSurface: NovaColors.darkText,
      surfaceContainerHighest: NovaColors.darkSurfaceAlt,
      outline: NovaColors.darkBorder,
    );

    return ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      scaffoldBackgroundColor: NovaColors.darkBackground,
      appBarTheme: const AppBarTheme(
        backgroundColor: NovaColors.darkBackground,
        foregroundColor: NovaColors.darkText,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: false,
      ),
      cardTheme: CardThemeData(
        color: NovaColors.darkSurface,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: const BorderSide(color: NovaColors.darkBorder),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: NovaColors.darkSurfaceAlt,
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: NovaColors.darkBorder),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: NovaColors.darkBorder),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: const BorderSide(color: NovaColors.cyanDark, width: 1.6),
        ),
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size.fromHeight(48),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
          ),
        ),
      ),
      navigationBarTheme: const NavigationBarThemeData(
        backgroundColor: NovaColors.darkSurface,
        indicatorColor: Color(0xFF19324A),
      ),
    );
  }
}
