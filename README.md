# LuminaCalc

**English** | [Русский](README.ru.md)

**LuminaCalc** is a native calculator for Windows, Linux, and Android built around a shared Rust math engine (`lumina-core`). The desktop app uses `egui` / `eframe`, and the Android port uses Kotlin, Jetpack Compose, and Material 3 over a UniFFI bridge so every calculation produces the same result on both platforms.

![LuminaCalc Preview](preview.gif)

[![Latest Release](https://img.shields.io/github/v/release/H1rolce/LuminaCalc?label=Download%20Latest%20Release&style=for-the-badge)](https://github.com/H1rolce/LuminaCalc/releases/latest)

---

## Features

- **Notebook (Soulver / Numi style).** Multi-line calculations that update as you type: variables, line references (`#1`, `#2`), block aggregates (`sum`, `avg`), physical unit conversions (`120 km/h in m/s`, `22 °C in °F`), and base conversions (`255 in hex`). On Android, a quick symbol/variable bar sits above the system keyboard and results live in a pull-up Material 3 sheet that collapses automatically when the keyboard opens.
- **Scientific Calculator (Casio ClassWiz / fx-991ES / SC-991ESP style).** Interactive 2D Natural-V.P.A.M. display with nested fractions, mixed fractions (`a b/c`), balanced parentheses inside fractions (`((2+5)*2)/(3)`), scientific-notation rendering (`1.380649×10⁻²³`), and clickable or tappable caret placement. Includes `SHIFT`, `HYP`, `DEG/RAD/GRAD`, `S⇔D` (`d/c`), `ENG`, `CONST` (including physical constants such as `k`, `h`, `Nₐ`, `G`, and `e₀`), memory (`MC/MR/STO/M+/M-`), `Ans` chaining after `=`, automatic parenthesis closing, token-aware `DEL`, and saved history.
- **2D Function Plotter.** Multiple curves on `egui_plot` (desktop) or Jetpack Compose `Canvas` (Android), automatic sliders for free parameters (`y = a * sin(b * x)`) with animation, discontinuity splitting around asymptotes (`1/x`, `tan(x)`), and snapping to roots, extrema, Y-intercepts, and curve intersections.
- **Programmer & Unit Converter.** 64/32/16/8-bit register (`HEX`/`DEC`/`OCT`/`BIN`, signed and unsigned, compact bitwise ops, clickable and drag-paintable 64-bit grid) paired with an international SI unit converter.
- **Desktop Integration.** Runs on Windows and Linux (Wayland / X11 with `app_id = "luminacalc"` and a `.desktop` entry). Reads the Windows accent color from `DWM\AccentColor`, saves state to TOML, supports a global summon shortcut (`Ctrl+Alt+Space`), always-on-top mode, and embeds multi-resolution icons.
- **Android Integration.** Targets Android 9+ (API 28+) with edge-to-edge layout, Material You dynamic color on Android 12+ (with a fallback palette on Android 9–11), System / Dark / Light theme selection, a themed monochrome icon on Android 13+, semantic haptic feedback with an in-app toggle, and English / Russian localization.

---

## Download

Prebuilt binaries for Windows, Linux, and Android are on the [**Latest Release**](https://github.com/H1rolce/LuminaCalc/releases/latest) page (see also [all releases](https://github.com/H1rolce/LuminaCalc/releases)):

- **Windows (x86_64):** `LuminaCalc-windows-x86_64.zip` (portable `LuminaCalc.exe`, extract and run).
- **Linux (x86_64 AppImage):** `LuminaCalc-linux-x86_64.AppImage`:
  ```bash
  chmod +x LuminaCalc-linux-x86_64.AppImage
  ./LuminaCalc-linux-x86_64.AppImage
  ```
- **Linux (x86_64 tar.gz):** `LuminaCalc-linux-x86_64.tar.gz` (`luminacalc` binary, `luminacalc.desktop` launcher, and `luminacalc.png` icon).
- **Android (arm64-v8a + x86_64):** `LuminaCalc-android.apk` (Android 9+ / API 28+).

---

## Keyboard Shortcuts (Desktop)

| Shortcut | Action |
|---|---|
| `Ctrl+Alt+Space` | Global summon / focus window (Windows / X11; on Wayland configure via compositor) |
| `Ctrl+1` … `Ctrl+4` | Switch tabs (Notebook / Scientific / Plotter / Programmer) |
| `Ctrl++` / `Ctrl+-` | Increase / decrease Notebook font size |
| `S` / `Shift+S` / `Ctrl+S` | Scientific: `sin(` / `asin(` / `sinh(` (layout-independent) |
| `O` / `Shift+O` / `Ctrl+O` | Scientific: `cos(` / `acos(` / `cosh(` (layout-independent) |
| `T` / `Shift+T` / `Ctrl+T` | Scientific: `tan(` / `atan(` / `tanh(` (layout-independent) |
| `L` / `N` / `R` / `Q` / `P` / `E` / `Shift+E` / `D` | Scientific: `log(`, `ln(`, `√(`, `²`, `π`, `e`, `×10ˣ`, `S⇔D` |
| `F5` / `F6` / `F7` / `F8` | Programmer: switch `HEX` / `DEC` / `OCT` / `BIN` |
| `◀` `▶` `▲` `▼` `Tab` | Navigate expression, fractions, and history in Scientific mode |
| `Esc` | Clear expression / close `CONST` menu |

---

## Building from Source

### Desktop (Windows & Linux)

Requires Rust (`edition = 2024`).

On **Linux (Ubuntu / Debian)**, install the system development libraries first:

```bash
sudo apt-get update
sudo apt-get install -y pkg-config libxkbcommon-dev libwayland-dev libx11-dev libxi-dev \
  libxcursor-dev libxrandr-dev libgl1-mesa-dev libfontconfig1-dev libgtk-3-dev \
  libxcb-render0-dev libxcb-shape0-dev libxcb-xfixes0-dev
```

Then run tests, Clippy, or build the release binary:

```bash
# Run the full workspace test suite
cargo test --workspace

# Run Clippy with warnings as errors
cargo clippy --workspace --all-targets -- -D warnings

# Optimized release build (-O3, fat LTO, single codegen-unit, strip)
cargo build --release -p lumina-ui
```

### Android

Requires JDK 21, Android SDK (`platforms;android-37.2`, `build-tools;37.0.0`), Android NDK (auto-detected from `$ANDROID_HOME/ndk/` or `ANDROID_NDK_HOME`), Rust Android targets, and `cargo-ndk`:

```bash
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
```

Set `ANDROID_HOME` (or create `android/local.properties` with `sdk.dir=...`), then run Gradle. The build compiles `liblumina_ffi.so` via `cargo-ndk` and generates Kotlin UniFFI bindings automatically:

```bash
cd android

# JVM unit tests (FFI parity + ViewModel state), lint, and debug APK
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

# R8-minified release APK (unsigned; align and sign with zipalign + apksigner)
./gradlew :app:assembleRelease
```

---

## Architecture

The Cargo workspace contains three crates (`lumina-core`, `lumina-ui`, `lumina-ffi`), and `android/` holds the native Android project.

```text
LuminaCalc/
├── Cargo.toml                  # Workspace + release profile (-O3, fat LTO, strip)
├── LICENSE                     # MIT License
├── lumina-core/                # Headless calculation engine (zero GUI dependencies)
│   ├── src/
│   │   ├── lib.rs              # Public core facade
│   │   ├── error.rs            # CalcError, ErrorKind, ErrorCategory (Syntax vs Math), Span
│   │   ├── lexer.rs            # Zero-copy winnow lexer (EN/RU, 0x/0b/0o, °, ², ³, #ref)
│   │   ├── parser.rs           # Precedence-climbing parser, implicit mul, mixed fracs, auto_close_parens
│   │   ├── eval.rs             # Exact 96-bit Decimal evaluator, f64 scientific fallback, modular trig
│   │   ├── units.rs            # Dimensional analysis (8D vector: 7 SI + Info) & unit table
│   │   ├── value.rs            # Value, UnitHint, formatters (Decimal/Sci/Radix/Eng/Fraction)
│   │   ├── highlight.rs        # Semantic token classification for syntax highlighting
│   │   ├── notebook.rs         # Reactive notebook engine with per-line AST caching
│   │   ├── plot.rs             # Fast f64 evaluator, curve sampler, root/intersection solvers
│   │   └── programmer.rs       # BitRegister (8/16/32/64-bit, signed/unsigned, shifts/rotates)
│   └── tests/
│       └── integration.rs      # End-to-end core integration tests
├── lumina-ffi/                 # UniFFI bridge exposing lumina-core to Kotlin/Android
│   ├── uniffi.toml             # Kotlin bindings config (com.luminacalc.ffi)
│   └── src/
│       ├── lib.rs              # UniFFI scaffolding, quick eval, converter, highlight exports
│       ├── sci_ffi.rs          # ScientificSession (state, 2D AST, fractions, history, undo)
│       ├── math_ast.rs         # Flat FFI 2D math AST (Frac, MixedFrac, SciNum, Sup, Sqrt, Slot)
│       ├── notebook_ffi.rs     # NotebookSession with UTF-16 highlight/error spans
│       ├── plot_ffi.rs         # Plotter inspection and viewport sampling
│       ├── prog_ffi.rs         # ProgrammerSession bit register bridge
│       ├── error_i18n.rs       # Localized EN/RU error formatting
│       └── utf16.rs            # UTF-8 byte span to Kotlin UTF-16 offset conversion
├── lumina-ui/                  # Desktop UI built on eframe / egui
│   ├── build.rs                # Embeds multi-resolution icon.ico on Windows
│   ├── assets/                 # icon.png, icon.ico, icon.rc, luminacalc.desktop
│   └── src/
│       ├── main.rs             # eframe entry point, frameless viewport, window/taskbar icon
│       ├── app.rs              # Root state, shortcuts, clipboard, debounced TOML persistence
│       ├── state.rs            # AppState serialization/deserialization (state.toml)
│       ├── style.rs            # Design system, Dark/Light palettes, fonts, LayoutJob highlighter
│       ├── win_theme.rs        # Windows registry reader for system theme & AccentColor
│       ├── titlebar.rs         # Custom titlebar, proportional tabs, 8-way frameless resize
│       ├── toast.rs            # Lightweight foreground toast notifications
│       ├── i18n.rs             # EN / RU localization & ErrorKind formatting
│       ├── notebook_view.rs    # Two-column notebook view with LayoutJob & result caching
│       ├── sci_view.rs         # Scientific calculator (Casio SC-991ESP grid, CONST, Ans, smart DEL)
│       ├── math_display.rs     # Interactive 2D Natural-V.P.A.M. parser, renderer & hit-tester
│       ├── plot_view.rs        # Plotter UI, parameter sliders, PlotPoints::Borrowed cache
│       └── prog_view.rs        # Interactive bit grid & cached engineering unit converter
└── android/                    # Native Android app (Kotlin + Jetpack Compose + Material 3)
    ├── gradle/libs.versions.toml
    └── app/
        ├── build.gradle.kts    # Automated cargo-ndk, uniffi-bindgen, R8 minification
        └── src/
            ├── main/kotlin/com/luminacalc/android/
            │   ├── MainActivity.kt
            │   ├── data/       # DataStore preferences & workspace state
            │   ├── ui/         # Material You theme, JetBrains Mono tabular styles, haptics, i18n
            │   └── feature/    # notebook, scientific (MathDisplayCanvas), plotter, programmer
            └── test/kotlin/    # JVM parity tests (FFI, scientific constants, OffsetMapping, ViewModels)
```

### Data Flow

```mermaid
flowchart LR
    Desktop["lumina-ui (egui / eframe)"] -->|expression / events| Core["lumina-core (pure Rust)"]
    Android["android (Kotlin / Compose)"] <-->|UniFFI / JNA| FFI["lumina-ffi (cdylib)"]
    FFI -->|calls| Core
    subgraph Core
        Lexer["lexer.rs (winnow)"] --> Parser["parser.rs (AST)"]
        Lexer --> HL["highlight.rs (HighlightSpan)"]
        Parser --> Eval["eval.rs (Decimal + f64 fallback)"]
        Parser --> Plot["plot.rs (f64 + Solvers)"]
        Eval --> Units["units.rs (8D Dim)"]
        Eval --> Val["value.rs (Format / Fraction)"]
    end
    HL -->|syntax spans| Desktop
    Val -->|Value / CalcError| Desktop
    Plot -->|segments + SnapPoint| Desktop
```

---

## Technical Details

### 1. Exact Arithmetic, `f64` Fallback & Trigonometry (`lumina-core`)
- Regular arithmetic runs on 96-bit `rust_decimal::Decimal`, avoiding IEEE 754 rounding artifacts (`0.1 + 0.2 = 0.3`).
- Scientific-notation literals and products outside `Decimal`'s `10⁻²⁸..10²⁸` range (such as Boltzmann's constant `k = 1.380649e-23`, Planck's constant `h = 6.62607015e-34`, `k^2`, and `h * c / 500e-9`) fall back to `f64` via `Value::approx_f64` without altering ordinary `Decimal` calculations or overflow checks.
- Transcendental functions evaluate in `f64` and round to 15 significant digits. In `Deg` and `Grad` modes, angles are reduced modulo `360` / `400` in `Decimal` first: `sin(180°)` and `cos(90°)` return exact `0`, while poles (`tan(90°)`, `tan(π/2)`, `cot(180°)`) return `ErrorKind::Domain` (`Math ERROR`).
- Negative zero (`-0`) is normalized away in `Decimal` and during formatting.
- Every error carries a byte `Span` and an `ErrorCategory::{Syntax, Math}`. User input never hits `.unwrap()` or `.expect()`, and `NaN` / `Infinity` never appear in the UI.

### 2. Parser & Precedence (Casio ClassWiz)
- Precedence (low to high): `in`-conversion → `|` → `xor` → `&` → `<<`/`>>` → `+`/`-` → `*`/`/`/`mod`/`of`/`%` → implicit multiplication (`2(3+4)`, `(2+3)(4+5)`, `(2+3)2`, `2pi`, `3sin(30)`, `2Ans`, `1/2pi = 1/(2π)`) → unary `-`/`+`/`~` → `^` (right-associative: `2^3^2 = 512`, `-2^2 = -4`) → postfix `!`, `%`, `²`, `³` → primaries (including mixed fractions like `2 3/5 = 2.6` and `-2 3/5 = -2.6`).
- `auto_close_parens` balances trailing open parentheses on `=` in Scientific mode (`sin(30` → `sin(30)`).

### 3. Dimensional Analysis (`units.rs`)
- Physical dimensions are stored as an 8-byte exponent vector `Dim([i8; 8])` (length, mass, time, current, temperature, amount, luminous intensity, information in bits).
- Offset temperature scales (`°C`, `°F`) convert through Kelvin without precision drift.

### 4. Interactive 2D Natural-V.P.A.M. Renderer (`math_display.rs` + `MathDisplayCanvas.kt`)
- A dedicated 2D parser builds a spanned `MathNode` tree (`Frac`, `MixedFrac`, `SciNum`, `Sup`, `Sqrt`, `Paren`, `Slot`) even for incomplete expressions, mirrored in `lumina-ffi/src/math_ast.rs` for Android.
- Rendering records clickable `HitZone` rectangles and `CaretPos` coordinates for direct cursor placement inside numerators, denominators, exponents, or between digits.
- `ScientificView` caches the parsed `MathNode` tree so cursor blink ticks do not trigger re-parsing.

### 5. Desktop Caching & Idle Behavior
- **Notebook:** caches `LayoutJob` by `(doc_version, theme, accent, font_size, wrap_width)` (avoiding stale glyph-atlas UVs) together with formatted result strings.
- **Plotter:** caches sampled curve segments and snap points by `(version, bounds)` and passes them via `PlotPoints::Borrowed` without per-frame copies.
- **Programmer:** caches unit converter results by `(cat, from, to, val)`.
- **Idle behavior:** debounced TOML saves (`0.8s`) and toast notifications schedule repaints with `request_repaint_after`, keeping idle CPU and GPU usage near zero.

### 6. Android Performance & UI Architecture
- UI state flows unidirectionally (`ViewModel` + `@Immutable` `StateFlow`) with Compose Strong Skipping enabled.
- FFI calls, multi-line Notebook evaluation, and graph sampling run on `Dispatchers.Default` with stale-job cancellation (`collectLatest`) so the UI thread stays free during typing, pan/zoom, and bit-grid drags.
- Numeric readouts use tabular figures (`fontFeatureSettings = "tnum"`) with a bundled variable `JetBrains Mono` font for code, hex/binary grids, and formulas, while regular controls use the system Material You font.

---

## License

MIT License. See [LICENSE](LICENSE) for details.
