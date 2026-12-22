use crate::error::{CalcError, CalcResult, ErrorKind, Span};
use crate::parser::{BinOp, Expr, ExprKind, PostOp, Target, UnOp};
use crate::units::{self, Dim};
use crate::value::{Notation, Radix, UnitHint, Value};
use rust_decimal::MathematicalOps;
use rust_decimal::prelude::*;
use std::collections::HashMap;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum AngleUnit {
    #[default]
    Rad,
    Deg,
    Grad,
}

impl AngleUnit {
    #[inline]
    pub fn to_rad(self, x: f64) -> f64 {
        match self {
            AngleUnit::Rad => x,
            AngleUnit::Deg => x.to_radians(),
            AngleUnit::Grad => x * (std::f64::consts::PI / 200.0),
        }
    }

    #[inline]
    pub fn from_rad(self, x: f64) -> f64 {
        match self {
            AngleUnit::Rad => x,
            AngleUnit::Deg => x.to_degrees(),
            AngleUnit::Grad => x * (200.0 / std::f64::consts::PI),
        }
    }

    #[inline]
    pub fn next(self) -> Self {
        match self {
            AngleUnit::Deg => AngleUnit::Rad,
            AngleUnit::Rad => AngleUnit::Grad,
            AngleUnit::Grad => AngleUnit::Deg,
        }
    }

    #[inline]
    pub fn label(self) -> &'static str {
        match self {
            AngleUnit::Rad => "RAD",
            AngleUnit::Deg => "DEG",
            AngleUnit::Grad => "GRAD",
        }
    }

    #[inline]
    pub const fn from_code(code: u8) -> Self {
        match code {
            1 => AngleUnit::Rad,
            2 => AngleUnit::Grad,
            _ => AngleUnit::Deg,
        }
    }

    #[inline]
    pub const fn to_code(self) -> u8 {
        match self {
            AngleUnit::Deg => 0,
            AngleUnit::Rad => 1,
            AngleUnit::Grad => 2,
        }
    }
}

#[derive(Debug, Default, Clone)]
pub struct Env {
    pub vars: HashMap<Box<str>, Value>,
    pub lines: Vec<Option<Value>>,
    pub block: Vec<Value>,
    pub prev: Option<Value>,
    pub angle_unit: AngleUnit,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Special {
    Prev,
    Sum,
    Avg,
}

pub fn special(name: &str) -> Option<Special> {
    match name {
        "ans" | "Ans" | "ANS" | "prev" | "отв" | "пред" => Some(Special::Prev),
        "sum" | "total" | "сумма" | "итого" => Some(Special::Sum),
        "avg" | "average" | "среднее" => Some(Special::Avg),
        _ => None,
    }
}

pub fn constant(name: &str) -> Option<Decimal> {
    match name {
        "pi" | "π" | "пи" => Some(Decimal::PI),
        "e" => Some(Decimal::E),
        "tau" | "τ" => Some(Decimal::TWO_PI),
        "phi" | "φ" => Decimal::from_str("1.6180339887498948482045868344").ok(),
        _ => None,
    }
}

pub fn function(name: &str) -> Option<&'static str> {
    Some(match name {
        "sqrt" | "корень" => "sqrt",
        "cbrt" => "cbrt",
        "abs" | "абс" | "модуль" => "abs",
        "round" | "округл" => "round",
        "floor" | "пол" => "floor",
        "ceil" | "потолок" => "ceil",
        "trunc" => "trunc",
        "sign" | "sgn" | "знак" => "sign",
        "min" | "мин" => "min",
        "max" | "макс" => "max",
        "sin" | "син" => "sin",
        "cos" | "кос" => "cos",
        "tan" | "tg" | "тан" | "тг" => "tan",
        "cot" | "ctg" | "ктг" => "cot",
        "asin" | "arcsin" => "asin",
        "acos" | "arccos" => "acos",
        "atan" | "arctan" | "arctg" => "atan",
        "atan2" => "atan2",
        "sinh" | "sh" => "sinh",
        "cosh" | "ch" => "cosh",
        "tanh" | "th" => "tanh",
        "asinh" | "arsinh" => "asinh",
        "acosh" | "arcosh" => "acosh",
        "atanh" | "artanh" => "atanh",
        "ln" => "ln",
        "log" | "lg" | "лог" => "log",
        "log2" => "log2",
        "log10" => "log10",
        "exp" | "эксп" => "exp",
        "gcd" | "нод" => "gcd",
        "lcm" | "нок" => "lcm",
        "npr" | "nPr" => "npr",
        "ncr" | "nCr" => "ncr",
        "hypot" => "hypot",
        _ => return None,
    })
}

#[inline]
fn err<T>(kind: ErrorKind, span: &Span) -> CalcResult<T> {
    Err(CalcError::new(kind, span.clone()))
}

fn mismatch(a: &Value, b: &Value, span: &Span) -> CalcError {
    let label = |v: &Value| {
        v.unit_label()
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "1".to_owned())
    };
    CalcError::new(
        ErrorKind::DimensionMismatch(label(a), label(b)),
        span.clone(),
    )
}

#[inline]
fn normalize_zero(d: Decimal) -> Decimal {
    if d.is_zero() { Decimal::ZERO } else { d }
}

fn from_f64(x: f64, span: &Span) -> CalcResult<Decimal> {
    if x.is_nan() {
        return err(ErrorKind::Domain, span);
    }
    if x.is_infinite() {
        return err(ErrorKind::Overflow, span);
    }
    if x == 0.0 {
        return Ok(Decimal::ZERO);
    }
    let d =
        Decimal::from_f64(x).ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
    Ok(normalize_zero(d.round_sf(15).unwrap_or(d).normalize()))
}

fn trig_from_f64(x: f64, span: &Span) -> CalcResult<Decimal> {
    if x.is_finite() && x.abs() < 1e-14 {
        return Ok(Decimal::ZERO);
    }
    from_f64(x, span)
}

fn value_from_f64(
    x: f64,
    dim: Dim,
    unit: Option<Box<UnitHint>>,
    notation: Notation,
    span: &Span,
) -> CalcResult<Value> {
    if x.is_nan() {
        return err(ErrorKind::Domain, span);
    }
    if !x.is_finite() {
        return err(ErrorKind::Overflow, span);
    }
    if x == 0.0 {
        return Ok(Value {
            si: Decimal::ZERO,
            approx_f64: None,
            dim,
            unit,
            notation,
            bare_unit: false,
        });
    }
    Ok(Value {
        si: Decimal::from_f64(x).unwrap_or(Decimal::ZERO),
        approx_f64: Some(x),
        dim,
        unit,
        notation,
        bare_unit: false,
    })
}

fn eval_trig(canon: &str, v: &Value, angle_unit: AngleUnit, span: &Span) -> CalcResult<Decimal> {
    if v.is_approx() {
        let rad = if v.unit.is_none() {
            angle_unit.to_rad(v.to_f64())
        } else {
            v.to_f64()
        };
        return eval_trig_rad(canon, rad, span);
    }
    if v.unit.is_none() {
        match angle_unit {
            AngleUnit::Deg => {
                let c360 = Decimal::from(360);
                let Some(mut deg) = v.si.checked_rem(c360) else {
                    let deg_f = to_f64(v.si).rem_euclid(360.0);
                    return eval_trig_rad(canon, deg_f.to_radians(), span);
                };
                if deg.is_sign_negative() {
                    let Some(pos) = deg.checked_add(c360) else {
                        let deg_f = to_f64(v.si).rem_euclid(360.0);
                        return eval_trig_rad(canon, deg_f.to_radians(), span);
                    };
                    deg = pos;
                }
                if deg.fract().is_zero()
                    && let Some(d_int) = deg.to_i32()
                {
                    match (canon, d_int) {
                        ("tan", 90 | 270) | ("cot", 0 | 180) => {
                            return err(ErrorKind::Domain, span);
                        }
                        ("sin", 0 | 180)
                        | ("cos", 90 | 270)
                        | ("tan", 0 | 180)
                        | ("cot", 90 | 270) => {
                            return Ok(Decimal::ZERO);
                        }
                        ("sin", 90) | ("cos", 0) | ("tan", 45 | 225) | ("cot", 45 | 225) => {
                            return Ok(Decimal::ONE);
                        }
                        ("sin", 270) | ("cos", 180) | ("tan", 135 | 315) | ("cot", 135 | 315) => {
                            return Ok(-Decimal::ONE);
                        }
                        ("sin", 30 | 150) | ("cos", 60 | 300) => {
                            return Ok(Decimal::new(5, 1));
                        }
                        ("sin", 210 | 330) | ("cos", 120 | 240) => {
                            return Ok(Decimal::new(-5, 1));
                        }
                        _ => {}
                    }
                }
                let rad = to_f64(deg).to_radians();
                return eval_trig_rad(canon, rad, span);
            }
            AngleUnit::Grad => {
                let c400 = Decimal::from(400);
                let Some(mut grad) = v.si.checked_rem(c400) else {
                    let grad_f = to_f64(v.si).rem_euclid(400.0);
                    return eval_trig_rad(canon, grad_f * (std::f64::consts::PI / 200.0), span);
                };
                if grad.is_sign_negative() {
                    let Some(pos) = grad.checked_add(c400) else {
                        let grad_f = to_f64(v.si).rem_euclid(400.0);
                        return eval_trig_rad(canon, grad_f * (std::f64::consts::PI / 200.0), span);
                    };
                    grad = pos;
                }
                if grad.fract().is_zero()
                    && let Some(g_int) = grad.to_i32()
                {
                    match (canon, g_int) {
                        ("tan", 100 | 300) | ("cot", 0 | 200) => {
                            return err(ErrorKind::Domain, span);
                        }
                        ("sin", 0 | 200)
                        | ("cos", 100 | 300)
                        | ("tan", 0 | 200)
                        | ("cot", 100 | 300) => {
                            return Ok(Decimal::ZERO);
                        }
                        ("sin", 100) | ("cos", 0) | ("tan", 50 | 250) | ("cot", 50 | 250) => {
                            return Ok(Decimal::ONE);
                        }
                        ("sin", 300) | ("cos", 200) | ("tan", 150 | 350) | ("cot", 150 | 350) => {
                            return Ok(-Decimal::ONE);
                        }
                        _ => {}
                    }
                }
                let rad = to_f64(grad) * (std::f64::consts::PI / 200.0);
                return eval_trig_rad(canon, rad, span);
            }
            AngleUnit::Rad => {}
        }
    }
    eval_trig_rad(canon, to_f64(v.si), span)
}

fn eval_trig_rad(canon: &str, rad: f64, span: &Span) -> CalcResult<Decimal> {
    if !rad.is_finite() {
        return err(ErrorKind::Domain, span);
    }
    let out = match canon {
        "sin" => rad.sin(),
        "cos" => rad.cos(),
        "tan" => {
            if rad.cos().abs() < 1e-14 {
                return err(ErrorKind::Domain, span);
            }
            rad.tan()
        }
        _ => {
            let s = rad.sin();
            if s.abs() < 1e-14 {
                return err(ErrorKind::Domain, span);
            }
            rad.cos() / s
        }
    };
    trig_from_f64(out, span)
}

fn to_f64(d: Decimal) -> f64 {
    d.to_f64().unwrap_or(f64::NAN)
}

fn to_int(v: &Value, span: &Span) -> CalcResult<i128> {
    if !v.is_dimensionless() {
        return err(ErrorKind::ExpectedDimensionless, span);
    }
    if let Some(f) = v.approx_f64 {
        if !f.is_finite() || f.fract() != 0.0 {
            return err(ErrorKind::ExpectedInteger, span);
        }
        if f.abs() >= (i128::MAX as f64) {
            return err(ErrorKind::Overflow, span);
        }
        return Ok(f as i128);
    }
    if !v.si.fract().is_zero() {
        return err(ErrorKind::ExpectedInteger, span);
    }
    v.si.to_i128()
        .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))
}

fn from_int(n: i128, span: &Span) -> CalcResult<Decimal> {
    Decimal::from_i128(n).ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))
}

fn merge_notation(a: Notation, b: Notation) -> Notation {
    if a != Notation::Auto { a } else { b }
}

fn powi_exact(base: Decimal, exp: i64, span: &Span) -> CalcResult<Decimal> {
    let overflow = || CalcError::new(ErrorKind::Overflow, span.clone());
    let mut result = Decimal::ONE;
    let mut b = base;
    let mut e = exp.unsigned_abs();
    while e > 0 {
        if e & 1 == 1 {
            result = result.checked_mul(b).ok_or_else(overflow)?;
        }
        e >>= 1;
        if e > 0 {
            b = b.checked_mul(b).ok_or_else(overflow)?;
        }
    }
    if exp < 0 {
        if result.is_zero() {
            return err(ErrorKind::DivisionByZero, span);
        }
        result = Decimal::ONE.checked_div(result).ok_or_else(overflow)?;
    }
    Ok(result)
}

const MAX_EVAL_DEPTH: usize = 64;

pub fn eval(e: &Expr, env: &Env) -> CalcResult<Value> {
    eval_depth(e, env, 0)
}

fn eval_depth(e: &Expr, env: &Env, depth: usize) -> CalcResult<Value> {
    let span = &e.span;
    if depth >= MAX_EVAL_DEPTH {
        return err(ErrorKind::Overflow, span);
    }
    match &e.kind {
        ExprKind::Number(d, radix) => {
            let mut v = Value::num(*d);
            if *radix != Radix::Dec {
                v.notation = Notation::Radix(*radix);
            }
            Ok(v)
        }
        ExprKind::Float(f) => Ok(Value::num_f64(*f)),
        ExprKind::Ident(name) => ident(name, span, env),
        ExprKind::LineRef(n) => n
            .checked_sub(1)
            .and_then(|i| env.lines.get(i))
            .and_then(|v| v.clone())
            .ok_or_else(|| CalcError::new(ErrorKind::BadLineRef(*n), span.clone())),
        ExprKind::Unary(op, a) => {
            let mut v = eval_depth(a, env, depth + 1)?;
            v.bare_unit = false;
            match op {
                UnOp::Pos => Ok(v),
                UnOp::Neg => {
                    v.negate();
                    Ok(v)
                }
                UnOp::Not => {
                    let n = to_int(&v, &a.span)?;
                    v.si = from_int(!n, span)?;
                    v.approx_f64 = None;
                    Ok(v)
                }
            }
        }
        ExprKind::Postfix(op, a) => {
            let mut v = eval_depth(a, env, depth + 1)?;
            v.bare_unit = false;
            match op {
                PostOp::Percent => {
                    if !v.is_dimensionless() {
                        return err(ErrorKind::ExpectedDimensionless, &a.span);
                    }
                    if v.is_approx() {
                        return value_from_f64(
                            v.to_f64() / 100.0,
                            Dim::NONE,
                            None,
                            v.notation,
                            span,
                        );
                    }
                    let q =
                        v.si.checked_div(Decimal::ONE_HUNDRED)
                            .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
                    v.si = normalize_zero(q);
                    Ok(v)
                }
                PostOp::Factorial => {
                    let n = to_int(&v, &a.span)?;
                    if n < 0 {
                        return err(ErrorKind::Domain, span);
                    }
                    if n > 27 {
                        return err(ErrorKind::Overflow, span);
                    }
                    let mut acc = Decimal::ONE;
                    for k in 2..=n {
                        acc = acc
                            .checked_mul(Decimal::from_i128(k).unwrap_or(Decimal::MAX))
                            .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
                    }
                    v.si = acc;
                    v.approx_f64 = None;
                    Ok(v)
                }
            }
        }
        ExprKind::Binary(op, a, b) => binary(*op, a, b, span, env, depth + 1),
        ExprKind::Call {
            name,
            name_span,
            args,
        } => call(name, name_span, args, span, env, depth + 1),
        ExprKind::Convert(a, target) => {
            let mut v = eval_depth(a, env, depth + 1)?;
            v.bare_unit = false;
            match target {
                Target::Notation(n) => {
                    if let Notation::Radix(r) = n
                        && *r != Radix::Dec
                    {
                        to_int(&v, span)?;
                    }
                    v.notation = if *n == Notation::Radix(Radix::Dec) {
                        Notation::Auto
                    } else {
                        *n
                    };
                    Ok(v)
                }
                Target::Unit(u) => {
                    let t = eval_depth(u, env, depth + 1)?;
                    let Some(mut hint) = t.unit.clone() else {
                        return err(ErrorKind::BadConversionTarget, &u.span);
                    };
                    if t.dim != v.dim {
                        return Err(mismatch(&v, &t, span));
                    }
                    if !t.bare_unit {
                        hint.offset = Decimal::ZERO;
                    }
                    v.unit = Some(hint);
                    Ok(v)
                }
            }
        }
    }
}

fn ident(name: &str, span: &Span, env: &Env) -> CalcResult<Value> {
    if let Some(v) = env.vars.get(name) {
        let mut v = v.clone();
        v.bare_unit = false;
        return Ok(v);
    }
    if let Some(c) = constant(name) {
        return Ok(Value::num(c));
    }
    if let Some(s) = special(name) {
        return match s {
            Special::Prev => env
                .prev
                .clone()
                .ok_or_else(|| CalcError::new(ErrorKind::NoPrevious, span.clone())),
            Special::Sum | Special::Avg => {
                let Some(first) = env.block.first() else {
                    return Ok(Value::num(Decimal::ZERO));
                };
                let mut acc = first.clone();
                acc.bare_unit = false;
                for v in &env.block[1..] {
                    if v.dim != acc.dim {
                        return Err(mismatch(&acc, v, span));
                    }
                    if acc.is_approx() || v.is_approx() {
                        let sum = acc.to_f64() + v.to_f64();
                        if !sum.is_finite() {
                            return err(ErrorKind::Overflow, span);
                        }
                        acc.si = Decimal::from_f64(sum).unwrap_or(Decimal::ZERO);
                        acc.approx_f64 = if sum == 0.0 { None } else { Some(sum) };
                    } else {
                        acc.si = acc
                            .si
                            .checked_add(v.si)
                            .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
                    }
                }
                if s == Special::Avg {
                    if acc.is_approx() {
                        let avg = acc.to_f64() / (env.block.len() as f64);
                        acc.si = Decimal::from_f64(avg).unwrap_or(Decimal::ZERO);
                        acc.approx_f64 = if avg == 0.0 { None } else { Some(avg) };
                    } else {
                        acc.si = acc
                            .si
                            .checked_div(Decimal::from(env.block.len()))
                            .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
                    }
                }
                Ok(acc)
            }
        };
    }
    if let Some(u) = units::lookup(name) {
        return Ok(Value {
            si: u.factor,
            approx_f64: None,
            dim: u.dim,
            unit: Some(Box::new(UnitHint::atom(name, u.factor, u.offset))),
            notation: Notation::Auto,
            bare_unit: true,
        });
    }
    if function(name).is_some() {
        return err(
            ErrorKind::Arity {
                name: name.to_owned(),
                expected: "≥1",
                got: 0,
            },
            span,
        );
    }
    err(ErrorKind::UnknownIdent(name.to_owned()), span)
}

fn binary(
    op: BinOp,
    a: &Expr,
    b: &Expr,
    span: &Span,
    env: &Env,
    depth: usize,
) -> CalcResult<Value> {
    let lhs = eval_depth(a, env, depth)?;
    if matches!(op, BinOp::Add | BinOp::Sub)
        && let ExprKind::Postfix(PostOp::Percent, inner) = &b.kind
    {
        let p = eval_depth(inner, env, depth)?;
        if !p.is_dimensionless() {
            return err(ErrorKind::ExpectedDimensionless, &inner.span);
        }
        if lhs.is_approx() || p.is_approx() {
            let ratio = p.to_f64() / 100.0;
            let k = if op == BinOp::Add {
                1.0 + ratio
            } else {
                1.0 - ratio
            };
            let res = lhs.to_f64() * k;
            return value_from_f64(res, lhs.dim, lhs.unit, lhs.notation, span);
        }
        let overflow = || CalcError::new(ErrorKind::Overflow, span.clone());
        let ratio =
            p.si.checked_div(Decimal::ONE_HUNDRED)
                .ok_or_else(overflow)?;
        let k = if op == BinOp::Add {
            Decimal::ONE.checked_add(ratio)
        } else {
            Decimal::ONE.checked_sub(ratio)
        }
        .ok_or_else(overflow)?;
        let mut out = lhs;
        out.bare_unit = false;
        out.si = normalize_zero(out.si.checked_mul(k).ok_or_else(overflow)?);
        return Ok(out);
    }
    let rhs = eval_depth(b, env, depth)?;
    apply_binary(op, lhs, rhs, span, &b.span)
}

pub fn apply_binary(
    op: BinOp,
    lhs: Value,
    rhs: Value,
    span: &Span,
    rhs_span: &Span,
) -> CalcResult<Value> {
    let overflow = || CalcError::new(ErrorKind::Overflow, span.clone());
    let notation = merge_notation(lhs.notation, rhs.notation);
    match op {
        BinOp::Add | BinOp::Sub => {
            if lhs.dim != rhs.dim {
                return Err(mismatch(&lhs, &rhs, span));
            }
            if lhs.is_approx() || rhs.is_approx() {
                let res = if op == BinOp::Add {
                    lhs.to_f64() + rhs.to_f64()
                } else {
                    lhs.to_f64() - rhs.to_f64()
                };
                let unit = lhs.unit.or(rhs.unit).map(|mut h| {
                    h.offset = Decimal::ZERO;
                    h
                });
                return value_from_f64(res, lhs.dim, unit, notation, span);
            }
            let unit = lhs.unit.or(rhs.unit).map(|mut h| {
                h.offset = Decimal::ZERO;
                h
            });
            let si = normalize_zero(
                if op == BinOp::Add {
                    lhs.si.checked_add(rhs.si)
                } else {
                    lhs.si.checked_sub(rhs.si)
                }
                .ok_or_else(overflow)?,
            );
            Ok(Value {
                si,
                approx_f64: None,
                dim: lhs.dim,
                unit,
                notation,
                bare_unit: false,
            })
        }
        BinOp::Mul | BinOp::ImplicitMul => {
            if rhs.bare_unit
                && lhs.unit.is_none()
                && lhs.is_dimensionless()
                && let Some(h) = &rhs.unit
                && !h.offset.is_zero()
            {
                if lhs.is_approx() {
                    let res = (lhs.to_f64() + h.offset.to_f64().unwrap_or(0.0))
                        * h.factor.to_f64().unwrap_or(1.0);
                    return value_from_f64(res, rhs.dim, rhs.unit, notation, span);
                }
                let si = normalize_zero(
                    lhs.si
                        .checked_add(h.offset)
                        .and_then(|s| s.checked_mul(h.factor))
                        .ok_or_else(overflow)?,
                );
                return Ok(Value {
                    si,
                    approx_f64: None,
                    dim: rhs.dim,
                    unit: rhs.unit,
                    notation,
                    bare_unit: false,
                });
            }
            let dim = lhs.dim * rhs.dim;
            let unit = combine_units(&lhs, &rhs, dim, '·');
            if lhs.is_approx() || rhs.is_approx() {
                let res = lhs.to_f64() * rhs.to_f64();
                return value_from_f64(res, dim, unit, notation, span);
            }
            let si = normalize_zero(lhs.si.checked_mul(rhs.si).ok_or_else(overflow)?);
            if si.is_zero() && !lhs.si.is_zero() && !rhs.si.is_zero() {
                let f = to_f64(lhs.si) * to_f64(rhs.si);
                if f != 0.0 && f.is_finite() {
                    return value_from_f64(f, dim, unit, notation, span);
                }
            }
            Ok(Value {
                si,
                approx_f64: None,
                dim,
                unit,
                notation,
                bare_unit: false,
            })
        }
        BinOp::Div => {
            if rhs.is_zero_val() {
                return err(ErrorKind::DivisionByZero, rhs_span);
            }
            let dim = lhs.dim / rhs.dim;
            let unit = combine_units(&lhs, &rhs, dim, '/');
            if lhs.is_approx() || rhs.is_approx() {
                let res = lhs.to_f64() / rhs.to_f64();
                return value_from_f64(res, dim, unit, notation, span);
            }
            let si = normalize_zero(lhs.si.checked_div(rhs.si).ok_or_else(overflow)?);
            if si.is_zero() && !lhs.si.is_zero() {
                let f = to_f64(lhs.si) / to_f64(rhs.si);
                if f != 0.0 && f.is_finite() {
                    return value_from_f64(f, dim, unit, notation, span);
                }
            }
            Ok(Value {
                si,
                approx_f64: None,
                dim,
                unit,
                notation,
                bare_unit: false,
            })
        }
        BinOp::Mod => {
            if lhs.dim != rhs.dim {
                return Err(mismatch(&lhs, &rhs, span));
            }
            if rhs.is_zero_val() {
                return err(ErrorKind::DivisionByZero, rhs_span);
            }
            if lhs.is_approx() || rhs.is_approx() {
                let res = lhs.to_f64() % rhs.to_f64();
                return value_from_f64(res, lhs.dim, lhs.unit, notation, span);
            }
            let si = normalize_zero(lhs.si.checked_rem(rhs.si).ok_or_else(overflow)?);
            Ok(Value {
                si,
                approx_f64: None,
                dim: lhs.dim,
                unit: lhs.unit,
                notation,
                bare_unit: false,
            })
        }
        BinOp::Pow => pow(lhs, rhs, span, rhs_span),
        BinOp::And | BinOp::Or | BinOp::Xor | BinOp::Shl | BinOp::Shr => {
            let x = to_int(&lhs, span)?;
            let y = to_int(&rhs, rhs_span)?;
            let r = match op {
                BinOp::And => x & y,
                BinOp::Or => x | y,
                BinOp::Xor => x ^ y,
                BinOp::Shl | BinOp::Shr => {
                    let sh = u32::try_from(y)
                        .ok()
                        .filter(|s| *s < 127)
                        .ok_or_else(overflow)?;
                    if op == BinOp::Shl {
                        let r = x.checked_shl(sh).ok_or_else(overflow)?;
                        if r >> sh != x {
                            return Err(overflow());
                        }
                        r
                    } else {
                        x >> sh
                    }
                }
                _ => unreachable!("guarded by outer match"),
            };
            let mut v = Value::num(from_int(r, span)?);
            v.notation = notation;
            Ok(v)
        }
    }
}

fn combine_units(lhs: &Value, rhs: &Value, dim: Dim, sep: char) -> Option<Box<UnitHint>> {
    let sign: i8 = if sep == '/' { -1 } else { 1 };
    match (&lhs.unit, &rhs.unit) {
        (Some(h), None) if rhs.is_dimensionless() => Some(Box::new(h.powi(1, h.factor))),
        (None, Some(h)) if lhs.is_dimensionless() && sign == 1 => {
            Some(Box::new(h.powi(1, h.factor)))
        }
        (None, Some(h)) if lhs.is_dimensionless() => {
            let factor = Decimal::ONE.checked_div(h.factor)?;
            Some(Box::new(h.powi(-1, factor)))
        }
        (Some(a), Some(b)) if !dim.is_none() => {
            let factor = if sign == -1 {
                a.factor.checked_div(b.factor)?
            } else {
                a.factor.checked_mul(b.factor)?
            };
            Some(Box::new(a.merge(b, sign, factor)))
        }
        _ => None,
    }
}

fn pow(base: Value, exp: Value, span: &Span, exp_span: &Span) -> CalcResult<Value> {
    if !exp.is_dimensionless() {
        return err(ErrorKind::ExpectedDimensionless, exp_span);
    }
    let int_exp = if !exp.is_approx() && exp.si.fract().is_zero() {
        exp.si.to_i64()
    } else {
        None
    };
    if !base.is_dimensionless() {
        let Some(n) = int_exp.and_then(|n| i8::try_from(n).ok()) else {
            return err(ErrorKind::ExpectedInteger, exp_span);
        };
        let unit = base.unit.as_ref().and_then(|h| {
            let factor = powi_exact(h.factor, i64::from(n), span).ok()?;
            Some(Box::new(h.powi(n, factor)))
        });
        if base.is_approx() {
            let r = base.to_f64().powi(i32::from(n));
            return value_from_f64(r, base.dim.powi(n), unit, base.notation, span);
        }
        let si = powi_exact(base.si, i64::from(n), span)?;
        if si.is_zero() && !base.si.is_zero() {
            let f = to_f64(base.si).powi(i32::from(n));
            if f != 0.0 && f.is_finite() {
                return value_from_f64(f, base.dim.powi(n), unit, base.notation, span);
            }
        }
        return Ok(Value {
            si,
            approx_f64: None,
            dim: base.dim.powi(n),
            unit,
            notation: base.notation,
            bare_unit: false,
        });
    }
    if base.is_approx() || exp.is_approx() {
        let b = base.to_f64();
        let r = match int_exp {
            Some(n) if n.unsigned_abs() <= 4096 => b.powi(n as i32),
            _ => {
                let x = exp.to_f64();
                if b < 0.0 {
                    return err(ErrorKind::Domain, span);
                }
                b.powf(x)
            }
        };
        return value_from_f64(r, Dim::NONE, base.unit, base.notation, span);
    }
    let si = match int_exp {
        Some(n) if n.unsigned_abs() <= 4096 => {
            let exact = powi_exact(base.si, n, span)?;
            if exact.is_zero() && !base.si.is_zero() {
                let f = to_f64(base.si).powi(n as i32);
                if f != 0.0 && f.is_finite() {
                    return value_from_f64(f, Dim::NONE, base.unit, base.notation, span);
                }
            }
            exact
        }
        _ => {
            let (b, x) = (to_f64(base.si), to_f64(exp.si));
            if b < 0.0 {
                return err(ErrorKind::Domain, span);
            }
            from_f64(b.powf(x), span)?
        }
    };
    let mut v = Value::num(si);
    v.unit = base.unit;
    v.notation = base.notation;
    Ok(v)
}

fn arity(name: &str, expected: &'static str, got: usize, span: &Span) -> CalcError {
    CalcError::new(
        ErrorKind::Arity {
            name: name.to_owned(),
            expected,
            got,
        },
        span.clone(),
    )
}

fn call(
    name: &str,
    name_span: &Span,
    args: &[Expr],
    span: &Span,
    env: &Env,
    depth: usize,
) -> CalcResult<Value> {
    let Some(canon) = function(name).filter(|_| !env.vars.contains_key(name)) else {
        if args.len() == 1
            && (env.vars.contains_key(name)
                || units::is_unit(name)
                || constant(name).is_some()
                || special(name).is_some())
        {
            let lhs = ident(name, name_span, env)?;
            let rhs = eval_depth(&args[0], env, depth)?;
            return apply_binary(BinOp::Mul, lhs, rhs, span, &args[0].span);
        }
        return err(ErrorKind::UnknownFunction(name.to_owned()), name_span);
    };
    let vals: Vec<Value> = args
        .iter()
        .map(|a| eval_depth(a, env, depth))
        .collect::<CalcResult<_>>()?;
    let arg_span = |i: usize| args.get(i).map_or(span.clone(), |a| a.span.clone());
    let one = || -> CalcResult<&Value> {
        if vals.len() == 1 {
            Ok(&vals[0])
        } else {
            Err(arity(name, "1", vals.len(), name_span))
        }
    };
    let map_mag = |v: &Value, f: &dyn Fn(Decimal) -> Decimal| -> CalcResult<Value> {
        let mut out = v.clone();
        out.bare_unit = false;
        let shown = v.display_magnitude();
        let r = normalize_zero(f(shown));
        out.si = match &v.unit {
            Some(h) => normalize_zero(
                r.checked_add(h.offset)
                    .and_then(|s| s.checked_mul(h.factor))
                    .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?,
            ),
            None => r,
        };
        Ok(out)
    };
    let unary_f64 = |f: fn(f64) -> f64| -> CalcResult<Value> {
        let v = one()?;
        if !v.is_dimensionless() {
            return err(ErrorKind::ExpectedDimensionless, &arg_span(0));
        }
        let r = f(v.to_f64());
        if v.is_approx() {
            return value_from_f64(r, Dim::NONE, None, Notation::Auto, span);
        }
        Ok(Value::num(from_f64(r, span)?))
    };
    match canon {
        "sqrt" | "cbrt" => {
            let v = one()?;
            let n: i8 = if canon == "sqrt" { 2 } else { 3 };
            let dim = v
                .dim
                .root(n)
                .ok_or_else(|| CalcError::new(ErrorKind::ExpectedDimensionless, arg_span(0)))?;
            if v.is_approx() {
                let x = v.to_f64();
                let r = if n == 2 {
                    if x < 0.0 {
                        return err(ErrorKind::Domain, &arg_span(0));
                    }
                    x.sqrt()
                } else {
                    x.cbrt()
                };
                return value_from_f64(r, dim, None, Notation::Auto, span);
            }
            let si = if n == 2 {
                if v.si.is_sign_negative() && !v.si.is_zero() {
                    return err(ErrorKind::Domain, &arg_span(0));
                }
                normalize_zero(
                    v.si.sqrt()
                        .ok_or_else(|| CalcError::new(ErrorKind::Domain, arg_span(0)))?,
                )
            } else {
                from_f64(to_f64(v.si).cbrt(), span)?
            };
            Ok(Value {
                si,
                approx_f64: None,
                dim,
                unit: None,
                notation: Notation::Auto,
                bare_unit: false,
            })
        }
        "abs" => {
            let v = one()?;
            if v.is_approx() {
                return value_from_f64(v.to_f64().abs(), v.dim, v.unit.clone(), v.notation, span);
            }
            map_mag(v, &|d| d.abs())
        }
        "floor" => {
            let v = one()?;
            if v.is_approx() {
                return value_from_f64(v.to_f64().floor(), v.dim, v.unit.clone(), v.notation, span);
            }
            map_mag(v, &|d| d.floor())
        }
        "ceil" => {
            let v = one()?;
            if v.is_approx() {
                return value_from_f64(v.to_f64().ceil(), v.dim, v.unit.clone(), v.notation, span);
            }
            map_mag(v, &|d| d.ceil())
        }
        "trunc" => {
            let v = one()?;
            if v.is_approx() {
                return value_from_f64(v.to_f64().trunc(), v.dim, v.unit.clone(), v.notation, span);
            }
            map_mag(v, &|d| d.trunc())
        }
        "sign" => {
            let v = one()?;
            if v.is_approx() {
                let f = v.to_f64();
                let s = if f > 0.0 {
                    Decimal::ONE
                } else if f < 0.0 {
                    -Decimal::ONE
                } else {
                    Decimal::ZERO
                };
                return Ok(Value::num(s));
            }
            Ok(Value::num(normalize_zero(v.si.signum())))
        }
        "round" => match vals.len() {
            1 => {
                if vals[0].is_approx() {
                    return value_from_f64(
                        vals[0].to_f64().round(),
                        vals[0].dim,
                        vals[0].unit.clone(),
                        vals[0].notation,
                        span,
                    );
                }
                map_mag(&vals[0], &|d| {
                    d.round_dp_with_strategy(0, RoundingStrategy::MidpointAwayFromZero)
                })
            }
            2 => {
                let dp = to_int(&vals[1], &arg_span(1))?;
                let dp = u32::try_from(dp)
                    .map_err(|_| CalcError::new(ErrorKind::Domain, arg_span(1)))?
                    .min(28);
                if vals[0].is_approx() {
                    let scale = 10f64.powi(dp as i32);
                    let r = (vals[0].to_f64() * scale).round() / scale;
                    return value_from_f64(
                        r,
                        vals[0].dim,
                        vals[0].unit.clone(),
                        vals[0].notation,
                        span,
                    );
                }
                map_mag(&vals[0], &|d| {
                    d.round_dp_with_strategy(dp, RoundingStrategy::MidpointAwayFromZero)
                })
            }
            n => Err(arity(name, "1–2", n, name_span)),
        },
        "min" | "max" => {
            let Some(first) = vals.first() else {
                return Err(arity(name, "≥1", 0, name_span));
            };
            let mut best = first.clone();
            for (i, v) in vals.iter().enumerate().skip(1) {
                if v.dim != best.dim {
                    return Err(mismatch(&best, v, &arg_span(i)));
                }
                let is_better = if v.is_approx() || best.is_approx() {
                    (canon == "min" && v.to_f64() < best.to_f64())
                        || (canon == "max" && v.to_f64() > best.to_f64())
                } else {
                    (canon == "min" && v.si < best.si) || (canon == "max" && v.si > best.si)
                };
                if is_better {
                    best = v.clone();
                }
            }
            best.bare_unit = false;
            Ok(best)
        }
        "hypot" => {
            if vals.len() != 2 {
                return Err(arity(name, "2", vals.len(), name_span));
            }
            if vals[0].dim != vals[1].dim {
                return Err(mismatch(&vals[0], &vals[1], span));
            }
            if vals[0].is_approx() || vals[1].is_approx() {
                let r = vals[0].to_f64().hypot(vals[1].to_f64());
                return value_from_f64(r, vals[0].dim, vals[0].unit.clone(), Notation::Auto, span);
            }
            let sq = vals[0].si.checked_mul(vals[0].si).and_then(|a| {
                vals[1]
                    .si
                    .checked_mul(vals[1].si)
                    .and_then(|b| a.checked_add(b))
            });
            let si = sq
                .and_then(|s| s.sqrt())
                .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
            Ok(Value {
                si,
                approx_f64: None,
                dim: vals[0].dim,
                unit: vals[0].unit.clone(),
                notation: Notation::Auto,
                bare_unit: false,
            })
        }
        "gcd" | "lcm" => {
            if vals.len() != 2 {
                return Err(arity(name, "2", vals.len(), name_span));
            }
            let a = to_int(&vals[0], &arg_span(0))?.unsigned_abs();
            let b = to_int(&vals[1], &arg_span(1))?.unsigned_abs();
            let g = gcd(a, b);
            let r = if canon == "gcd" {
                g
            } else if let Some(q) = a.checked_div(g) {
                q.checked_mul(b)
                    .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?
            } else {
                0
            };
            let d = Decimal::from_u128(r)
                .ok_or_else(|| CalcError::new(ErrorKind::Overflow, span.clone()))?;
            Ok(Value::num(d))
        }
        "npr" | "ncr" => {
            if vals.len() != 2 {
                return Err(arity(name, "2", vals.len(), name_span));
            }
            let n = to_int(&vals[0], &arg_span(0))?;
            let r = to_int(&vals[1], &arg_span(1))?;
            if n < 0 || r < 0 || r > n {
                return err(ErrorKind::Domain, span);
            }
            let overflow = || CalcError::new(ErrorKind::Overflow, span.clone());
            let res = if canon == "npr" {
                let mut acc = Decimal::ONE;
                for k in (n - r + 1)..=n {
                    let dk = Decimal::from_i128(k).ok_or_else(overflow)?;
                    acc = acc.checked_mul(dk).ok_or_else(overflow)?;
                }
                acc
            } else {
                let k_lim = r.min(n - r);
                let mut acc = Decimal::ONE;
                for i in 1..=k_lim {
                    let num = Decimal::from_i128(n - k_lim + i).ok_or_else(overflow)?;
                    let den = Decimal::from_i128(i).ok_or_else(overflow)?;
                    acc = acc
                        .checked_mul(num)
                        .and_then(|v| v.checked_div(den))
                        .ok_or_else(overflow)?;
                }
                acc.round_dp(0)
            };
            Ok(Value::num(res))
        }
        "sin" | "cos" | "tan" | "cot" => {
            let v = one()?;
            if !v.is_dimensionless() {
                return err(ErrorKind::ExpectedDimensionless, &arg_span(0));
            }
            Ok(Value::num(eval_trig(canon, v, env.angle_unit, span)?))
        }
        "asin" | "acos" | "atan" => {
            let v = one()?;
            if !v.is_dimensionless() {
                return err(ErrorKind::ExpectedDimensionless, &arg_span(0));
            }
            let raw = v.to_f64();
            let rad = match canon {
                "asin" => raw.asin(),
                "acos" => raw.acos(),
                _ => raw.atan(),
            };
            Ok(Value::num(trig_from_f64(
                env.angle_unit.from_rad(rad),
                span,
            )?))
        }
        "sinh" => unary_f64(f64::sinh),
        "cosh" => unary_f64(f64::cosh),
        "tanh" => unary_f64(f64::tanh),
        "asinh" => unary_f64(f64::asinh),
        "acosh" => unary_f64(f64::acosh),
        "atanh" => unary_f64(f64::atanh),
        "exp" => unary_f64(f64::exp),
        "ln" => unary_f64(|x| if x > 0.0 { x.ln() } else { f64::NAN }),
        "log2" => unary_f64(|x| if x > 0.0 { x.log2() } else { f64::NAN }),
        "log10" => unary_f64(|x| if x > 0.0 { x.log10() } else { f64::NAN }),
        "log" => match vals.len() {
            1 => unary_f64(|x| if x > 0.0 { x.log10() } else { f64::NAN }),
            2 => {
                if !vals[0].is_dimensionless() || !vals[1].is_dimensionless() {
                    return err(ErrorKind::ExpectedDimensionless, span);
                }
                let (x, b) = (vals[0].to_f64(), vals[1].to_f64());
                let r = if x > 0.0 && b > 0.0 && b != 1.0 {
                    x.ln() / b.ln()
                } else {
                    f64::NAN
                };
                if vals[0].is_approx() || vals[1].is_approx() {
                    return value_from_f64(r, Dim::NONE, None, Notation::Auto, span);
                }
                Ok(Value::num(from_f64(r, span)?))
            }
            n => Err(arity(name, "1–2", n, name_span)),
        },
        "atan2" => {
            if vals.len() != 2 {
                return Err(arity(name, "2", vals.len(), name_span));
            }
            if vals[0].dim != vals[1].dim {
                return Err(mismatch(&vals[0], &vals[1], span));
            }
            Ok(Value::num(trig_from_f64(
                env.angle_unit
                    .from_rad(vals[0].to_f64().atan2(vals[1].to_f64())),
                span,
            )?))
        }
        _ => err(ErrorKind::UnknownFunction(name.to_owned()), name_span),
    }
}

fn gcd(mut a: u128, mut b: u128) -> u128 {
    while b != 0 {
        (a, b) = (b, a % b);
    }
    a
}

pub fn eval_str(src: &str, env: &Env) -> CalcResult<Value> {
    let toks = crate::lexer::lex(src);
    let expr = crate::parser::parse_expr(&toks, src.len())?;
    eval(&expr, env)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::value::FormatOptions;

    fn show(src: &str) -> String {
        match eval_str(src, &Env::default()) {
            Ok(v) => v.plain(10),
            Err(e) => format!("ERR {:?}", e.kind),
        }
    }

    fn kind(src: &str) -> ErrorKind {
        eval_str(src, &Env::default())
            .expect_err("expected error")
            .kind
    }

    #[test]
    fn exact_decimal_arithmetic() {
        assert_eq!(show("0.1 + 0.2"), "0.3");
        assert_eq!(show("1 / 3 * 3"), "1");
        assert_eq!(show("2^10"), "1024");
        assert_eq!(show("2^-2"), "0.25");
        assert_eq!(show("-2^2"), "-4");
        assert_eq!(show("(-2)^2"), "4");
        assert_eq!(show("10 mod 3"), "1");
        assert_eq!(show("7 % 4"), "3");
        assert_eq!(show("5!"), "120");
        assert_eq!(show("0!"), "1");
        assert_eq!(show("1_000 * 1.5"), "1500");
        assert_eq!(show("3²+4²"), "25");
    }

    #[test]
    fn mixed_fractions() {
        assert_eq!(show("2 3/5"), "2.6");
        assert_eq!(show("-2 3/5"), "-2.6");
        assert_eq!(show("2 3/5 * 2"), "5.2");
        assert_eq!(show("-2 3/5 * 2"), "-5.2");
        assert_eq!(show("10 - 2 3/5"), "7.4");
        assert_eq!(show("2 3/5 km"), "2.6 km");
        assert_eq!(show("((2) + (3)/(5))"), "2.6");
        assert_eq!(show("-((2) + (3)/(5))"), "-2.6");
        assert_eq!(show("((2) + (3)/(5)) * 2"), "5.2");
    }

    #[test]
    fn scientific_constants_f64_fallback_and_euler_e() {
        // Every physical constant in CONST must evaluate cleanly without errors
        for tok in [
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
            "1.380649E-23",
            "6.02214076e+23",
            "8.314462618",
            "1.602176634e-19",
        ] {
            let v =
                eval_str(tok, &Env::default()).unwrap_or_else(|e| panic!("failed on {tok}: {e:?}"));
            assert!(
                v.to_f64().is_finite() && v.to_f64() != 0.0,
                "bad value for {tok}: {v:?}"
            );
        }

        // Priority & extreme exponent operations: 1/k, k^2, -k, k*300, h*c/500e-9, e0^2
        let inv_k = eval_str("1 / 1.380649e-23", &Env::default())
            .expect("1/k")
            .to_f64();
        assert!((inv_k - (1.0 / 1.380649e-23)).abs() / inv_k < 1e-12);

        let k_sq = eval_str("1.380649e-23^2", &Env::default())
            .expect("k^2")
            .to_f64();
        assert!((k_sq - (1.380649e-23_f64 * 1.380649e-23_f64)).abs() / k_sq < 1e-12);

        let neg_k = eval_str("-1.380649e-23", &Env::default())
            .expect("-k")
            .to_f64();
        assert!((neg_k + 1.380649e-23).abs() < 1e-35);

        let k_300 = eval_str("1.380649e-23 * 300", &Env::default())
            .expect("k*300")
            .to_f64();
        assert!((k_300 - (1.380649e-23 * 300.0)).abs() / k_300 < 1e-12);

        let photon = eval_str("6.62607015e-34 * 299792458 / 500e-9", &Env::default())
            .expect("h*c/500e-9")
            .to_f64();
        let expected_photon = 6.62607015e-34 * 299_792_458.0 / 500e-9;
        assert!((photon - expected_photon).abs() / expected_photon < 1e-12);

        let e0_sq = eval_str("1.602176634e-19^2", &Env::default())
            .expect("e0^2")
            .to_f64();
        let expected_e0_sq = 1.602176634e-19_f64 * 1.602176634e-19_f64;
        assert!((e0_sq - expected_e0_sq).abs() / expected_e0_sq < 1e-12);

        // Engineering formatting on extreme values
        let h_val = eval_str("6.62607015e-34", &Env::default()).expect("h");
        assert!(h_val.format_engineering_value(5).contains("×10⁻³⁶"));

        // Euler's constant e must keep working unchanged
        let e_val = eval_str("e", &Env::default()).expect("e").to_f64();
        assert!((e_val - std::f64::consts::E).abs() < 1e-12);
        let e_minus_1 = eval_str("e - 1", &Env::default()).expect("e-1").to_f64();
        assert!((e_minus_1 - (std::f64::consts::E - 1.0)).abs() < 1e-12);
        let e_plus_2 = eval_str("e + 2", &Env::default()).expect("e+2").to_f64();
        assert!((e_plus_2 - (std::f64::consts::E + 2.0)).abs() < 1e-12);
        let e_sq = eval_str("e^2", &Env::default()).expect("e^2").to_f64();
        assert!((e_sq - (std::f64::consts::E * std::f64::consts::E)).abs() < 1e-11);
        let two_e = eval_str("2e", &Env::default()).expect("2e").to_f64();
        assert!((two_e - 2.0 * std::f64::consts::E).abs() < 1e-12);

        // Truly out-of-range f64 literals still fail cleanly
        assert_eq!(kind("1e999"), ErrorKind::InvalidNumber);
        assert_eq!(kind("1e-999"), ErrorKind::InvalidNumber);
    }

    #[test]
    fn percentages() {
        assert_eq!(show("50 + 10%"), "55");
        assert_eq!(show("200 - 25%"), "150");
        assert_eq!(show("20% of 50"), "10");
        assert_eq!(show("15% от 200"), "30");
        assert_eq!(show("5%"), "0.05");
    }

    #[test]
    fn functions_and_constants() {
        assert_eq!(show("sqrt(16)"), "4");
        assert_eq!(show("корень(2)^2"), "2");
        assert_eq!(show("sin(pi)"), "0");
        assert_eq!(show("sin(30 deg)"), "0.5");
        assert_eq!(show("sin(30°)"), "0.5");
        assert_eq!(show("cos(0)"), "1");
        assert_eq!(show("ln(e)"), "1");
        assert_eq!(show("log(1000)"), "3");
        assert_eq!(show("log(8, 2)"), "3");
        assert_eq!(show("max(1, 7, 3)"), "7");
        assert_eq!(show("min(2 km, 300 m)"), "300 m");
        assert_eq!(show("round(2.567, 2)"), "2.57");
        assert_eq!(show("round(2.5)"), "3");
        assert_eq!(show("abs(-3)"), "3");
        assert_eq!(show("gcd(12, 18)"), "6");
        assert_eq!(show("lcm(4, 6)"), "12");
        assert_eq!(show("2pi"), "6.2831853072");
        assert_eq!(show("2^0.5"), "1.4142135624");
    }

    #[test]
    fn units() {
        assert_eq!(show("120 km/h in m/s"), "33.3333333333 m/s");
        assert_eq!(show("120 км/ч в м/с"), "33.3333333333 м/с");
        assert_eq!(show("1 mi in km"), "1.609344 km");
        assert_eq!(show("5 km + 300 m"), "5.3 km");
        assert_eq!(show("2 * 5 km"), "10 km");
        assert_eq!(show("10 m / 2 s"), "5 m/s");
        assert_eq!(show("(10 m) / (2 s)"), "5 m/s");
        assert_eq!(show("3 m * 4 m"), "12 m²");
        assert_eq!(show("9.81 m/s/s"), "9.81 m/s²");
        assert_eq!(show("2 kg * 9.81 m/s²"), "19.62 kg·m/s²");
        assert_eq!(show("1 / 4 s"), "0.25 1/s");
        assert_eq!(show("3 m * 4 m in m²"), "12 m²");
        assert_eq!(show("1 ha in m^2"), "10000 m²");
        assert_eq!(show("1 GiB in MB"), "1073.741824 MB");
        assert_eq!(show("1 kWh in J"), "3600000 J");
        assert_eq!(show("sqrt(9 m²)"), "3 m");
        assert_eq!(show("1 h in min"), "60 min");
        assert_eq!(show("1 km / 1 m"), "1000");
        assert_eq!(show("100 N * 2 m"), "200 N·m");
        assert_eq!(show("100 N * 2 m in J"), "200 J");
        assert_eq!(show("90 deg in rad"), "1.5707963268 rad");
    }

    #[test]
    fn temperatures() {
        assert_eq!(show("20 °C in K"), "293.15 K");
        assert_eq!(show("100 °C in °F"), "212°F");
        assert_eq!(show("32 °F in °C"), "0°C");
        assert_eq!(show("-40 °C in °F"), "-40°F");
        assert_eq!(show("0 K in °C"), "-273.15°C");
        assert_eq!(show("20 °C"), "20°C");
    }

    #[test]
    fn programmer_notation() {
        assert_eq!(show("255 in hex"), "0xFF");
        assert_eq!(show("0xFF + 1"), "0x100");
        assert_eq!(show("0b1010 in dec"), "10");
        assert_eq!(show("0xF0 | 0x0F"), "0xFF");
        assert_eq!(show("0xFF & 0x0F"), "0xF");
        assert_eq!(show("6 xor 3"), "5");
        assert_eq!(show("1 << 10"), "1024");
        assert_eq!(show("1024 >> 3"), "128");
        assert_eq!(show("~0"), "-1");
        assert_eq!(show("8 in oct"), "0o10");
        assert_eq!(show("123456789 in sci"), "1.23456789e8");
    }

    #[test]
    fn errors() {
        assert_eq!(kind("1 / 0"), ErrorKind::DivisionByZero);
        assert_eq!(
            kind("1 m + 1 s"),
            ErrorKind::DimensionMismatch("m".into(), "s".into())
        );
        assert_eq!(
            kind("5 km in kg"),
            ErrorKind::DimensionMismatch("km".into(), "kg".into())
        );
        assert_eq!(kind("foo + 1"), ErrorKind::UnknownIdent("foo".into()));
        assert_eq!(kind("foo(1, 2)"), ErrorKind::UnknownFunction("foo".into()));
        assert_eq!(kind("sqrt(-1)"), ErrorKind::Domain);
        assert_eq!(kind("ln(0)"), ErrorKind::Domain);
        assert_eq!(kind("1.5 in hex"), ErrorKind::ExpectedInteger);
        assert_eq!(kind("1.5 & 1"), ErrorKind::ExpectedInteger);
        assert_eq!(kind("100!"), ErrorKind::Overflow);
        assert_eq!(kind("10^100"), ErrorKind::Overflow);
        assert_eq!(kind("(-1)^0.5"), ErrorKind::Domain);
        assert_eq!(kind("2^(1 m)"), ErrorKind::ExpectedDimensionless);
        assert_eq!(kind("sin(1 m)"), ErrorKind::ExpectedDimensionless);
        assert_eq!(kind("5 in 3"), ErrorKind::BadConversionTarget);
        assert_eq!(kind("#4"), ErrorKind::BadLineRef(4));
        assert_eq!(kind("ans"), ErrorKind::NoPrevious);
        assert!(matches!(kind("sqrt(1, 2)"), ErrorKind::Arity { .. }));
        assert!(matches!(kind("sqrt"), ErrorKind::Arity { .. }));
    }

    #[test]
    fn error_span_points_to_divisor() {
        let e = eval_str("10 / (5 - 5)", &Env::default()).expect_err("div0");
        assert_eq!(e.span, 5..12);
    }

    #[test]
    fn variables_shadow_units() {
        let mut env = Env::default();
        env.vars.insert("m".into(), Value::num(Decimal::from(7)));
        assert_eq!(
            eval_str("2m", &env).map(|v| v.plain(10)).ok().as_deref(),
            Some("14")
        );
        assert_eq!(
            eval_str("m(2 + 1)", &env)
                .map(|v| v.plain(10))
                .ok()
                .as_deref(),
            Some("21")
        );
    }

    #[test]
    fn display_grouping() {
        let v = eval_str("1234567.5", &Env::default()).expect("ok");
        assert_eq!(v.display(&FormatOptions::default()), "1 234 567.5");
    }

    #[test]
    fn angle_modes_and_combinatorics() {
        let mut env = Env {
            angle_unit: AngleUnit::Deg,
            ..Env::default()
        };
        assert_eq!(eval_str("sin(30)", &env).expect("ok").plain(10), "0.5");
        assert_eq!(eval_str("asin(0.5)", &env).expect("ok").plain(10), "30");
        assert_eq!(eval_str("cos(60)", &env).expect("ok").plain(10), "0.5");
        assert_eq!(eval_str("tan(45)", &env).expect("ok").plain(10), "1");
        env.angle_unit = AngleUnit::Grad;
        assert_eq!(eval_str("sin(100)", &env).expect("ok").plain(10), "1");

        assert_eq!(show("nPr(5, 3)"), "60");
        assert_eq!(show("nCr(10, 3)"), "120");
        assert_eq!(show("nCr(5, 0)"), "1");
        assert_eq!(kind("nCr(3, 5)"), ErrorKind::Domain);
    }

    #[test]
    fn hypot_and_lcm_overflow_return_error_instead_of_panicking() {
        assert_eq!(kind("hypot(2.5e14, 2.5e14)"), ErrorKind::Overflow);
        assert_eq!(
            kind("lcm(10000000000000000000, 10000000000000000001)"),
            ErrorKind::Overflow
        );
    }

    #[test]
    fn classwiz_precedence_trig_zero_and_errors() {
        assert_eq!(show("2^3^2"), "512");
        assert_eq!(show("-2^2"), "-4");
        assert_eq!(show("(-2)^2"), "4");
        assert_eq!(show("0.1 + 0.2"), "0.3");

        assert_eq!(show("2(3+4)"), "14");
        assert_eq!(show("(2+3)(4+5)"), "45");
        assert_eq!(show("(2+3)2"), "10");
        assert_eq!(show("((2+5)*2)/3"), "4.6666666667");
        let mut deg_env = Env {
            angle_unit: AngleUnit::Deg,
            prev: Some(Value::num(Decimal::from(5))),
            ..Env::default()
        };
        assert_eq!(eval_str("3sin(30)", &deg_env).expect("ok").plain(10), "1.5");
        assert_eq!(eval_str("2Ans", &deg_env).expect("ok").plain(10), "10");
        assert_eq!(eval_str("Ans(2+3)", &deg_env).expect("ok").plain(10), "25");
        let inv_2pi = eval_str("1/2pi", &Env::default()).expect("ok").to_f64();
        assert!((inv_2pi - 1.0 / (2.0 * std::f64::consts::PI)).abs() < 1e-12);

        assert_eq!(eval_str("sin(180)", &deg_env).expect("ok").plain(10), "0");
        assert_eq!(eval_str("cos(90)", &deg_env).expect("ok").plain(10), "0");
        assert_eq!(
            eval_str("sin(3600000)", &deg_env).expect("ok").plain(10),
            "0"
        );
        assert_eq!(
            eval_str("sin(180°)", &Env::default())
                .expect("ok")
                .plain(10),
            "0"
        );
        assert_eq!(
            eval_str("cos(90°)", &Env::default()).expect("ok").plain(10),
            "0"
        );
        assert_eq!(show("-0"), "0");
        assert_eq!(show("-1 * 0"), "0");
        assert_eq!(
            eval_str("tan(90)", &deg_env).expect_err("pole").kind,
            ErrorKind::Domain
        );
        assert_eq!(
            eval_str("cot(180)", &deg_env).expect_err("pole").kind,
            ErrorKind::Domain
        );
        assert_eq!(kind("tan(pi / 2)"), ErrorKind::Domain);

        assert_eq!(eval_str("asin(0.5)", &deg_env).expect("ok").plain(10), "30");
        assert_eq!(eval_str("acos(0.5)", &deg_env).expect("ok").plain(10), "60");
        assert_eq!(eval_str("atan(1)", &deg_env).expect("ok").plain(10), "45");
        deg_env.angle_unit = AngleUnit::Grad;
        assert_eq!(eval_str("atan(1)", &deg_env).expect("ok").plain(10), "50");
        assert_eq!(
            eval_str("tan(100)", &deg_env).expect_err("pole").kind,
            ErrorKind::Domain
        );

        assert_eq!(kind("(-3)!"), ErrorKind::Domain);
        assert_eq!(kind("2.5!"), ErrorKind::ExpectedInteger);
        assert_eq!(kind("28!"), ErrorKind::Overflow);

        assert!(kind("1 / 0").is_math());
        assert!(kind("ln(-1)").is_math());
        assert!(kind("asin(2)").is_math());
        assert!(kind("(1 + 2").is_syntax());
        assert!(kind("1 + ").is_syntax());

        let tiny = eval_str("exp(-40)", &Env::default()).expect("ok");
        assert!(!tiny.si.is_zero());
    }

    #[test]
    fn trig_high_scale_decimals_in_deg_and_grad_do_not_panic() {
        for unit in [AngleUnit::Deg, AngleUnit::Grad, AngleUnit::Rad] {
            let env = Env {
                angle_unit: unit,
                ..Env::default()
            };
            for expr in [
                "sin(1/3)",
                "cos(2/3)",
                "tan(1/7)",
                "sin(pi)",
                "cos(sqrt(2))",
                "sin(-1/3)",
                "cos(1000000/3)",
                "tan(360 + 1/3)",
            ] {
                let res = eval_str(expr, &env);
                assert!(res.is_ok(), "failed on {expr} in {unit:?}: {res:?}");
            }
        }
    }

    #[test]
    fn deep_nesting_returns_overflow_instead_of_stack_overflow() {
        let open = "(".repeat(300);
        let close = ")".repeat(300);
        let deep_parens = format!("{open}1{close}");
        assert_eq!(kind(&deep_parens), ErrorKind::Overflow);

        let deep_neg = format!("{}1", "-".repeat(300));
        assert_eq!(kind(&deep_neg), ErrorKind::Overflow);
    }

    #[test]
    fn extreme_temperature_and_dim_labels_do_not_panic() {
        for expr in [
            "1/3 K in °C",
            "1/3 K in °F",
            "-70000000000000000000000000000 K in °C",
            "m^-128",
            "1 / m^128",
        ] {
            if let Ok(v) = eval_str(expr, &Env::default()) {
                let _ = v.plain(10);
                let _ = v.display(&FormatOptions {
                    precision: 40,
                    grouping: Some(' '),
                });
            }
        }
    }

    #[test]
    fn approx_f64_edge_cases_percent_factorial_zero_and_decimal_purity() {
        let env = Env::default();
        // k + 10% and k - 10% must scale approx_f64 rather than keeping k unchanged
        let k_plus = eval_str("1.380649e-23 + 10%", &env).expect("k + 10%");
        let exp_plus = 1.380649e-23 * 1.1;
        assert!(((k_plus.to_f64() - exp_plus) / exp_plus).abs() < 1e-12);

        let k_minus = eval_str("1.380649e-23 - 10%", &env).expect("k - 10%");
        let exp_minus = 1.380649e-23 * 0.9;
        assert!(((k_minus.to_f64() - exp_minus) / exp_minus).abs() < 1e-12);

        // Non-integer approx_f64 must NOT silently truncate to 0 in to_int (factorial / radix / bitwise)
        assert_eq!(kind("1.380649e-23!"), ErrorKind::ExpectedInteger);
        assert_eq!(kind("1.380649e-23 in hex"), ErrorKind::ExpectedInteger);
        assert_eq!(kind("1e50!"), ErrorKind::Overflow);
        assert_eq!(kind("1.380649e-23 / 0"), ErrorKind::DivisionByZero);

        // Exact integer computed via approx_f64 clears approx_f64 on factorial
        let fac5 = eval_str("(1e-30 * 5e30)!", &env).expect("5!");
        assert!(!fac5.is_approx());
        assert_eq!(fac5.plain(8), "120");

        // Cancellation back to zero clears approx_f64
        let zero = eval_str("1.380649e-23 - 1.380649e-23", &env).expect("k - k");
        assert!(!zero.is_approx());
        assert_eq!(zero.plain(8), "0");

        // Ordinary Decimal arithmetic stays 100% exact (no approx_f64)
        let exact_dec = eval_str("0.1 + 0.2", &env).expect("0.1 + 0.2");
        assert!(!exact_dec.is_approx());
        assert_eq!(exact_dec.plain(10), "0.3");
    }
}
