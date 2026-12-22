use crate::error_i18n::{FfiError, FfiLang, to_ffi_error};
use crate::notebook_ffi::FfiHighlightSpan;
use crate::utf16::span_to_utf16;
use lumina_core::{
    CompiledPlot, SnapKind, compile_plot, eval_f64, find_snap_points, highlight, lexer::lex,
    sample_curve,
};
use std::collections::HashSet;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiSnapKind {
    Root,
    Intersection,
    YIntercept,
    Extremum,
}

impl From<SnapKind> for FfiSnapKind {
    fn from(k: SnapKind) -> Self {
        match k {
            SnapKind::Root => FfiSnapKind::Root,
            SnapKind::Intersection => FfiSnapKind::Intersection,
            SnapKind::YIntercept => FfiSnapKind::YIntercept,
            SnapKind::Extremum => FfiSnapKind::Extremum,
        }
    }
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiSnapPoint {
    pub kind: FfiSnapKind,
    pub x: f64,
    pub y: f64,
    pub curve_a: u32,
    pub curve_b: Option<u32>,
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiPlotParam {
    pub name: String,
    pub value: f64,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiPlotCurveInput {
    pub id: u32,
    pub expr: String,
    pub visible: bool,
    pub color_idx: u32,
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiCurveSegment {
    pub coords: Vec<f64>,
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiSampledCurve {
    pub id: u32,
    pub color_idx: u32,
    pub expr: String,
    pub segments: Vec<FfiCurveSegment>,
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiPlotViewportData {
    pub curves: Vec<FfiSampledCurve>,
    pub snaps: Vec<FfiSnapPoint>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiPlotInspect {
    pub valid: bool,
    pub indep_var: String,
    pub params: Vec<String>,
    pub highlights: Vec<FfiHighlightSpan>,
    pub error: Option<FfiError>,
}

#[uniffi::export]
pub fn inspect_plot_expr(expr: String, lang: FfiLang) -> FfiPlotInspect {
    let tokens = lex(&expr);
    let empty = HashSet::new();
    let spans = highlight::classify(&tokens, &empty, true);
    let highlights = spans
        .into_iter()
        .map(|sp| {
            let (s, e) = span_to_utf16(&expr, &sp.range);
            FfiHighlightSpan {
                start_utf16: s,
                end_utf16: e,
                kind: sp.kind.into(),
            }
        })
        .collect();

    match compile_plot(&expr) {
        Ok(compiled) => FfiPlotInspect {
            valid: true,
            indep_var: compiled.indep.to_string(),
            params: compiled.params.iter().map(|p| p.to_string()).collect(),
            highlights,
            error: None,
        },
        Err(err) => FfiPlotInspect {
            valid: false,
            indep_var: "x".to_owned(),
            params: Vec::new(),
            highlights,
            error: Some(to_ffi_error(&expr, &err, lang)),
        },
    }
}

#[allow(clippy::too_many_arguments)]
#[uniffi::export]
pub fn sample_plot_viewport(
    curves: Vec<FfiPlotCurveInput>,
    params: Vec<FfiPlotParam>,
    x_min: f64,
    x_max: f64,
    y_min: f64,
    y_max: f64,
    samples: u32,
    snap_steps: u32,
    compute_snaps: bool,
) -> FfiPlotViewportData {
    let param_pairs: Vec<(Box<str>, f64)> = params
        .into_iter()
        .map(|p| (Box::from(p.name), p.value))
        .collect();
    let y_span = (y_max - y_min).abs().max(1.0);
    let sample_count = (samples as usize).clamp(64, 2048);

    let mut compiled_list: Vec<(usize, FfiPlotCurveInput, CompiledPlot)> = Vec::new();
    for (idx, c) in curves.into_iter().enumerate() {
        if !c.visible {
            continue;
        }
        if let Ok(compiled) = compile_plot(&c.expr) {
            compiled_list.push((idx, c, compiled));
        }
    }

    let mut sampled_curves = Vec::with_capacity(compiled_list.len());
    for (_, c, compiled) in &compiled_list {
        let raw_segs = sample_curve(compiled, x_min, x_max, y_span, sample_count, &param_pairs);
        let segments = raw_segs
            .into_iter()
            .map(|seg| {
                let mut coords = Vec::with_capacity(seg.len() * 2);
                for [x, y] in seg {
                    coords.push(x);
                    coords.push(y);
                }
                FfiCurveSegment { coords }
            })
            .collect();
        sampled_curves.push(FfiSampledCurve {
            id: c.id,
            color_idx: c.color_idx,
            expr: c.expr.clone(),
            segments,
        });
    }

    let snaps = if compute_snaps && !compiled_list.is_empty() {
        let refs: Vec<&CompiledPlot> = compiled_list.iter().map(|(_, _, p)| p).collect();
        let steps = (snap_steps as usize).clamp(64, 800);
        find_snap_points(&refs, x_min, x_max, y_min, y_max, steps, &param_pairs)
            .into_iter()
            .map(|sp| {
                let curve_a = compiled_list
                    .get(sp.curve_a)
                    .map_or(sp.curve_a, |(orig, _, _)| *orig) as u32;
                let curve_b = sp
                    .curve_b
                    .and_then(|b| compiled_list.get(b).map(|(orig, _, _)| *orig as u32));
                FfiSnapPoint {
                    kind: sp.kind.into(),
                    x: sp.x,
                    y: sp.y,
                    curve_a,
                    curve_b,
                }
            })
            .collect()
    } else {
        Vec::new()
    };

    FfiPlotViewportData {
        curves: sampled_curves,
        snaps,
    }
}

#[uniffi::export]
pub fn eval_plot_point(expr: String, params: Vec<FfiPlotParam>, x: f64) -> Option<f64> {
    let compiled = compile_plot(&expr).ok()?;
    let pairs: Vec<(Box<str>, f64)> = params
        .into_iter()
        .map(|p| (Box::from(p.name), p.value))
        .collect();
    let y = eval_f64(&compiled.expr, &compiled.indep, x, &pairs);
    y.is_finite().then_some(y)
}
