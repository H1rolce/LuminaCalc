package com.luminacalc.android.ui.i18n

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.luminacalc.ffi.FfiLang
import java.util.Locale

enum class AppLanguage {
    SYSTEM,
    EN,
    RU,
}

fun AppLanguage.resolveFfiLang(): FfiLang = when (this) {
    AppLanguage.EN -> FfiLang.EN
    AppLanguage.RU -> FfiLang.RU
    AppLanguage.SYSTEM -> {
        if (Locale.getDefault().language.lowercase(Locale.ROOT).startsWith("ru")) {
            FfiLang.RU
        } else {
            FfiLang.EN
        }
    }
}

@Immutable
data class UnitCategorySpec(
    val ruName: String,
    val enName: String,
    val units: List<String>,
    val defaultFrom: Int,
    val defaultTo: Int,
    val defaultValue: String,
) {
    fun localizedName(lang: FfiLang): String = if (lang == FfiLang.RU) ruName else enName
}

// All unit symbols strictly use international SI / standard symbols regardless of UI language
val SI_UNIT_CATEGORIES: List<UnitCategorySpec> = listOf(
    UnitCategorySpec("Скорость", "Speed", listOf("km/h", "m/s", "mph", "kn"), 0, 1, "120"),
    UnitCategorySpec("Длина", "Length", listOf("m", "km", "cm", "mm", "mi", "ft", "inch", "yd", "nmi"), 1, 4, "10"),
    UnitCategorySpec("Масса", "Mass", listOf("kg", "g", "mg", "tonne", "lb", "oz"), 0, 4, "75"),
    UnitCategorySpec("Температура", "Temp", listOf("°C", "°F", "K"), 0, 1, "22"),
    UnitCategorySpec("Данные", "Data", listOf("bit", "B", "KB", "MB", "GB", "TB", "KiB", "MiB", "GiB", "TiB"), 8, 3, "1"),
    UnitCategorySpec("Энергия", "Energy", listOf("J", "kJ", "Wh", "kWh", "cal", "kcal", "eV"), 3, 0, "1"),
    UnitCategorySpec("Давление", "Pressure", listOf("Pa", "kPa", "MPa", "bar", "atm", "psi", "mmHg"), 4, 3, "1"),
    UnitCategorySpec("Время", "Time", listOf("s", "ms", "µs", "min", "h", "d", "wk", "yr"), 4, 0, "2.5"),
)

@Immutable
data class ConstSpec(
    val symbol: String,
    val token: String,
    val ruName: String,
    val enName: String,
    val preview: String,
) {
    fun localizedName(lang: FfiLang): String = if (lang == FfiLang.RU) ruName else enName
}

val SCIENTIFIC_CONSTANTS: List<ConstSpec> = listOf(
    ConstSpec("π", "pi", "Число Пи", "Pi", "3.14159265…"),
    ConstSpec("e", "e", "Число Эйлера", "Euler's e", "2.71828182…"),
    ConstSpec("τ", "tau", "Тау (2π)", "Tau (2π)", "6.28318530…"),
    ConstSpec("φ", "phi", "Золотое сечение", "Golden ratio", "1.61803398…"),
    ConstSpec("g", "9.80665", "Ускорение своб. падения", "Standard gravity", "9.80665"),
    ConstSpec("c", "299792458", "Скорость света", "Speed of light", "299 792 458"),
    ConstSpec("G", "6.6743e-11", "Гравитационная пост.", "Gravitational const", "6.6743×10⁻¹¹"),
    ConstSpec("h", "6.62607015e-34", "Постоянная Планка", "Planck constant", "6.626×10⁻³⁴"),
    ConstSpec("Nₐ", "6.02214076e23", "Число Авогадро", "Avogadro const", "6.022×10²³"),
    ConstSpec("k", "1.380649e-23", "Пост. Больцмана", "Boltzmann const", "1.381×10⁻²³"),
    ConstSpec("R", "8.314462618", "Газовая постоянная", "Molar gas const", "8.31446"),
    ConstSpec("e₀", "1.602176634e-19", "Элементарный заряд", "Elementary charge", "1.602×10⁻¹⁹"),
)

@Immutable
data class AppStrings(
    val ffiLang: FfiLang,
    val appName: String,
    val tabNotebook: String,
    val tabScientific: String,
    val tabPlotter: String,
    val tabProgrammer: String,

    val settingsTitle: String,
    val settingsTheme: String,
    val themeSystem: String,
    val themeDark: String,
    val themeLight: String,
    val settingsDynamicColor: String,
    val settingsDynamicColorDesc: String,
    val settingsHaptics: String,
    val settingsHapticsDesc: String,
    val settingsLanguage: String,
    val langSystem: String,
    val settingsPrecision: String,

    val copied: String,
    val clear: String,
    val examples: String,
    val close: String,

    val nbPlaceholder: String,
    val nbVarsLabel: String,
    val nbNoVars: String,
    val nbCopyNumber: String,
    val nbCopyFull: String,
    val nbInsertRef: String,
    val nbSendToPlot: String,
    val nbDefaultDoc: String,

    val sciHistory: String,
    val sciHistoryEmpty: String,
    val sciConstants: String,
    val sciSendNotebook: String,
    val sciSyntaxError: String,
    val sciMathError: String,

    val plotFunctions: String,
    val plotAddFn: String,
    val plotParams: String,
    val plotNoParams: String,
    val plotResetView: String,
    val plotSnapPoints: String,
    val plotTraceMode: String,
    val plotPanMode: String,
    val plotSnapRoot: String,
    val plotSnapIntersection: String,
    val plotSnapYIntercept: String,
    val plotSnapExtremum: String,
    val plotExprHint: String,

    val progExprLabel: String,
    val progExprHint: String,
    val progApply: String,
    val progSigned: String,
    val progUnsigned: String,
    val progSignedShort: String,
    val progUnsignedShort: String,
    val progBitGrid: String,
    val progBitGridHint: String,
    val progPopcount: String,
    val progBytesBe: String,
    val progConverterTitle: String,
    val progConvValue: String,
    val progSendNotebook: String,
    val progTabRegister: String,
    val progTabConverter: String,
)

val StringsEn = AppStrings(
    ffiLang = FfiLang.EN,
    appName = "LuminaCalc",
    tabNotebook = "Notebook",
    tabScientific = "Scientific",
    tabPlotter = "Plotter",
    tabProgrammer = "Programmer",

    settingsTitle = "Settings",
    settingsTheme = "Theme",
    themeSystem = "System",
    themeDark = "Dark",
    themeLight = "Light",
    settingsDynamicColor = "Material You dynamic color",
    settingsDynamicColorDesc = "Follow wallpaper palette (Android 12+)",
    settingsHaptics = "Haptic feedback",
    settingsHapticsDesc = "Tactile response on keys, bits, and graph snaps",
    settingsLanguage = "Language",
    langSystem = "System",
    settingsPrecision = "Decimal precision",

    copied = "Copied",
    clear = "Clear",
    examples = "Examples",
    close = "Close",

    nbPlaceholder = "Type expressions, e.g. 120 km/h in m/s",
    nbVarsLabel = "Variables",
    nbNoVars = "Define with x = 42",
    nbCopyNumber = "Copy number",
    nbCopyFull = "Copy with units",
    nbInsertRef = "Insert ref",
    nbSendToPlot = "Send to Plotter",
    nbDefaultDoc = """
# Physics & SI Units
dist = 420 km
speed = 120 km/h
speed in m/s
time = dist / speed in min

# Exact 96-bit Decimal & %
0.1 + 0.2
price = 2490
price - 15%
20% of price

# Geometry & Constants
r = 5 cm
area = pi * r^2 in cm^2
sin(30°) + cos(60°)

# Block Aggregates & Line Refs
120
340
540
sum
avg
#22 + #23

# Data & Temperature (SI)
(0xFF << 4) | 0x0A in hex
1 GiB in MB
22 °C in °F
    """.trimIndent(),

    sciHistory = "History",
    sciHistoryEmpty = "Press '=' to save calculations here.",
    sciConstants = "Constants",
    sciSendNotebook = "To Notebook",
    sciSyntaxError = "Syntax ERROR",
    sciMathError = "Math ERROR",

    plotFunctions = "Functions",
    plotAddFn = "Add",
    plotParams = "Parameters",
    plotNoParams = "Use unknown parameters (e.g. a * sin(b * x)) to auto-create sliders.",
    plotResetView = "Reset",
    plotSnapPoints = "Snap",
    plotTraceMode = "Trace",
    plotPanMode = "Pan",
    plotSnapRoot = "Root",
    plotSnapIntersection = "Intersection",
    plotSnapYIntercept = "Y-intercept",
    plotSnapExtremum = "Extremum",
    plotExprHint = "y = a * sin(b * x)",

    progExprLabel = "Bitwise expression",
    progExprHint = "(0xFF << 4) | 0x0A or x ^ 0xFF",
    progApply = "Apply",
    progSigned = "Signed",
    progUnsigned = "Unsigned",
    progSignedShort = "Signed",
    progUnsignedShort = "Unsigned",
    progBitGrid = "Bit Grid",
    progBitGridHint = "Tap or swipe across bits",
    progPopcount = "Ones",
    progBytesBe = "Bytes (BE)",
    progConverterTitle = "SI Unit Converter",
    progConvValue = "Value",
    progSendNotebook = "To Notebook",
    progTabRegister = "Register & Bits",
    progTabConverter = "SI Converter",
)

val StringsRu = AppStrings(
    ffiLang = FfiLang.RU,
    appName = "LuminaCalc",
    tabNotebook = "Блокнот",
    tabScientific = "Инженерный",
    tabPlotter = "Графики",
    tabProgrammer = "Программист",

    settingsTitle = "Настройки",
    settingsTheme = "Тема",
    themeSystem = "Системная",
    themeDark = "Тёмная",
    themeLight = "Светлая",
    settingsDynamicColor = "Цвета Material You",
    settingsDynamicColorDesc = "Палитра из системных обоев (Android 12+)",
    settingsHaptics = "Тактильный отклик",
    settingsHapticsDesc = "Отклик кнопок, битов и прилипания на графике",
    settingsLanguage = "Язык",
    langSystem = "Системный",
    settingsPrecision = "Точность знаков",

    copied = "Скопировано",
    clear = "Очистить",
    examples = "Примеры",
    close = "Закрыть",

    nbPlaceholder = "Введите выражение, например: 120 km/h in m/s",
    nbVarsLabel = "Переменные",
    nbNoVars = "Задайте через x = 42",
    nbCopyNumber = "Копировать число",
    nbCopyFull = "Копировать с единицами",
    nbInsertRef = "Вставить ссылку",
    nbSendToPlot = "Построить график",
    nbDefaultDoc = """
# Физика и единицы СИ
dist = 420 km
speed = 120 km/h
speed in m/s
time = dist / speed in min

# Точная арифметика 96-bit и %
0.1 + 0.2
price = 2490
price - 15%
20% of price

# Геометрия и константы
r = 5 cm
area = pi * r^2 in cm^2
sin(30°) + cos(60°)

# Итоги блока и ссылки на строки
120
340
540
sum
avg
#22 + #23

# Данные и температура (СИ)
(0xFF << 4) | 0x0A in hex
1 GiB in MB
22 °C in °F
    """.trimIndent(),

    sciHistory = "История",
    sciHistoryEmpty = "Нажмите «=», чтобы сохранить вычисление в историю.",
    sciConstants = "Константы",
    sciSendNotebook = "В блокнот",
    sciSyntaxError = "Синтаксис",
    sciMathError = "Мат. ошибка",

    plotFunctions = "Функции",
    plotAddFn = "Добавить",
    plotParams = "Параметры",
    plotNoParams = "Добавьте параметры (напр. a * sin(b * x)) — слайдеры появятся автоматически.",
    plotResetView = "Сброс",
    plotSnapPoints = "Прилипание",
    plotTraceMode = "Точки",
    plotPanMode = "Обзор",
    plotSnapRoot = "Корень",
    plotSnapIntersection = "Пересечение",
    plotSnapYIntercept = "Ось Y",
    plotSnapExtremum = "Экстремум",
    plotExprHint = "y = a * sin(b * x)",

    progExprLabel = "Побитовое выражение",
    progExprHint = "(0xFF << 4) | 0x0A или x ^ 0xFF",
    progApply = "Применить",
    progSigned = "Знаковое",
    progUnsigned = "Беззнаковое",
    progSignedShort = "Знак.",
    progUnsignedShort = "Беззн.",
    progBitGrid = "Битовая сетка",
    progBitGridHint = "Нажмите или проведите пальцем по битам",
    progPopcount = "Единиц",
    progBytesBe = "Байты (BE)",
    progConverterTitle = "Конвертер единиц СИ",
    progConvValue = "Значение",
    progSendNotebook = "В блокнот",
    progTabRegister = "Регистр и биты",
    progTabConverter = "Конвертер СИ",
)

fun stringsFor(lang: FfiLang): AppStrings = if (lang == FfiLang.RU) StringsRu else StringsEn

val LocalAppStrings = staticCompositionLocalOf { StringsEn }

@Composable
fun ProvideAppStrings(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val resolved = language.resolveFfiLang()
    CompositionLocalProvider(LocalAppStrings provides stringsFor(resolved), content = content)
}

@Composable
fun rememberLocalizedResources(): Resources {
    val context = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val ffiLang = LocalAppStrings.current.ffiLang
    return remember(context, baseConfig, ffiLang) {
        val config = Configuration(baseConfig)
        config.setLocale(Locale.forLanguageTag(if (ffiLang == FfiLang.RU) "ru" else "en"))
        context.createConfigurationContext(config).resources
    }
}
