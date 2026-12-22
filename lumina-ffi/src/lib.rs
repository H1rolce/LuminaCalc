pub mod error_i18n;
pub mod math_ast;
pub mod notebook_ffi;
pub mod plot_ffi;
pub mod prog_ffi;
pub mod sci_ffi;
pub mod utf16;

use crate::error_i18n::{FfiError, FfiLang, to_ffi_error};
use crate::notebook_ffi::FfiHighlightSpan;
use crate::sci_ffi::FfiAngleUnit;
use crate::utf16::span_to_utf16;
use lumina_core::{Env, FormatOptions, eval_str, highlight, lexer::lex};
use std::collections::HashSet;

uniffi::setup_scaffolding!();

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiQuickEval {
    pub formatted: Option<String>,
    pub plain: Option<String>,
    pub error: Option<FfiError>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiUnitConversion {
    pub query: String,
    pub shown: Option<String>,
    pub plain: Option<String>,
    pub error: Option<FfiError>,
}

#[uniffi::export]
pub fn eval_quick(
    expr: String,
    angle_unit: FfiAngleUnit,
    precision: u32,
    lang: FfiLang,
) -> FfiQuickEval {
    let prec = precision.clamp(1, 15);
    let env = Env {
        angle_unit: angle_unit.into(),
        ..Env::default()
    };
    match eval_str(&expr, &env) {
        Ok(val) => {
            let formatted = val.display(&FormatOptions {
                precision: prec,
                grouping: Some(' '),
            });
            let plain = val.plain(prec);
            FfiQuickEval {
                formatted: Some(formatted),
                plain: Some(plain),
                error: None,
            }
        }
        Err(err) => FfiQuickEval {
            formatted: None,
            plain: None,
            error: Some(to_ffi_error(&expr, &err, lang)),
        },
    }
}

#[uniffi::export]
pub fn convert_units(
    value_text: String,
    from_unit: String,
    to_unit: String,
    precision: u32,
    lang: FfiLang,
) -> FfiUnitConversion {
    let trimmed = value_text.trim();
    if trimmed.is_empty() {
        return FfiUnitConversion {
            query: String::new(),
            shown: None,
            plain: None,
            error: None,
        };
    }
    let prec = precision.clamp(1, 15);
    let query = format!("{trimmed} {from_unit} in {to_unit}");
    match eval_str(&query, &Env::default()) {
        Ok(val) => {
            let shown = val.display(&FormatOptions {
                precision: prec,
                grouping: Some(' '),
            });
            let plain = val.plain(prec);
            FfiUnitConversion {
                query,
                shown: Some(shown),
                plain: Some(plain),
                error: None,
            }
        }
        Err(err) => FfiUnitConversion {
            query: query.clone(),
            shown: None,
            plain: None,
            error: Some(to_ffi_error(&query, &err, lang)),
        },
    }
}

#[uniffi::export]
pub fn highlight_expression(expr: String, plot_mode: bool) -> Vec<FfiHighlightSpan> {
    let tokens = lex(&expr);
    let empty = HashSet::new();
    highlight::classify(&tokens, &empty, plot_mode)
        .into_iter()
        .map(|sp| {
            let (s, e) = span_to_utf16(&expr, &sp.range);
            FfiHighlightSpan {
                start_utf16: s,
                end_utf16: e,
                kind: sp.kind.into(),
            }
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::math_ast::FfiMathNodeKind;
    use crate::notebook_ffi::{FfiLineOutput, NotebookSession};
    use crate::plot_ffi::{
        FfiPlotCurveInput, FfiPlotParam, FfiSnapKind, inspect_plot_expr, sample_plot_viewport,
    };
    use crate::prog_ffi::{FfiBitOp, FfiBitWidth, FfiRadix, ProgrammerSession};
    use crate::sci_ffi::{FfiAfterCommit, FfiSciEval, ScientificSession};

    #[test]
    fn exact_decimal_and_trig_parity() {
        let r = eval_quick("0.1 + 0.2".into(), FfiAngleUnit::Deg, 10, FfiLang::En);
        assert_eq!(r.plain.as_deref(), Some("0.3"));
        assert!(r.error.is_none());

        let trig = eval_quick(
            "sin(30) + cos(60)".into(),
            FfiAngleUnit::Deg,
            10,
            FfiLang::Ru,
        );
        assert_eq!(trig.plain.as_deref(), Some("1"));
    }

    #[test]
    fn utf16_spans_handle_cyrillic_and_math_unicode() {
        let src = "v = 120 км/ч в м/с";
        let spans = highlight_expression(src.into(), false);
        let u16_len = src.encode_utf16().count() as u32;
        assert!(!spans.is_empty());
        for sp in &spans {
            assert!(sp.start_utf16 <= sp.end_utf16);
            assert!(sp.end_utf16 <= u16_len);
        }
        let km_span = spans.iter().find(|s| {
            let sub: String = src
                .encode_utf16()
                .skip(s.start_utf16 as usize)
                .take((s.end_utf16 - s.start_utf16) as usize)
                .collect::<Vec<_>>()
                .into_iter()
                .map(|u| char::from_u32(u as u32).unwrap_or('?'))
                .collect();
            sub == "км"
        });
        assert!(km_span.is_some(), "expected UTF-16 span for 'км'");
    }

    #[test]
    fn notebook_reactive_refs_and_errors() {
        let nb = NotebookSession::new();
        let doc = "# Physics\ndist = 420 km\nspeed = 120 km/h\nspeed in m/s\n#4 * 3.6\n1 / 0";
        let snap = nb.evaluate(doc.into(), 4, FfiLang::Ru);
        assert_eq!(snap.lines.len(), 6);
        assert!(snap.lines[0].is_heading);
        assert!(matches!(
            &snap.lines[3].output,
            FfiLineOutput::Value { plain, .. } if plain == "33.3333 m/s"
        ));
        assert!(matches!(
            &snap.lines[5].output,
            FfiLineOutput::Error { err } if err.message == "Деление на ноль"
        ));
        assert_eq!(snap.variables.len(), 2);
    }

    #[test]
    fn scientific_fractions_sd_and_smart_backspace() {
        let sci = ScientificSession::new();
        sci.insert_token("2".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.insert_fraction(false, 8, FfiLang::En);
        sci.insert_token("3".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.move_right(8, FfiLang::En);
        sci.insert_token(" + ".into(), FfiAfterCommit::ChainAns, 8, FfiLang::En);
        sci.insert_token("1".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.insert_fraction(false, 8, FfiLang::En);
        sci.insert_token("6".into(), FfiAfterCommit::Replace, 8, FfiLang::En);

        let committed = sci.evaluate_commit(8, FfiLang::En);
        assert!(!committed.is_error);
        assert!(committed.history_changed);
        assert!(
            committed
                .snapshot
                .math_ast
                .nodes
                .iter()
                .any(|n| n.kind == FfiMathNodeKind::Frac)
        );
        match &committed.snapshot.eval {
            FfiSciEval::Value {
                main_text,
                fraction,
                ..
            } => {
                assert_eq!(main_text, "5/6");
                let f = fraction.as_ref().expect("stacked fraction");
                assert_eq!((f.num, f.den), (5, 6));
            }
            other => panic!("expected Value, got {other:?}"),
        }

        let dec_snap = sci.toggle_sd(false, 8, FfiLang::En);
        match &dec_snap.eval {
            FfiSciEval::Value {
                main_text,
                fraction,
                ..
            } => {
                assert_eq!(main_text, "0.83333333");
                assert!(fraction.is_none());
            }
            other => panic!("expected Decimal Value, got {other:?}"),
        }
    }

    #[test]
    fn mixed_fractions_positive_negative_and_precedence() {
        let sci = ScientificSession::new();
        // 2 3/5 == 2.6
        sci.insert_token("2".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.insert_fraction(true, 8, FfiLang::En);
        sci.insert_token("3".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.jump_down(8, FfiLang::En);
        let snap = sci.insert_token("5".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        assert_eq!(snap.expr, "((2) + (3)/(5))");
        assert!(
            snap.math_ast
                .nodes
                .iter()
                .any(|n| n.kind == FfiMathNodeKind::MixedFrac)
        );
        assert!(matches!(&snap.eval, FfiSciEval::Value { plain_text, .. } if plain_text == "2.6"));

        // 2 3/5 * 2 == 5.2
        sci.jump_down(8, FfiLang::En);
        let mul = sci.insert_token(" * 2".into(), FfiAfterCommit::ChainAns, 8, FfiLang::En);
        assert_eq!(mul.expr, "((2) + (3)/(5)) * 2");
        assert!(matches!(&mul.eval, FfiSciEval::Value { plain_text, .. } if plain_text == "5.2"));

        // -2 3/5 == -2.6 (minus before digits)
        sci.clear_all(8, FfiLang::En);
        sci.insert_token("-".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.insert_token("2".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.insert_fraction(true, 8, FfiLang::En);
        sci.insert_token("3".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.jump_down(8, FfiLang::En);
        let neg1 = sci.insert_token("5".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        assert_eq!(neg1.expr, "-((2) + (3)/(5))");
        assert!(matches!(&neg1.eval, FfiSciEval::Value { plain_text, .. } if plain_text == "-2.6"));

        // -2 3/5 == -2.6 (a b/c first, then unary minus inside whole slot)
        sci.clear_all(8, FfiLang::En);
        sci.insert_fraction(true, 8, FfiLang::En);
        sci.insert_token("-".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.insert_token("2".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.move_right(8, FfiLang::En);
        sci.insert_token("3".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.move_right(8, FfiLang::En);
        let neg2 = sci.insert_token("5".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        assert_eq!(neg2.expr, "-((2) + (3)/(5))");
        assert!(matches!(&neg2.eval, FfiSciEval::Value { plain_text, .. } if plain_text == "-2.6"));

        // Typing digit before standalone fraction (3)/(5) upgrades to ((2) + (3)/(5)) == 2.6
        sci.clear_all(8, FfiLang::En);
        sci.insert_fraction(false, 8, FfiLang::En);
        sci.insert_token("3".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.jump_down(8, FfiLang::En);
        sci.insert_token("5".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        sci.set_cursor_byte(0, 8, FfiLang::En);
        let upgraded = sci.insert_token("2".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        assert_eq!(upgraded.expr, "((2) + (3)/(5))");
        assert!(
            matches!(&upgraded.eval, FfiSciEval::Value { plain_text, .. } if plain_text == "2.6")
        );
    }

    #[test]
    fn plotter_params_asymptote_and_snaps() {
        let info = inspect_plot_expr("y = a * sin(b * x)".into(), FfiLang::En);
        assert!(info.valid);
        assert_eq!(info.params, vec!["a", "b"]);

        let vp = sample_plot_viewport(
            vec![
                FfiPlotCurveInput {
                    id: 1,
                    expr: "y = x^2 - 4".into(),
                    visible: true,
                    color_idx: 0,
                },
                FfiPlotCurveInput {
                    id: 2,
                    expr: "y = x - 2".into(),
                    visible: true,
                    color_idx: 1,
                },
            ],
            vec![FfiPlotParam {
                name: "a".into(),
                value: 1.0,
            }],
            -5.0,
            5.0,
            -6.0,
            10.0,
            400,
            300,
            true,
        );
        assert_eq!(vp.curves.len(), 2);
        assert!(
            vp.snaps
                .iter()
                .any(|s| s.kind == FfiSnapKind::Root && (s.x - 2.0).abs() < 1e-3)
        );
        assert!(vp.snaps.iter().any(|s| s.kind == FfiSnapKind::Intersection));
    }

    #[test]
    fn programmer_bits_xor_and_si_converter() {
        let prog = ProgrammerSession::new(0, FfiBitWidth::Bits64, false);
        let r1 = prog.set_bit(0, true);
        assert!(r1.changed);
        assert_eq!(r1.snapshot.raw_bits, 1);
        let r2 = prog.set_bit(0, true);
        assert!(!r2.changed);

        let expr_res = prog.apply_expression("0xFF ^ 0x0F".into(), FfiLang::En);
        assert!(expr_res.error.is_none());
        assert_eq!(expr_res.snapshot.raw_bits, 0xF0);

        let shift_res = prog.apply_unary(FfiBitOp::Shl1);
        assert_eq!(shift_res.raw_bits, 0x1E0);

        let parse_res = prog.set_radix_text("CAFE".into(), FfiRadix::Hex);
        assert!(parse_res.accepted);
        assert_eq!(parse_res.snapshot.raw_bits, 0xCAFE);

        let conv = convert_units("22".into(), "°C".into(), "°F".into(), 6, FfiLang::En);
        assert_eq!(conv.plain.as_deref(), Some("71.6°F"));
        let data = convert_units("1".into(), "GiB".into(), "MB".into(), 6, FfiLang::En);
        assert_eq!(data.plain.as_deref(), Some("1073.741824 MB"));
    }

    #[test]
    fn scientific_constants_sci_num_ast_precedence_and_editing() {
        let sci = ScientificSession::new();
        let const_tokens = [
            "pi",
            "e",
            "tau",
            "phi",
            "9.80665",
            "299792458",
            "6.6743e-11",
            "6.62607015e-34",
            "6.02214076e23",
            "1.380649e-23",
            "8.314462618",
            "1.602176634e-19",
        ];
        for tok in const_tokens {
            sci.clear_all(8, FfiLang::Ru);
            let snap = sci.insert_token(tok.into(), FfiAfterCommit::Replace, 8, FfiLang::Ru);
            assert_eq!(snap.expr, tok);
            assert!(
                matches!(snap.eval, FfiSciEval::Value { ref main_text, .. } if !main_text.is_empty()),
                "CONST '{tok}' failed: {:?}",
                snap.eval
            );
            if tok.contains('e') && tok != "e" {
                let sci_node = snap
                    .math_ast
                    .nodes
                    .iter()
                    .find(|n| n.kind == FfiMathNodeKind::SciNum)
                    .unwrap_or_else(|| panic!("expected SciNum AST node for {tok}"));
                assert_eq!(sci_node.children.len(), 2);
            }
        }

        // Precedence and compound formulas
        for expr in [
            "1 / 1.380649e-23",
            "1.380649e-23^2",
            "-1.380649e-23",
            "1.380649e-23 * 300",
            "6.62607015e-34 * 299792458 / 500e-9",
            "e",
            "e - 1",
            "e + 2",
            "e^2",
            "2e",
        ] {
            sci.clear_all(8, FfiLang::En);
            let snap = sci.insert_token(expr.into(), FfiAfterCommit::Replace, 8, FfiLang::En);
            assert!(
                matches!(snap.eval, FfiSciEval::Value { .. }),
                "expr '{expr}' failed: {:?}",
                snap.eval
            );
        }

        // Euler's e must NOT become SciNum
        sci.clear_all(8, FfiLang::En);
        let e_snap = sci.insert_token("2e - 1".into(), FfiAfterCommit::Replace, 8, FfiLang::En);
        assert!(
            !e_snap
                .math_ast
                .nodes
                .iter()
                .any(|n| n.kind == FfiMathNodeKind::SciNum)
        );

        // Fraction after k wraps entire literal
        sci.clear_all(8, FfiLang::En);
        sci.insert_token(
            "1.380649e-23".into(),
            FfiAfterCommit::Replace,
            8,
            FfiLang::En,
        );
        let frac = sci.insert_fraction(false, 8, FfiLang::En);
        assert_eq!(frac.expr, "(1.380649e-23)/()");

        // Cursor walk and char-by-char deletion
        sci.clear_all(8, FfiLang::En);
        sci.insert_token(
            "1.380649e-23".into(),
            FfiAfterCommit::Replace,
            8,
            FfiLang::En,
        );
        for pos in 0u32..=12u32 {
            let s = sci.set_cursor_byte(pos, 8, FfiLang::En);
            assert_eq!(s.cursor_byte, pos);
        }
        let s1 = sci.backspace(8, FfiLang::En);
        assert_eq!(s1.expr, "1.380649e-2");
        assert!(matches!(s1.eval, FfiSciEval::Value { .. }));
        sci.set_cursor_byte(10, 8, FfiLang::En);
        let s2 = sci.backspace(8, FfiLang::En);
        assert_eq!(s2.expr, "1.380649e2");
        assert!(matches!(s2.eval, FfiSciEval::Value { .. }));
        sci.set_cursor_byte(9, 8, FfiLang::En);
        let s3 = sci.backspace(8, FfiLang::En);
        assert_eq!(s3.expr, "1.3806492");
        assert!(matches!(s3.eval, FfiSciEval::Value { .. }));
        let cleared = sci.clear_all(8, FfiLang::En);
        assert!(cleared.expr.is_empty());
    }
}
