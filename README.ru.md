# LuminaCalc

[English](README.md) | **Русский**

**LuminaCalc** — нативный калькулятор для Windows, Linux и Android с общим математическим ядром на Rust (`lumina-core`). Десктопная версия написана на `egui` / `eframe`, а Android-версия — на Kotlin, Jetpack Compose и Material 3 поверх моста UniFFI, поэтому результаты расчётов на обеих платформах полностью совпадают.

![Демо LuminaCalc](preview.gif)

[![Latest Release](https://img.shields.io/github/v/release/H1rolce/LuminaCalc?label=%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C%20%D0%BF%D0%BE%D1%81%D0%BB%D0%B5%D0%B4%D0%BD%D0%B8%D0%B9%20%D1%80%D0%B5%D0%BB%D0%B8%D0%B7&style=for-the-badge)](https://github.com/H1rolce/LuminaCalc/releases/latest)

---

## Возможности

- **Блокнот (Soulver / Numi).** Многострочные вычисления с пересчётом при вводе: переменные, ссылки на строки (`#1`, `#2`), агрегаты по блоку (`sum`/`сумма`, `avg`/`среднее`), перевод физических величин (`120 км/ч в м/с`, `22 °C в °F`) и систем счисления (`255 в hex`). На Android над системной клавиатурой расположена быстрая панель операторов и переменных, а список результатов вынесен в вытягиваемую панель Material 3 (`BottomSheetScaffold`), которая сама сворачивается при открытии клавиатуры.
- **Инженерный калькулятор (Casio ClassWiz / fx-991ES / SC-991ESP).** Интерактивный 2D Natural-V.P.A.M. дисплей с многоэтажными и смешанными дробями (`a b/c`), скобками внутри дробей (`((2+5)*2)/(3)`), отображением экспоненциальных констант (`1.380649×10⁻²³`) и установкой курсора кликом или касанием. Поддерживаются `SHIFT`, `HYP`, `DEG/RAD/GRAD`, `S⇔D` (`d/c`), `ENG`, меню `CONST` (включая физические константы `k`, `h`, `Nₐ`, `G`, `e₀`), память (`MC/MR/STO/M+/M-`), цепочка вычислений через `Ans`, автозакрытие скобок по `=`, удаление целыми токенами по `DEL` и сохраняемая история.
- **Графики (2D Plotter).** Построение нескольких функций на `egui_plot` (десктоп) или Jetpack Compose `Canvas` (Android), автоматические ползунки для свободных параметров (`y = a * sin(b * x)`) с анимацией, разрыв на асимптотах (`1/x`, `tan(x)`) и прилипание к корням, экстремумам, пересечениям с осью Y и между графиками.
- **Программист и конвертер единиц.** Регистр на 64, 32, 16 или 8 бит (`HEX`/`DEC`/`OCT`/`BIN`, знаковый и беззнаковый режимы, компактный блок побитовых операций, 64-битная сетка с переключением нажатием и свайпом) и конвертер единиц СИ.
- **Интеграция с десктопом.** Работает на Windows и Linux (Wayland и X11, `app_id = "luminacalc"` и `.desktop`-ярлык). На Windows читает системный акцент из `DWM\AccentColor`, сохраняет состояние в TOML, вызывается глобальным сочетанием `Ctrl+Alt+Space`, поддерживает режим поверх всех окон и поставляется со встроенными иконками.
- **Интеграция с Android.** Поддерживает Android 9+ (API 28+): edge-to-edge, динамические цвета Material You на Android 12+ (с запасной палитрой на Android 9–11), темы «Системная / Тёмная / Светлая», монохромная адаптивная иконка на Android 13+, семантический виброотклик с переключателем в настройках и локализация RU / EN.

---

## Скачать

Готовые сборки для Windows, Linux и Android доступны на странице [**Последнего релиза**](https://github.com/H1rolce/LuminaCalc/releases/latest) (см. также [все релизы](https://github.com/H1rolce/LuminaCalc/releases)):

- **Windows (x86_64):** `LuminaCalc-windows-x86_64.zip` (портативный `LuminaCalc.exe`, распакуйте и запустите).
- **Linux (x86_64 AppImage):** `LuminaCalc-linux-x86_64.AppImage`:
  ```bash
  chmod +x LuminaCalc-linux-x86_64.AppImage
  ./LuminaCalc-linux-x86_64.AppImage
  ```
- **Linux (x86_64 tar.gz):** `LuminaCalc-linux-x86_64.tar.gz` (исполняемый файл `luminacalc`, ярлык `luminacalc.desktop` и иконка `luminacalc.png`).
- **Android (arm64-v8a + x86_64):** `LuminaCalc-android.apk` (Android 9+ / API 28+).

---

## Горячие клавиши (десктоп)

| Сочетание | Действие |
|---|---|
| `Ctrl+Alt+Space` | Глобальный вызов / фокус окна (Windows / X11; в Wayland настройка выполняется через композитор) |
| `Ctrl+1` … `Ctrl+4` | Переключение вкладок (Блокнот / Инженерный / Графики / Программист) |
| `Ctrl++` / `Ctrl+-` | Увеличить / уменьшить шрифт в Блокноте |
| `S` / `Shift+S` / `Ctrl+S` | Инженерный: `sin(` / `asin(` / `sinh(` (независимо от раскладки) |
| `O` / `Shift+O` / `Ctrl+O` | Инженерный: `cos(` / `acos(` / `cosh(` (независимо от раскладки) |
| `T` / `Shift+T` / `Ctrl+T` | Инженерный: `tan(` / `atan(` / `tanh(` (независимо от раскладки) |
| `L` / `N` / `R` / `Q` / `P` / `E` / `Shift+E` / `D` | Инженерный: `log(`, `ln(`, `√(`, `²`, `π`, `e`, `×10ˣ`, `S⇔D` |
| `F5` / `F6` / `F7` / `F8` | Программист: переключение `HEX` / `DEC` / `OCT` / `BIN` |
| `◀` `▶` `▲` `▼` `Tab` | Навигация по выражению, дробям и истории в Инженерном режиме |
| `Esc` | Очистить выражение / закрыть меню `CONST` |

---

## Сборка из исходников

### Десктоп (Windows и Linux)

Требуется Rust (`edition = 2024`).

На **Linux (Ubuntu / Debian)** предварительно установите системные `-dev` пакеты:

```bash
sudo apt-get update
sudo apt-get install -y pkg-config libxkbcommon-dev libwayland-dev libx11-dev libxi-dev \
  libxcursor-dev libxrandr-dev libgl1-mesa-dev libfontconfig1-dev libgtk-3-dev \
  libxcb-render0-dev libxcb-shape0-dev libxcb-xfixes0-dev
```

Запуск тестов, линтера и релизной сборки:

```bash
# Запуск тестов всего workspace
cargo test --workspace

# Проверка линтером
cargo clippy --workspace --all-targets -- -D warnings

# Оптимизированная release-сборка (-O3, fat LTO, single codegen-unit, strip)
cargo build --release -p lumina-ui
```

### Android

Требуются JDK 21, Android SDK (`platforms;android-37.2`, `build-tools;37.0.0`), Android NDK (находится автоматически в `$ANDROID_HOME/ndk/` или через `ANDROID_NDK_HOME`), таргеты Rust для Android и `cargo-ndk`:

```bash
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
```

Задайте переменную `ANDROID_HOME` (или создайте `android/local.properties` со строкой `sdk.dir=...`) и запустите Gradle. Сборка автоматически скомпилирует `liblumina_ffi.so` через `cargo-ndk` и сгенерирует Kotlin-биндинги UniFFI:

```bash
cd android

# JVM-тесты (паритет FFI и ViewModel), lint и debug APK
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

# Release APK с минификацией R8 (неподписанный; подпись через zipalign + apksigner)
./gradlew :app:assembleRelease
```

---

## Архитектура проекта

В Cargo Workspace три крейта (`lumina-core`, `lumina-ui`, `lumina-ffi`), а в директории `android/` находится нативный Android-проект.

```text
LuminaCalc/
├── Cargo.toml                  # Workspace + release-профиль (-O3, LTO fat, strip)
├── LICENSE                     # Лицензия MIT
├── lumina-core/                # Чистое математическое ядро (0 GUI-зависимостей)
│   ├── src/
│   │   ├── lib.rs              # Публичный фасад ядра
│   │   ├── error.rs            # CalcError, ErrorKind, ErrorCategory (Syntax vs Math), Span
│   │   ├── lexer.rs            # Zero-copy лексер на winnow (EN/RU, 0x/0b/0o, °, ², ³, #ref)
│   │   ├── parser.rs           # Precedence-climbing парсер, неявное умножение, смешанные дроби, auto_close_parens
│   │   ├── eval.rs             # Точный 96-битный Decimal, f64-fallback для экспонент, модульная тригонометрия
│   │   ├── units.rs            # Размерностный анализ (8D-вектор: 7 SI + Info) и таблица единиц
│   │   ├── value.rs            # Value, UnitHint, форматирование (Decimal/Sci/Radix/Eng/Fraction)
│   │   ├── highlight.rs        # Семантическая классификация токенов для подсветки синтаксиса
│   │   ├── notebook.rs         # Реактивный движок блокнота с кэшированием AST по строкам
│   │   ├── plot.rs             # Быстрый f64-вычислитель, семплирование кривых, поиск корней/пересечений
│   │   └── programmer.rs       # BitRegister (8/16/32/64-bit, signed/unsigned, сдвиги, повороты)
│   └── tests/
│       └── integration.rs      # Интеграционные тесты ядра
├── lumina-ffi/                 # UniFFI-мост между lumina-core и Kotlin/Android
│   ├── uniffi.toml             # Конфигурация Kotlin-биндингов (com.luminacalc.ffi)
│   └── src/
│       ├── lib.rs              # UniFFI scaffolding, быстрые вычисления, конвертер, подсветка
│       ├── sci_ffi.rs          # ScientificSession (состояние, 2D AST, дроби, история, отмена)
│       ├── math_ast.rs         # Плоский FFI 2D AST (Frac, MixedFrac, SciNum, Sup, Sqrt, Slot)
│       ├── notebook_ffi.rs     # NotebookSession с UTF-16 спанами подсветки и ошибок
│       ├── plot_ffi.rs         # Парсинг параметров и семплирование области графика
│       ├── prog_ffi.rs         # Обёртка ProgrammerSession над битовым регистром
│       ├── error_i18n.rs       # Локализация ошибок RU / EN
│       └── utf16.rs            # Преобразование байтовых спанов UTF-8 в индексы UTF-16 Kotlin
├── lumina-ui/                  # Десктопный интерфейс на eframe / egui
│   ├── build.rs                # Встраивание многоразмерной icon.ico на Windows
│   ├── assets/                 # icon.png, icon.ico, icon.rc, luminacalc.desktop
│   └── src/
│       ├── main.rs             # Точка входа eframe, окно без рамок, иконка окна/панели задач
│       ├── app.rs              # Корневое состояние, хоткеи, буфер обмена, дебаунс сохранения TOML
│       ├── state.rs            # Сериализация/десериализация AppState в state.toml
│       ├── style.rs            # Дизайн-система, палитры Dark/Light, шрифты, подсветка LayoutJob
│       ├── win_theme.rs        # Чтение системной темы и AccentColor из реестра Windows (advapi32)
│       ├── titlebar.rs         # Кастомная шапка окна, пропорциональные вкладки, 8-сторонний ресайз
│       ├── toast.rs            # Лёгкие всплывающие уведомления поверх UI
│       ├── i18n.rs             # Локализация RU / EN и перевод ErrorKind
│       ├── notebook_view.rs    # Двухколоночный редактор блокнота с кэшем LayoutJob и результатов
│       ├── sci_view.rs         # Инженерный калькулятор (раскладка Casio SC-991ESP, CONST, Ans, smart DEL)
│       ├── math_display.rs     # Интерактивный 2D Natural-V.P.A.M. парсер, рендер и hit-testing
│       ├── plot_view.rs        # Интерфейс плоттера, слайдеры параметров, кэш PlotPoints::Borrowed
│       └── prog_view.rs        # Битовая сетка программиста и кэшируемый конвертер единиц
└── android/                    # Нативное Android-приложение (Kotlin + Jetpack Compose + Material 3)
    ├── gradle/libs.versions.toml
    └── app/
        ├── build.gradle.kts    # Автосборка cargo-ndk, uniffi-bindgen и минификация R8
        └── src/
            ├── main/kotlin/com/luminacalc/android/
            │   ├── MainActivity.kt
            │   ├── data/       # Настройки DataStore и сохранённое состояние
            │   ├── ui/         # Тема Material You, JetBrains Mono с tnum, виброотклик, i18n
            │   └── feature/    # Блокнот, Инженерный (MathDisplayCanvas), Графики, Программист
            └── test/kotlin/    # JVM-тесты (паритет FFI, константы, OffsetMapping, ViewModel)
```

### Поток данных и разделение ответственности

```mermaid
flowchart LR
    Desktop["lumina-ui (egui / eframe)"] -->|строка / события| Core["lumina-core (pure Rust)"]
    Android["android (Kotlin / Compose)"] <-->|UniFFI / JNA| FFI["lumina-ffi (cdylib)"]
    FFI -->|вызовы| Core
    subgraph Core
        Lexer["lexer.rs (winnow)"] --> Parser["parser.rs (AST)"]
        Lexer --> HL["highlight.rs (HighlightSpan)"]
        Parser --> Eval["eval.rs (Decimal + f64 fallback)"]
        Parser --> Plot["plot.rs (f64 + Solvers)"]
        Eval --> Units["units.rs (8D Dim)"]
        Eval --> Val["value.rs (Format / Fraction)"]
    end
    HL -->|цветовые спаны| Desktop
    Val -->|Value / CalcError| Desktop
    Plot -->|сегменты + SnapPoint| Desktop
```

---

## Технические детали

### 1. Точная арифметика, `f64`-fallback и тригонометрия (`lumina-core`)
- Базовые операции выполняются в 96-битном `rust_decimal::Decimal`, без ошибок округления IEEE 754 (`0.1 + 0.2 = 0.3`).
- Экспоненциальные числа и произведения за пределами диапазона `Decimal` (`10⁻²⁸..10²⁸`), например постоянная Больцмана `k = 1.380649e-23`, постоянная Планка `h = 6.62607015e-34`, `k^2` и `h * c / 500e-9`, вычисляются через `f64`-fallback (`Value::approx_f64`) без влияния на обычную `Decimal`-арифметику и проверки переполнения.
- Трансцендентные функции вычисляются в `f64` с округлением до 15 значащих цифр. В режимах `Deg` и `Grad` угол предварительно приводится по модулю `360` или `400` в `Decimal`: `sin(180°)` и `cos(90°)` дают ровно `0`, а на полюсах (`tan(90°)`, `tan(π/2)`, `cot(180°)`) возвращается `ErrorKind::Domain` (`Math ERROR`).
- Отрицательный ноль (`-0`) нормализуется на уровне `Decimal` и при форматировании.
- Каждая ошибка хранит байтовый `Span` и категорию `ErrorCategory::{Syntax, Math}`. При обработке ввода пользователя не используются `.unwrap()` и `.expect()`, а `NaN` и `Infinity` не попадают в интерфейс.

### 2. Парсер и приоритеты (Casio ClassWiz)
- Приоритет от низшего к высшему: `in`-конвертация → `|` → `xor` → `&` → `<<`/`>>` → `+`/`-` → `*`/`/`/`mod`/`of`/`%` → неявное умножение (`2(3+4)`, `(2+3)(4+5)`, `(2+3)2`, `2pi`, `3sin(30)`, `2Ans`, `1/2pi = 1/(2π)`) → унарные `-`/`+`/`~` → `^` (правоассоциативная: `2^3^2 = 512`, `-2^2 = -4`) → постфиксные `!`, `%`, `²`, `³` → первичные выражения (включая смешанные дроби `2 3/5 = 2.6` и `-2 3/5 = -2.6`).
- В инженерном режиме `auto_close_parens` закрывает незакрытые скобки при нажатии `=` (`sin(30` → `sin(30)`).

### 3. Размерностный анализ (`units.rs`)
- Размерность хранится в 8-байтовом векторе степеней `Dim([i8; 8])` (длина, масса, время, ток, температура, количество вещества, сила света, информация в битах).
- Смещённые шкалы (`°C`, `°F`) переводятся через кельвины без накопления погрешности.

### 4. Интерактивный 2D Natural-V.P.A.M. рендер (`math_display.rs` + `MathDisplayCanvas.kt`)
- Отдельный парсер строит дерево `MathNode` (`Frac`, `MixedFrac`, `SciNum`, `Sup`, `Sqrt`, `Paren`, `Slot`) с точными байтовыми диапазонами даже для неполных выражений; аналогичный парсер в `lumina-ffi/src/math_ast.rs` обслуживает Android.
- При отрисовке собираются кликабельные области `HitZone` и позиция мигающего курсора `CaretPos`, чтобы курсор можно было поставить в числитель, знаменатель, показатель степени или между цифрами.
- Готовое дерево `MathNode` кэшируется в `ScientificView`, поэтому мигание курсора не вызывает повторный парсинг.

### 5. Кэширование десктопного UI и работа в простое
- **Блокнот:** кэширует `LayoutJob` по ключу `(doc_version, theme, accent, font_size, wrap_width)` (а не `Arc<Galley>`, чтобы избежать устаревших UV-координат после перепаковки атласа шрифтов) и отформатированные строки результатов.
- **Плоттер:** кэширует семплированные сегменты и точки прилипания по `(version, bounds)` и передаёт их в `egui_plot` через `PlotPoints::Borrowed` без копирования.
- **Программист:** кэширует результат конвертера единиц по `(cat, from, to, val)`.
- **Простой:** отложенная запись `state.toml` (`0.8s`) и тосты используют `request_repaint_after`, благодаря чему нагрузка на CPU и GPU в простое близка к нулю.

### 6. Производительность и архитектура Android
- Состояние обновляется однонаправленно (`ViewModel` + `@Immutable` `StateFlow`) с включённым Compose Strong Skipping.
- Вызовы FFI, пересчёт длинного Блокнота и семплирование графиков выполняются на `Dispatchers.Default` с отменой устаревших задач (`collectLatest`), не блокируя UI-поток при вводе, панорамировании и свайпе по битам.
- Для числовых дисплеев и формул включены табличные цифры (`fontFeatureSettings = "tnum"`) и встроен вариативный шрифт `JetBrains Mono`, а остальные элементы интерфейса используют системный шрифт Material You.

---

## Лицензия

Лицензия **MIT**. Подробности — в файле [LICENSE](LICENSE).
