use crate::error::{CalcError, CalcResult, ErrorKind, Span};
use crate::lexer::{Kw, Op, Tok, Token};
use crate::value::{Notation, Radix};
use rust_decimal::Decimal;
use rust_decimal::prelude::FromPrimitive;
use std::str::FromStr;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum UnOp {
    Neg,
    Pos,
    Not,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum BinOp {
    Add,
    Sub,
    Mul,
    ImplicitMul,
    Div,
    Mod,
    Pow,
    And,
    Or,
    Xor,
    Shl,
    Shr,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PostOp {
    Factorial,
    Percent,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Target {
    Unit(Box<Expr>),
    Notation(Notation),
}

#[derive(Debug, Clone, PartialEq)]
pub enum ExprKind {
    Number(Decimal, Radix),
    Float(f64),
    Ident(Box<str>),
    LineRef(usize),
    Unary(UnOp, Box<Expr>),
    Binary(BinOp, Box<Expr>, Box<Expr>),
    Postfix(PostOp, Box<Expr>),
    Call {
        name: Box<str>,
        name_span: Span,
        args: Vec<Expr>,
    },
    Convert(Box<Expr>, Target),
}

#[derive(Debug, Clone, PartialEq)]
pub struct Expr {
    pub kind: ExprKind,
    pub span: Span,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Stmt {
    Empty,
    Expr(Expr),
    Assign {
        name: Box<str>,
        name_span: Span,
        value: Expr,
    },
}

const MAX_PARSE_DEPTH: usize = 64;

pub fn parse_stmt(tokens: &[Token<'_>], src_len: usize) -> CalcResult<Stmt> {
    let toks: Vec<Token<'_>> = tokens
        .iter()
        .copied()
        .filter(|t| t.tok != Tok::Comment)
        .collect();
    if toks.is_empty() {
        return Ok(Stmt::Empty);
    }
    let mut p = Parser {
        toks: &toks,
        pos: 0,
        end: src_len,
        depth: 0,
    };
    if let (Some(Tok::Ident(name)), Some(Tok::Assign)) = (p.peek_at(0), p.peek_at(1)) {
        let name_span = toks[0].span();
        p.pos = 2;
        let value = p.expr()?;
        p.expect_end()?;
        return Ok(Stmt::Assign {
            name: name.into(),
            name_span,
            value,
        });
    }
    let e = p.expr()?;
    p.expect_end()?;
    Ok(Stmt::Expr(e))
}

pub fn parse_expr(tokens: &[Token<'_>], src_len: usize) -> CalcResult<Expr> {
    match parse_stmt(tokens, src_len)? {
        Stmt::Expr(e) => Ok(e),
        Stmt::Empty => Err(CalcError::new(ErrorKind::UnexpectedEnd, 0..src_len)),
        Stmt::Assign { name_span, .. } => {
            Err(CalcError::new(ErrorKind::UnexpectedToken, name_span))
        }
    }
}

pub fn auto_close_parens(src: &str) -> std::borrow::Cow<'_, str> {
    let tokens = crate::lexer::lex(src);
    let mut depth = 0usize;
    let mut insert_at = src.len();
    for t in &tokens {
        match t.tok {
            Tok::LParen => depth += 1,
            Tok::RParen => depth = depth.saturating_sub(1),
            Tok::Comment => {
                insert_at = t.span.0;
                break;
            }
            _ => {}
        }
    }
    if depth == 0 {
        return std::borrow::Cow::Borrowed(src);
    }
    let insert_at = src[..insert_at].trim_end().len();
    let mut out = String::with_capacity(src.len() + depth);
    out.push_str(&src[..insert_at]);
    for _ in 0..depth {
        out.push(')');
    }
    out.push_str(&src[insert_at..]);
    std::borrow::Cow::Owned(out)
}

struct Parser<'t, 'a> {
    toks: &'t [Token<'a>],
    pos: usize,
    end: usize,
    depth: usize,
}

fn mk(kind: ExprKind, span: Span) -> Expr {
    Expr { kind, span }
}

fn bin(op: BinOp, l: Expr, r: Expr) -> Expr {
    let span = l.span.start..r.span.end;
    mk(ExprKind::Binary(op, Box::new(l), Box::new(r)), span)
}

impl<'a> Parser<'_, 'a> {
    #[inline]
    fn peek(&self) -> Option<Tok<'a>> {
        self.toks.get(self.pos).map(|t| t.tok)
    }
    #[inline]
    fn peek_at(&self, k: usize) -> Option<Tok<'a>> {
        self.toks.get(self.pos + k).map(|t| t.tok)
    }
    #[inline]
    fn span_here(&self) -> Span {
        self.toks
            .get(self.pos)
            .map_or(self.end..self.end, Token::span)
    }
    #[inline]
    fn bump(&mut self) -> Option<Token<'a>> {
        let t = self.toks.get(self.pos).copied();
        self.pos += 1;
        t
    }

    fn err_here(&self) -> CalcError {
        match self.toks.get(self.pos) {
            Some(t) if t.tok == Tok::Unknown => CalcError::new(ErrorKind::UnexpectedChar, t.span()),
            Some(t) => CalcError::new(ErrorKind::UnexpectedToken, t.span()),
            None => CalcError::new(ErrorKind::UnexpectedEnd, self.end..self.end),
        }
    }

    fn expect_end(&self) -> CalcResult<()> {
        if self.pos < self.toks.len() {
            Err(self.err_here())
        } else {
            Ok(())
        }
    }

    fn enter_depth(&mut self) -> CalcResult<()> {
        if self.depth >= MAX_PARSE_DEPTH {
            return Err(CalcError::new(ErrorKind::Overflow, self.span_here()));
        }
        self.depth += 1;
        Ok(())
    }

    fn expr(&mut self) -> CalcResult<Expr> {
        self.enter_depth()?;
        let res = self.expr_inner();
        self.depth -= 1;
        res
    }

    fn expr_inner(&mut self) -> CalcResult<Expr> {
        let lhs = self.bitor()?;
        if self.peek() == Some(Tok::Keyword(Kw::In)) {
            self.bump();
            let target_start = self.span_here().start;
            if let Some(Tok::Ident(name)) = self.peek()
                && let Some(n) = Notation::parse_keyword(name)
            {
                let end = self.toks[self.pos].span.1;
                self.bump();
                let span = lhs.span.start..end;
                return Ok(mk(
                    ExprKind::Convert(Box::new(lhs), Target::Notation(n)),
                    span,
                ));
            }
            if self.peek().is_none() {
                return Err(CalcError::new(
                    ErrorKind::UnexpectedEnd,
                    target_start..target_start,
                ));
            }
            let unit = self.bitor()?;
            let span = lhs.span.start..unit.span.end;
            return Ok(mk(
                ExprKind::Convert(Box::new(lhs), Target::Unit(Box::new(unit))),
                span,
            ));
        }
        Ok(lhs)
    }

    fn bitor(&mut self) -> CalcResult<Expr> {
        let mut l = self.bitxor()?;
        while self.peek() == Some(Tok::Op(Op::Pipe)) {
            self.bump();
            let r = self.bitxor()?;
            l = bin(BinOp::Or, l, r);
        }
        Ok(l)
    }

    fn bitxor(&mut self) -> CalcResult<Expr> {
        let mut l = self.bitand()?;
        while self.peek() == Some(Tok::Keyword(Kw::Xor)) {
            self.bump();
            let r = self.bitand()?;
            l = bin(BinOp::Xor, l, r);
        }
        Ok(l)
    }

    fn bitand(&mut self) -> CalcResult<Expr> {
        let mut l = self.shift()?;
        while self.peek() == Some(Tok::Op(Op::Amp)) {
            self.bump();
            let r = self.shift()?;
            l = bin(BinOp::And, l, r);
        }
        Ok(l)
    }

    fn shift(&mut self) -> CalcResult<Expr> {
        let mut l = self.additive()?;
        loop {
            let op = match self.peek() {
                Some(Tok::Op(Op::Shl)) => BinOp::Shl,
                Some(Tok::Op(Op::Shr)) => BinOp::Shr,
                _ => break,
            };
            self.bump();
            let r = self.additive()?;
            l = bin(op, l, r);
        }
        Ok(l)
    }

    fn additive(&mut self) -> CalcResult<Expr> {
        let mut l = self.multiplicative()?;
        loop {
            let op = match self.peek() {
                Some(Tok::Op(Op::Plus)) => BinOp::Add,
                Some(Tok::Op(Op::Minus)) => BinOp::Sub,
                _ => break,
            };
            self.bump();
            let r = self.multiplicative()?;
            l = bin(op, l, r);
        }
        Ok(l)
    }

    fn multiplicative(&mut self) -> CalcResult<Expr> {
        let mut l = self.implicit()?;
        loop {
            let op = match self.peek() {
                Some(Tok::Op(Op::Star)) | Some(Tok::Keyword(Kw::Of)) => BinOp::Mul,
                Some(Tok::Op(Op::Slash)) => BinOp::Div,
                Some(Tok::Op(Op::Percent)) | Some(Tok::Keyword(Kw::Mod)) => BinOp::Mod,
                _ => break,
            };
            self.bump();
            let r = self.implicit()?;
            l = bin(op, l, r);
        }
        Ok(l)
    }

    fn implicit(&mut self) -> CalcResult<Expr> {
        let mut l = self.unary()?;
        loop {
            let prev_was_rparen = self
                .pos
                .checked_sub(1)
                .and_then(|i| self.toks.get(i))
                .is_some_and(|t| t.tok == Tok::RParen);
            let next_starts_implicit = matches!(
                self.peek(),
                Some(Tok::Ident(_) | Tok::LParen | Tok::LineRef(_))
            ) || (prev_was_rparen
                && matches!(self.peek(), Some(Tok::Number { .. })));
            if !next_starts_implicit {
                break;
            }
            let r = self.unary()?;
            l = bin(BinOp::ImplicitMul, l, r);
        }
        Ok(l)
    }

    fn unary(&mut self) -> CalcResult<Expr> {
        let op = match self.peek() {
            Some(Tok::Op(Op::Minus)) => UnOp::Neg,
            Some(Tok::Op(Op::Plus)) => UnOp::Pos,
            Some(Tok::Op(Op::Tilde)) => UnOp::Not,
            _ => return self.power(),
        };
        let start = self.span_here().start;
        self.bump();
        self.enter_depth()?;
        let inner = self.unary();
        self.depth -= 1;
        let inner = inner?;
        let span = start..inner.span.end;
        Ok(mk(ExprKind::Unary(op, Box::new(inner)), span))
    }

    fn power(&mut self) -> CalcResult<Expr> {
        let base = self.postfix()?;
        if self.peek() == Some(Tok::Op(Op::Caret)) {
            self.bump();
            let exp = self.unary()?;
            return Ok(bin(BinOp::Pow, base, exp));
        }
        Ok(base)
    }

    fn percent_is_postfix(&self) -> bool {
        !matches!(
            self.peek_at(1),
            Some(Tok::Number { .. })
                | Some(Tok::Ident(_))
                | Some(Tok::LParen)
                | Some(Tok::LineRef(_))
        )
    }

    fn postfix(&mut self) -> CalcResult<Expr> {
        let mut e = self.primary()?;
        while let Some(&tok) = self.toks.get(self.pos) {
            let end = tok.span.1;
            let span = e.span.start..end;
            e = match tok.tok {
                Tok::Op(Op::Bang) => mk(ExprKind::Postfix(PostOp::Factorial, Box::new(e)), span),
                Tok::Op(Op::Percent) if self.percent_is_postfix() => {
                    mk(ExprKind::Postfix(PostOp::Percent, Box::new(e)), span)
                }
                Tok::Op(Op::Sup2) | Tok::Op(Op::Sup3) => {
                    let n = if tok.tok == Tok::Op(Op::Sup2) { 2 } else { 3 };
                    let exp = mk(ExprKind::Number(Decimal::from(n), Radix::Dec), tok.span());
                    bin(BinOp::Pow, e, exp)
                }
                _ => break,
            };
            self.bump();
        }
        Ok(e)
    }

    fn primary(&mut self) -> CalcResult<Expr> {
        let Some(t) = self.toks.get(self.pos).copied() else {
            return Err(self.err_here());
        };
        match t.tok {
            Tok::Number { text, radix } => {
                self.bump();
                let Some(d) = parse_number(text, radix) else {
                    if radix == Radix::Dec && text.contains(['e', 'E']) {
                        let f = parse_scientific_f64(text)
                            .ok_or_else(|| CalcError::new(ErrorKind::InvalidNumber, t.span()))?;
                        return Ok(mk(ExprKind::Float(f), t.span()));
                    }
                    return Err(CalcError::new(ErrorKind::InvalidNumber, t.span()));
                };
                let whole = mk(ExprKind::Number(d, radix), t.span());
                if is_dec_int(text, radix)
                    && let Some(
                        [
                            Token {
                                tok:
                                    Tok::Number {
                                        text: nt,
                                        radix: nr,
                                    },
                                span: ns,
                            },
                            Token {
                                tok: Tok::Op(Op::Slash),
                                span: ss,
                            },
                            Token {
                                tok:
                                    Tok::Number {
                                        text: dt,
                                        radix: dr,
                                    },
                                span: ds,
                            },
                        ],
                    ) = self.toks.get(self.pos..self.pos + 3)
                    && is_dec_int(nt, *nr)
                    && ss.1 - ss.0 == 1
                    && is_dec_int(dt, *dr)
                {
                    let nd = parse_number(nt, *nr)
                        .ok_or_else(|| CalcError::new(ErrorKind::InvalidNumber, ns.0..ns.1))?;
                    let dd = parse_number(dt, *dr)
                        .ok_or_else(|| CalcError::new(ErrorKind::InvalidNumber, ds.0..ds.1))?;
                    self.pos += 3;
                    let frac = bin(
                        BinOp::Div,
                        mk(ExprKind::Number(nd, *nr), ns.0..ns.1),
                        mk(ExprKind::Number(dd, *dr), ds.0..ds.1),
                    );
                    return Ok(bin(BinOp::Add, whole, frac));
                }
                Ok(whole)
            }
            Tok::LineRef(n) => {
                self.bump();
                Ok(mk(ExprKind::LineRef(n), t.span()))
            }
            Tok::Ident(name) => {
                self.bump();
                if self.peek() == Some(Tok::LParen) {
                    let open = self.span_here();
                    self.bump();
                    let mut args = Vec::new();
                    if self.peek() != Some(Tok::RParen) {
                        loop {
                            args.push(self.expr()?);
                            if self.peek() == Some(Tok::Comma) {
                                self.bump();
                            } else {
                                break;
                            }
                        }
                    }
                    let Some(close) = self
                        .toks
                        .get(self.pos)
                        .filter(|t| t.tok == Tok::RParen)
                        .copied()
                    else {
                        return Err(if self.peek().is_none() {
                            CalcError::new(ErrorKind::UnclosedParen, open)
                        } else {
                            self.err_here()
                        });
                    };
                    self.bump();
                    return Ok(mk(
                        ExprKind::Call {
                            name: name.into(),
                            name_span: t.span(),
                            args,
                        },
                        t.span.0..close.span.1,
                    ));
                }
                Ok(mk(ExprKind::Ident(name.into()), t.span()))
            }
            Tok::LParen => {
                self.bump();
                let inner = self.expr()?;
                match self.peek() {
                    Some(Tok::RParen) => {
                        let end = self.toks[self.pos].span.1;
                        self.bump();
                        Ok(Expr {
                            kind: inner.kind,
                            span: t.span.0..end,
                        })
                    }
                    None => Err(CalcError::new(ErrorKind::UnclosedParen, t.span())),
                    _ => Err(self.err_here()),
                }
            }
            _ => Err(self.err_here()),
        }
    }
}

#[inline]
fn is_dec_int(text: &str, radix: Radix) -> bool {
    radix == Radix::Dec && !text.contains(['.', 'e', 'E'])
}

fn parse_scientific_f64(text: &str) -> Option<f64> {
    let clean: std::borrow::Cow<'_, str> = if text.contains('_') {
        text.replace('_', "").into()
    } else {
        text.into()
    };
    let val = clean.parse::<f64>().ok()?;
    if !val.is_finite() {
        return None;
    }
    if val == 0.0 {
        let mant = clean.split(['e', 'E']).next().unwrap_or("");
        if mant.bytes().any(|b| matches!(b, b'1'..=b'9')) {
            return None;
        }
    }
    Some(val)
}

pub fn parse_number(text: &str, radix: Radix) -> Option<Decimal> {
    let clean: std::borrow::Cow<'_, str> = if text.contains('_') {
        text.replace('_', "").into()
    } else {
        text.into()
    };
    match radix {
        Radix::Dec => {
            if clean.contains(['e', 'E']) {
                Decimal::from_scientific(&clean).ok()
            } else {
                Decimal::from_str(&clean).ok()
            }
        }
        r => u128::from_str_radix(&clean, r.base())
            .ok()
            .and_then(Decimal::from_u128),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::lexer::lex;

    fn p(src: &str) -> CalcResult<Stmt> {
        parse_stmt(&lex(src), src.len())
    }

    fn sx(e: &Expr) -> String {
        match &e.kind {
            ExprKind::Number(d, _) => d.to_string(),
            ExprKind::Float(f) => format!("{f:e}"),
            ExprKind::Ident(n) => n.to_string(),
            ExprKind::LineRef(n) => format!("#{n}"),
            ExprKind::Unary(op, a) => format!("({op:?} {})", sx(a)),
            ExprKind::Binary(op, a, b) => format!("({op:?} {} {})", sx(a), sx(b)),
            ExprKind::Postfix(op, a) => format!("({op:?} {})", sx(a)),
            ExprKind::Call { name, args, .. } => {
                format!(
                    "{name}({})",
                    args.iter().map(sx).collect::<Vec<_>>().join(",")
                )
            }
            ExprKind::Convert(a, Target::Unit(u)) => format!("(in {} {})", sx(a), sx(u)),
            ExprKind::Convert(a, Target::Notation(n)) => format!("(in {} {n:?})", sx(a)),
        }
    }

    fn e(src: &str) -> String {
        match p(src) {
            Ok(Stmt::Expr(e)) => sx(&e),
            Ok(Stmt::Assign { name, value, .. }) => format!("{name}={}", sx(&value)),
            Ok(Stmt::Empty) => "<empty>".into(),
            Err(err) => format!("ERR {:?}", err.kind),
        }
    }

    #[test]
    fn precedence() {
        assert_eq!(e("1 + 2 * 3"), "(Add 1 (Mul 2 3))");
        assert_eq!(e("2 ^ 3 ^ 2"), "(Pow 2 (Pow 3 2))");
        assert_eq!(e("-2^2"), "(Neg (Pow 2 2))");
        assert_eq!(e("2^-1"), "(Pow 2 (Neg 1))");
        assert_eq!(e("(1 + 2) * 3"), "(Mul (Add 1 2) 3)");
        assert_eq!(e("1 | 2 & 3"), "(Or 1 (And 2 3))");
        assert_eq!(e("1 << 2 + 1"), "(Shl 1 (Add 2 1))");
        assert_eq!(e("2 3/5"), "(Add 2 (Div 3 5))");
        assert_eq!(e("-2 3/5"), "(Neg (Add 2 (Div 3 5)))");
        assert_eq!(e("2 3/5 * 2"), "(Mul (Add 2 (Div 3 5)) 2)");
    }

    #[test]
    fn implicit_multiplication() {
        assert_eq!(e("2x"), "(ImplicitMul 2 x)");
        assert_eq!(e("120 km/h"), "(Div (ImplicitMul 120 km) h)");
        assert_eq!(e("2 sin(x)^2"), "(ImplicitMul 2 (Pow sin(x) 2))");
        assert_eq!(e("-40 °C"), "(ImplicitMul (Neg 40) °C)");
        assert_eq!(e("(1+2)(3+4)"), "(ImplicitMul (Add 1 2) (Add 3 4))");
        assert_eq!(e("1/2x"), "(Div 1 (ImplicitMul 2 x))");
    }

    #[test]
    fn percent_vs_modulo() {
        assert_eq!(e("50 + 10%"), "(Add 50 (Percent 10))");
        assert_eq!(e("10 % 3"), "(Mod 10 3)");
        assert_eq!(e("20% of 50"), "(Mul (Percent 20) 50)");
        assert_eq!(e("10 mod 3"), "(Mod 10 3)");
    }

    #[test]
    fn conversions() {
        assert_eq!(
            e("120 km/h in m/s"),
            "(in (Div (ImplicitMul 120 km) h) (Div m s))"
        );
        assert_eq!(e("255 in hex"), "(in 255 Radix(Hex))");
        assert_eq!(e("1 в sci"), "(in 1 Sci)");
        assert_eq!(e("5 in"), "ERR UnexpectedEnd");
    }

    #[test]
    fn postfix_ops() {
        assert_eq!(e("5!"), "(Factorial 5)");
        assert_eq!(e("3²"), "(Pow 3 2)");
        assert_eq!(e("m³"), "(Pow m 3)");
    }

    #[test]
    fn statements() {
        assert_eq!(e("x = 2 + 3"), "x=(Add 2 3)");
        assert_eq!(e("   "), "<empty>");
        assert_eq!(e("// only comment"), "<empty>");
        assert_eq!(e("max(1, 2, 3)"), "max(1,2,3)");
        assert_eq!(e("rand()"), "rand()");
    }

    #[test]
    fn errors_have_spans() {
        let err = p("1 + ").expect_err("must fail");
        assert_eq!(err.kind, ErrorKind::UnexpectedEnd);
        assert_eq!(err.span, 4..4);
        let err = p("(1 + 2").expect_err("must fail");
        assert_eq!(err.kind, ErrorKind::UnclosedParen);
        assert_eq!(err.span, 0..1);
        let err = p("1 @ 2").expect_err("must fail");
        assert_eq!(err.kind, ErrorKind::UnexpectedChar);
        assert_eq!(err.span, 2..3);
        let err = p("1 2").expect_err("must fail");
        assert_eq!(err.kind, ErrorKind::UnexpectedToken);
        assert_eq!(e("sqrt(4"), "ERR UnclosedParen");
    }

    #[test]
    fn number_literals() {
        assert_eq!(parse_number("1_000", Radix::Dec), Some(Decimal::from(1000)));
        assert_eq!(parse_number("1.5e3", Radix::Dec), Some(Decimal::from(1500)));
        assert_eq!(parse_number("FF", Radix::Hex), Some(Decimal::from(255)));
        assert_eq!(parse_number("1e999", Radix::Dec), None);
    }

    #[test]
    fn auto_close_parens_balances_trailing_open_groups() {
        assert_eq!(auto_close_parens("sin(30").as_ref(), "sin(30)");
        assert_eq!(
            auto_close_parens("2 * (3 + (4 + 5").as_ref(),
            "2 * (3 + (4 + 5))"
        );
        assert_eq!(
            auto_close_parens("sin(30 // deg").as_ref(),
            "sin(30) // deg"
        );
        assert!(matches!(
            auto_close_parens("(1 + 2)"),
            std::borrow::Cow::Borrowed(_)
        ));
    }
}
