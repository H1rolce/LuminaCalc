use crate::utf16::error_span_to_utf16;
use lumina_core::{CalcError, ErrorCategory, ErrorKind};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiLang {
    En,
    Ru,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiErrorCategory {
    Syntax,
    Math,
}

impl From<ErrorCategory> for FfiErrorCategory {
    fn from(value: ErrorCategory) -> Self {
        match value {
            ErrorCategory::Syntax => FfiErrorCategory::Syntax,
            ErrorCategory::Math => FfiErrorCategory::Math,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiError {
    pub message: String,
    pub category: FfiErrorCategory,
    pub start_utf16: u32,
    pub end_utf16: u32,
}

pub fn format_error(lang: FfiLang, kind: &ErrorKind) -> String {
    match lang {
        FfiLang::En => kind.to_string(),
        FfiLang::Ru => match kind {
            ErrorKind::UnexpectedChar => "Недопустимый символ".into(),
            ErrorKind::UnexpectedEnd => "Неожиданный конец выражения".into(),
            ErrorKind::UnexpectedToken => "Неожиданный токен".into(),
            ErrorKind::UnclosedParen => "Не закрыта скобка".into(),
            ErrorKind::InvalidNumber => "Некорректное число".into(),
            ErrorKind::UnknownIdent(s) => format!("Неизвестный идентификатор «{s}»"),
            ErrorKind::UnknownFunction(s) => format!("Неизвестная функция «{s}»"),
            ErrorKind::Arity {
                name,
                expected,
                got,
            } => {
                format!("Функция «{name}» ожидает {expected} арг., получено {got}")
            }
            ErrorKind::DivisionByZero => "Деление на ноль".into(),
            ErrorKind::Overflow => "Числовое переполнение".into(),
            ErrorKind::Domain => "Выход за область определения".into(),
            ErrorKind::DimensionMismatch(a, b) => format!("Несовместимые единицы: {a} и {b}"),
            ErrorKind::ExpectedDimensionless => "Требуется безразмерное значение".into(),
            ErrorKind::ExpectedInteger => "Требуется целое число".into(),
            ErrorKind::BadLineRef(n) => format!("Строка #{n} не содержит значения"),
            ErrorKind::NoPrevious => "Нет предыдущего результата".into(),
            ErrorKind::BadAssignment(s) => format!("Нельзя переопределить «{s}»"),
            ErrorKind::BadConversionTarget => "Некорректная целевая единица".into(),
        },
    }
}

pub fn to_ffi_error(src: &str, err: &CalcError, lang: FfiLang) -> FfiError {
    let (start_utf16, end_utf16) = error_span_to_utf16(src, &err.span);
    FfiError {
        message: format_error(lang, &err.kind),
        category: err.kind.category().into(),
        start_utf16,
        end_utf16,
    }
}
