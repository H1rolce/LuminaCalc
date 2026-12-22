use crate::error_i18n::{FfiError, FfiLang, to_ffi_error};
use crate::utf16::{byte_to_utf16, span_to_utf16};
use lumina_core::{FormatOptions, HighlightKind, LineOutput, Notebook};
use std::sync::Mutex;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiHighlightKind {
    Number,
    Variable,
    AssignTarget,
    Constant,
    Function,
    Unit,
    Keyword,
    Operator,
    Punct,
    LineRef,
    Comment,
    Error,
}

impl From<HighlightKind> for FfiHighlightKind {
    fn from(k: HighlightKind) -> Self {
        match k {
            HighlightKind::Number => FfiHighlightKind::Number,
            HighlightKind::Variable => FfiHighlightKind::Variable,
            HighlightKind::AssignTarget => FfiHighlightKind::AssignTarget,
            HighlightKind::Constant => FfiHighlightKind::Constant,
            HighlightKind::Function => FfiHighlightKind::Function,
            HighlightKind::Unit => FfiHighlightKind::Unit,
            HighlightKind::Keyword => FfiHighlightKind::Keyword,
            HighlightKind::Operator => FfiHighlightKind::Operator,
            HighlightKind::Punct => FfiHighlightKind::Punct,
            HighlightKind::LineRef => FfiHighlightKind::LineRef,
            HighlightKind::Comment => FfiHighlightKind::Comment,
            HighlightKind::Error => FfiHighlightKind::Error,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiHighlightSpan {
    pub start_utf16: u32,
    pub end_utf16: u32,
    pub kind: FfiHighlightKind,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum FfiLineOutput {
    Empty,
    Value {
        formatted: String,
        plain: String,
        number_only: String,
    },
    Error {
        err: FfiError,
    },
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiNotebookLine {
    pub line_number: u32,
    pub source: String,
    pub is_heading: bool,
    pub assigned_var: Option<String>,
    pub doc_start_utf16: u32,
    pub highlights: Vec<FfiHighlightSpan>,
    pub output: FfiLineOutput,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiVariableChip {
    pub name: String,
    pub value_preview: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiNotebookSnapshot {
    pub version: u64,
    pub lines: Vec<FfiNotebookLine>,
    pub doc_highlights: Vec<FfiHighlightSpan>,
    pub variables: Vec<FfiVariableChip>,
}

#[derive(uniffi::Object)]
pub struct NotebookSession {
    inner: Mutex<Notebook>,
}

#[uniffi::export]
impl NotebookSession {
    #[uniffi::constructor]
    pub fn new() -> Self {
        Self {
            inner: Mutex::new(Notebook::new()),
        }
    }

    pub fn evaluate(&self, text: String, precision: u32, lang: FfiLang) -> FfiNotebookSnapshot {
        let mut nb = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        nb.sync(&text);

        let prec = precision.clamp(1, 15);
        let opts = FormatOptions {
            precision: prec,
            grouping: Some(' '),
        };
        let opts_plain = FormatOptions {
            precision: prec,
            grouping: None,
        };

        let full_text = nb.text();
        let mut lines = Vec::with_capacity(nb.lines().len());
        let mut doc_highlights = Vec::new();

        for (idx, line) in nb.lines().iter().enumerate() {
            let doc_start_u16 = byte_to_utf16(full_text, line.byte_start);

            let mut line_hls = Vec::with_capacity(line.highlights.len());
            for sp in &line.highlights {
                let (s_u16, e_u16) = span_to_utf16(&line.source, &sp.range);
                let kind: FfiHighlightKind = sp.kind.into();
                line_hls.push(FfiHighlightSpan {
                    start_utf16: s_u16,
                    end_utf16: e_u16,
                    kind,
                });
                doc_highlights.push(FfiHighlightSpan {
                    start_utf16: doc_start_u16 + s_u16,
                    end_utf16: doc_start_u16 + e_u16,
                    kind,
                });
            }

            let output = match &line.output {
                LineOutput::Empty => FfiLineOutput::Empty,
                LineOutput::Value(v) => {
                    let formatted = v.display(&opts);
                    let plain = v.plain(prec);
                    let number_only =
                        lumina_core::value::format_decimal(v.display_magnitude(), &opts_plain);
                    FfiLineOutput::Value {
                        formatted,
                        plain,
                        number_only,
                    }
                }
                LineOutput::Error(err) => {
                    let ffi_err = to_ffi_error(&line.source, err, lang);
                    FfiLineOutput::Error { err: ffi_err }
                }
            };

            lines.push(FfiNotebookLine {
                line_number: (idx + 1) as u32,
                source: line.source.clone(),
                is_heading: line.is_heading,
                assigned_var: line.assigned_var.as_ref().map(|v| v.to_string()),
                doc_start_utf16: doc_start_u16,
                highlights: line_hls,
                output,
            });
        }

        let mut variables: Vec<FfiVariableChip> = nb
            .env()
            .vars
            .iter()
            .map(|(k, v)| FfiVariableChip {
                name: k.to_string(),
                value_preview: v.plain(4),
            })
            .collect();
        variables.sort_by(|a, b| a.name.cmp(&b.name));

        FfiNotebookSnapshot {
            version: nb.version(),
            lines,
            doc_highlights,
            variables,
        }
    }
}

impl Default for NotebookSession {
    fn default() -> Self {
        Self::new()
    }
}
