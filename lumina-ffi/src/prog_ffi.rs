use crate::error_i18n::{FfiError, FfiLang, to_ffi_error};
use lumina_core::{BitRegister, BitWidth, Radix};
use std::sync::Mutex;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiBitWidth {
    Bits8,
    Bits16,
    Bits32,
    Bits64,
}

impl From<BitWidth> for FfiBitWidth {
    fn from(w: BitWidth) -> Self {
        match w {
            BitWidth::Bits8 => FfiBitWidth::Bits8,
            BitWidth::Bits16 => FfiBitWidth::Bits16,
            BitWidth::Bits32 => FfiBitWidth::Bits32,
            BitWidth::Bits64 => FfiBitWidth::Bits64,
        }
    }
}

impl From<FfiBitWidth> for BitWidth {
    fn from(w: FfiBitWidth) -> Self {
        match w {
            FfiBitWidth::Bits8 => BitWidth::Bits8,
            FfiBitWidth::Bits16 => BitWidth::Bits16,
            FfiBitWidth::Bits32 => BitWidth::Bits32,
            FfiBitWidth::Bits64 => BitWidth::Bits64,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiRadix {
    Hex,
    Dec,
    Oct,
    Bin,
}

impl From<Radix> for FfiRadix {
    fn from(r: Radix) -> Self {
        match r {
            Radix::Hex => FfiRadix::Hex,
            Radix::Dec => FfiRadix::Dec,
            Radix::Oct => FfiRadix::Oct,
            Radix::Bin => FfiRadix::Bin,
        }
    }
}

impl From<FfiRadix> for Radix {
    fn from(r: FfiRadix) -> Self {
        match r {
            FfiRadix::Hex => Radix::Hex,
            FfiRadix::Dec => Radix::Dec,
            FfiRadix::Oct => Radix::Oct,
            FfiRadix::Bin => Radix::Bin,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiBitOp {
    Not,
    Neg,
    Shl1,
    Shr1,
    Rol1,
    Ror1,
    Clear,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiProgSnapshot {
    pub raw_bits: u64,
    pub width: FfiBitWidth,
    pub bit_count: u32,
    pub signed: bool,
    pub active_radix: FfiRadix,
    pub hex_grouped: String,
    pub dec_grouped: String,
    pub oct_grouped: String,
    pub bin_grouped: String,
    pub hex_plain: String,
    pub dec_plain: String,
    pub oct_plain: String,
    pub bin_plain: String,
    pub popcount: u32,
    pub be_bytes_hex: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiProgBitOutcome {
    pub snapshot: FfiProgSnapshot,
    pub changed: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiProgInputOutcome {
    pub snapshot: FfiProgSnapshot,
    pub accepted: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiProgExprOutcome {
    pub snapshot: FfiProgSnapshot,
    pub error: Option<FfiError>,
}

struct ProgEngine {
    reg: BitRegister,
    active_radix: Radix,
}

impl ProgEngine {
    fn new(raw: u64, width: BitWidth, signed: bool) -> Self {
        Self {
            reg: BitRegister::new(raw, width, signed),
            active_radix: Radix::Hex,
        }
    }

    fn snapshot(&self) -> FfiProgSnapshot {
        let bytes = self.reg.masked().to_be_bytes();
        let byte_count = (self.reg.width.bits() / 8) as usize;
        let be_bytes_hex = bytes[8 - byte_count..]
            .iter()
            .map(|b| format!("{b:02X}"))
            .collect::<Vec<_>>()
            .join(" ");

        FfiProgSnapshot {
            raw_bits: self.reg.masked(),
            width: self.reg.width.into(),
            bit_count: self.reg.width.bits(),
            signed: self.reg.signed,
            active_radix: self.active_radix.into(),
            hex_grouped: self.reg.format_hex(true),
            dec_grouped: self.reg.format_dec(true),
            oct_grouped: self.reg.format_oct(true),
            bin_grouped: self.reg.format_bin(true),
            hex_plain: self.reg.format_hex(false),
            dec_plain: self.reg.format_dec(false),
            oct_plain: self.reg.format_oct(false),
            bin_plain: self.reg.format_bin(false),
            popcount: self.reg.popcount(),
            be_bytes_hex,
        }
    }
}

#[derive(uniffi::Object)]
pub struct ProgrammerSession {
    inner: Mutex<ProgEngine>,
}

#[uniffi::export]
impl ProgrammerSession {
    #[uniffi::constructor]
    pub fn new(raw_bits: u64, width: FfiBitWidth, signed: bool) -> Self {
        Self {
            inner: Mutex::new(ProgEngine::new(raw_bits, width.into(), signed)),
        }
    }

    pub fn snapshot(&self) -> FfiProgSnapshot {
        self.inner
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .snapshot()
    }

    pub fn restore(&self, raw_bits: u64, width: FfiBitWidth, signed: bool) -> FfiProgSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.reg = BitRegister::new(raw_bits, width.into(), signed);
        eng.snapshot()
    }

    pub fn set_bit(&self, bit: u32, value: bool) -> FfiProgBitOutcome {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let changed = if bit < eng.reg.width.bits() && eng.reg.get_bit(bit) != value {
            eng.reg.toggle_bit(bit);
            true
        } else {
            false
        };
        FfiProgBitOutcome {
            snapshot: eng.snapshot(),
            changed,
        }
    }

    pub fn toggle_bit(&self, bit: u32) -> FfiProgBitOutcome {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let changed = if bit < eng.reg.width.bits() {
            eng.reg.toggle_bit(bit);
            true
        } else {
            false
        };
        FfiProgBitOutcome {
            snapshot: eng.snapshot(),
            changed,
        }
    }

    pub fn set_width(&self, width: FfiBitWidth) -> FfiProgSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.reg.set_width(width.into());
        eng.snapshot()
    }

    pub fn set_signed(&self, signed: bool) -> FfiProgSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.reg.signed = signed;
        eng.snapshot()
    }

    pub fn set_active_radix(&self, radix: FfiRadix) -> FfiProgSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.active_radix = radix.into();
        eng.snapshot()
    }

    pub fn set_radix_text(&self, input: String, radix: FfiRadix) -> FfiProgInputOutcome {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let r: Radix = radix.into();
        eng.active_radix = r;
        let accepted = eng.reg.parse_radix(&input, r);
        FfiProgInputOutcome {
            snapshot: eng.snapshot(),
            accepted,
        }
    }

    pub fn append_digit(&self, digit: String) -> FfiProgInputOutcome {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let radix = eng.active_radix;
        let cleaned = sanitize_radix_paste(&digit, radix, eng.reg.signed);
        if cleaned.is_empty() {
            return FfiProgInputOutcome {
                snapshot: eng.snapshot(),
                accepted: false,
            };
        }
        let cur = eng.reg.format_radix(radix, false);
        let combined = if cur == "0" && cleaned != "-" {
            cleaned
        } else {
            format!("{cur}{cleaned}")
        };
        let accepted = eng.reg.parse_radix(&combined, radix);
        FfiProgInputOutcome {
            snapshot: eng.snapshot(),
            accepted,
        }
    }

    pub fn backspace_digit(&self) -> FfiProgSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let radix = eng.active_radix;
        let mut cur = eng.reg.format_radix(radix, false);
        cur.pop();
        if cur.is_empty() || cur == "-" {
            eng.reg.clear();
        } else {
            let _ = eng.reg.parse_radix(&cur, radix);
        }
        eng.snapshot()
    }

    pub fn apply_unary(&self, op: FfiBitOp) -> FfiProgSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        match op {
            FfiBitOp::Not => eng.reg.bit_not(),
            FfiBitOp::Neg => eng.reg.negate(),
            FfiBitOp::Shl1 => eng.reg.shl(1),
            FfiBitOp::Shr1 => eng.reg.shr(1),
            FfiBitOp::Rol1 => eng.reg.rol(1),
            FfiBitOp::Ror1 => eng.reg.ror(1),
            FfiBitOp::Clear => eng.reg.clear(),
        }
        eng.snapshot()
    }

    pub fn apply_expression(&self, expr: String, lang: FfiLang) -> FfiProgExprOutcome {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let normalized = normalize_prog_expr(&expr, eng.active_radix);
        match eng.reg.eval_and_apply(&normalized) {
            Ok(_) => FfiProgExprOutcome {
                snapshot: eng.snapshot(),
                error: None,
            },
            Err(err) => FfiProgExprOutcome {
                snapshot: eng.snapshot(),
                error: Some(to_ffi_error(&expr, &err, lang)),
            },
        }
    }
}

fn is_valid_radix_digit(ch: char, radix: Radix) -> bool {
    match radix {
        Radix::Hex => ch.is_ascii_hexdigit(),
        Radix::Dec => ch.is_ascii_digit(),
        Radix::Oct => matches!(ch, '0'..='7'),
        Radix::Bin => matches!(ch, '0' | '1'),
    }
}

fn is_allowed_prog_operator(ch: char) -> bool {
    matches!(
        ch,
        '+' | '-' | '*' | '/' | '%' | '(' | ')' | '&' | '|' | '^' | '~' | '<' | '>'
    )
}

fn sanitize_radix_paste(raw: &str, radix: Radix, signed: bool) -> String {
    let trimmed = raw.trim();
    let (neg, rest) = if radix == Radix::Dec && signed {
        match trimmed.strip_prefix('-') {
            Some(r) => (true, r.trim_start()),
            None => (false, trimmed),
        }
    } else {
        (false, trimmed)
    };
    let rest = match radix {
        Radix::Hex => rest
            .strip_prefix("0x")
            .or_else(|| rest.strip_prefix("0X"))
            .unwrap_or(rest),
        Radix::Bin => rest
            .strip_prefix("0b")
            .or_else(|| rest.strip_prefix("0B"))
            .unwrap_or(rest),
        Radix::Oct => rest
            .strip_prefix("0o")
            .or_else(|| rest.strip_prefix("0O"))
            .unwrap_or(rest),
        Radix::Dec => rest,
    };
    let mut out = String::with_capacity(rest.len() + usize::from(neg));
    if neg {
        out.push('-');
    }
    for ch in rest.chars() {
        if is_valid_radix_digit(ch, radix) {
            out.push(ch.to_ascii_uppercase());
        }
    }
    out
}

pub fn normalize_prog_expr(expr: &str, radix: Radix) -> String {
    let chars: Vec<char> = expr.chars().collect();
    let mut out = String::with_capacity(expr.len() + 16);
    let mut i = 0usize;
    while i < chars.len() {
        let ch = chars[i];
        if ch.is_whitespace() {
            out.push(' ');
            i += 1;
            continue;
        }
        if ch == '^' {
            out.push_str(" xor ");
            i += 1;
            continue;
        }
        if is_allowed_prog_operator(ch) {
            out.push(ch);
            i += 1;
            continue;
        }
        if ch == '0'
            && i + 1 < chars.len()
            && matches!(chars[i + 1], 'x' | 'X' | 'b' | 'B' | 'o' | 'O')
        {
            let pfx_char = chars[i + 1].to_ascii_lowercase();
            let lit_radix = match pfx_char {
                'x' => Radix::Hex,
                'b' => Radix::Bin,
                _ => Radix::Oct,
            };
            out.push('0');
            out.push(pfx_char);
            i += 2;
            while i < chars.len() && (is_valid_radix_digit(chars[i], lit_radix) || chars[i] == '_')
            {
                if chars[i] != '_' {
                    out.push(chars[i].to_ascii_uppercase());
                }
                i += 1;
            }
            continue;
        }
        if is_valid_radix_digit(ch, radix) {
            let mut digits = String::new();
            let mut j = i;
            loop {
                while j < chars.len() && (is_valid_radix_digit(chars[j], radix) || chars[j] == '_')
                {
                    if chars[j] != '_' {
                        digits.push(chars[j].to_ascii_uppercase());
                    }
                    j += 1;
                }
                let mut k = j;
                while k < chars.len() && chars[k] == ' ' {
                    k += 1;
                }
                if k > j
                    && k < chars.len()
                    && is_valid_radix_digit(chars[k], radix)
                    && !(chars[k] == '0'
                        && k + 1 < chars.len()
                        && matches!(chars[k + 1], 'x' | 'X' | 'b' | 'B' | 'o' | 'O'))
                {
                    j = k;
                } else {
                    break;
                }
            }
            out.push_str(radix.prefix());
            out.push_str(&digits);
            i = j;
            continue;
        }
        out.push(ch);
        i += 1;
    }
    out
}
