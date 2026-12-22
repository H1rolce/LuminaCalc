use std::ops::Range;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiMathNodeKind {
    Seq,
    Text,
    SciNum,
    Op,
    Slot,
    Frac,
    MixedFrac,
    Sup,
    Sqrt,
    ParenClosed,
    ParenOpen,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiMathNode {
    pub kind: FfiMathNodeKind,
    pub text: String,
    pub children: Vec<u32>,
    pub byte_pos: u32,
    pub span_start: u32,
    pub span_end: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiMathAst {
    pub nodes: Vec<FfiMathNode>,
    pub root: u32,
}

#[derive(Debug, Clone, PartialEq, Eq)]
enum MathNode {
    Seq {
        items: Vec<MathNode>,
        span: Range<usize>,
    },
    Text {
        text: String,
        span: Range<usize>,
    },
    SciNum {
        mantissa: String,
        mantissa_span: Range<usize>,
        exp_text: String,
        exp_span: Range<usize>,
        span: Range<usize>,
    },
    Op {
        text: String,
        span: Range<usize>,
    },
    Slot {
        byte_pos: usize,
        span: Range<usize>,
    },
    Frac {
        num: Box<MathNode>,
        den: Box<MathNode>,
        span: Range<usize>,
    },
    MixedFrac {
        whole: Box<MathNode>,
        num: Box<MathNode>,
        den: Box<MathNode>,
        span: Range<usize>,
    },
    Sup {
        base: Box<MathNode>,
        exp: Box<MathNode>,
        span: Range<usize>,
    },
    Sqrt {
        inner: Box<MathNode>,
        span: Range<usize>,
    },
    Paren {
        inner: Box<MathNode>,
        closed: bool,
        span: Range<usize>,
    },
}

impl MathNode {
    fn span(&self) -> Range<usize> {
        match self {
            MathNode::Seq { span, .. }
            | MathNode::Text { span, .. }
            | MathNode::SciNum { span, .. }
            | MathNode::Op { span, .. }
            | MathNode::Slot { span, .. }
            | MathNode::Frac { span, .. }
            | MathNode::MixedFrac { span, .. }
            | MathNode::Sup { span, .. }
            | MathNode::Sqrt { span, .. }
            | MathNode::Paren { span, .. } => span.clone(),
        }
    }
}

const MAX_MATH_DEPTH: usize = 48;

pub fn parse_math_ast(src: &str) -> FfiMathAst {
    let tokens = tokenize_math(src);
    let mut p = MathParser {
        toks: &tokens,
        pos: 0,
        src_len: src.len(),
        depth: 0,
    };
    let tree = p.parse_seq(false, 0);
    let mut nodes = Vec::new();
    let root = flatten(&tree, &mut nodes);
    FfiMathAst { nodes, root }
}

fn flatten(node: &MathNode, out: &mut Vec<FfiMathNode>) -> u32 {
    let sp = node.span();
    let span_start = sp.start as u32;
    let span_end = sp.end as u32;
    let record = match node {
        MathNode::Seq { items, .. } => {
            let children = items.iter().map(|c| flatten(c, out)).collect();
            FfiMathNode {
                kind: FfiMathNodeKind::Seq,
                text: String::new(),
                children,
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
        MathNode::Text { text, .. } => FfiMathNode {
            kind: FfiMathNodeKind::Text,
            text: text.clone(),
            children: Vec::new(),
            byte_pos: span_start,
            span_start,
            span_end,
        },
        MathNode::SciNum {
            mantissa,
            mantissa_span,
            exp_text,
            exp_span,
            ..
        } => {
            let m_idx = out.len() as u32;
            out.push(FfiMathNode {
                kind: FfiMathNodeKind::Text,
                text: mantissa.clone(),
                children: Vec::new(),
                byte_pos: mantissa_span.start as u32,
                span_start: mantissa_span.start as u32,
                span_end: mantissa_span.end as u32,
            });
            let e_idx = out.len() as u32;
            out.push(FfiMathNode {
                kind: FfiMathNodeKind::Text,
                text: exp_text.clone(),
                children: Vec::new(),
                byte_pos: exp_span.start as u32,
                span_start: exp_span.start as u32,
                span_end: exp_span.end as u32,
            });
            FfiMathNode {
                kind: FfiMathNodeKind::SciNum,
                text: String::new(),
                children: vec![m_idx, e_idx],
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
        MathNode::Op { text, .. } => FfiMathNode {
            kind: FfiMathNodeKind::Op,
            text: text.clone(),
            children: Vec::new(),
            byte_pos: span_start,
            span_start,
            span_end,
        },
        MathNode::Slot { byte_pos, .. } => FfiMathNode {
            kind: FfiMathNodeKind::Slot,
            text: String::new(),
            children: Vec::new(),
            byte_pos: *byte_pos as u32,
            span_start,
            span_end,
        },
        MathNode::Frac { num, den, .. } => {
            let n = flatten(num, out);
            let d = flatten(den, out);
            FfiMathNode {
                kind: FfiMathNodeKind::Frac,
                text: String::new(),
                children: vec![n, d],
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
        MathNode::MixedFrac {
            whole, num, den, ..
        } => {
            let w = flatten(whole, out);
            let n = flatten(num, out);
            let d = flatten(den, out);
            FfiMathNode {
                kind: FfiMathNodeKind::MixedFrac,
                text: String::new(),
                children: vec![w, n, d],
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
        MathNode::Sup { base, exp, .. } => {
            let b = flatten(base, out);
            let e = flatten(exp, out);
            FfiMathNode {
                kind: FfiMathNodeKind::Sup,
                text: String::new(),
                children: vec![b, e],
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
        MathNode::Sqrt { inner, .. } => {
            let i = flatten(inner, out);
            FfiMathNode {
                kind: FfiMathNodeKind::Sqrt,
                text: String::new(),
                children: vec![i],
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
        MathNode::Paren { inner, closed, .. } => {
            let i = flatten(inner, out);
            FfiMathNode {
                kind: if *closed {
                    FfiMathNodeKind::ParenClosed
                } else {
                    FfiMathNodeKind::ParenOpen
                },
                text: String::new(),
                children: vec![i],
                byte_pos: span_start,
                span_start,
                span_end,
            }
        }
    };
    let idx = out.len() as u32;
    out.push(record);
    idx
}

#[derive(Debug, Clone, PartialEq, Eq)]
enum MTokKind {
    Atom(String),
    SciNum {
        mantissa: String,
        mantissa_span: Range<usize>,
        exp_text: String,
        exp_span: Range<usize>,
    },
    Op(String),
    Slash,
    Caret,
    Sup2,
    Sup3,
    LParen,
    RParen,
    Slot,
    Comma,
}

#[derive(Debug, Clone)]
struct MTok {
    kind: MTokKind,
    span: Range<usize>,
}

fn tokenize_math(src: &str) -> Vec<MTok> {
    let mut out = Vec::new();
    let chars: Vec<(usize, char)> = src.char_indices().collect();
    let mut i = 0;
    while i < chars.len() {
        let (byte_start, c) = chars[i];
        let byte_end = byte_start + c.len_utf8();
        if c.is_whitespace() {
            i += 1;
            continue;
        }
        match c {
            '□' => {
                out.push(MTok {
                    kind: MTokKind::Slot,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '/' => {
                out.push(MTok {
                    kind: MTokKind::Slash,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '÷' => {
                out.push(MTok {
                    kind: MTokKind::Op("÷".into()),
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '^' => {
                out.push(MTok {
                    kind: MTokKind::Caret,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '²' => {
                out.push(MTok {
                    kind: MTokKind::Sup2,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '³' => {
                out.push(MTok {
                    kind: MTokKind::Sup3,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '(' => {
                out.push(MTok {
                    kind: MTokKind::LParen,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            ')' => {
                out.push(MTok {
                    kind: MTokKind::RParen,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            ',' => {
                out.push(MTok {
                    kind: MTokKind::Comma,
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '+' => {
                out.push(MTok {
                    kind: MTokKind::Op("+".into()),
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '-' | '−' => {
                out.push(MTok {
                    kind: MTokKind::Op("−".into()),
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '*' | '×' | '·' => {
                out.push(MTok {
                    kind: MTokKind::Op("×".into()),
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            '%' | '!' => {
                out.push(MTok {
                    kind: MTokKind::Atom(c.to_string()),
                    span: byte_start..byte_end,
                });
                i += 1;
            }
            _ if c.is_ascii_digit() || c == '.' => {
                let mut j = i + 1;
                while j < chars.len()
                    && (chars[j].1.is_ascii_digit() || chars[j].1 == '.' || chars[j].1 == '_')
                {
                    j += 1;
                }
                let mant_end = if j < chars.len() {
                    chars[j].0
                } else {
                    src.len()
                };
                let has_digit = src[byte_start..mant_end]
                    .bytes()
                    .any(|b| b.is_ascii_digit());
                if has_digit && j < chars.len() && matches!(chars[j].1, 'e' | 'E') {
                    let mut k = j + 1;
                    if k < chars.len() && matches!(chars[k].1, '+' | '-') {
                        k += 1;
                    }
                    let exp_digits_start = k;
                    while k < chars.len() && chars[k].1.is_ascii_digit() {
                        k += 1;
                    }
                    if k > exp_digits_start {
                        let exp_start = chars[j + 1].0;
                        let end = if k < chars.len() {
                            chars[k].0
                        } else {
                            src.len()
                        };
                        out.push(MTok {
                            kind: MTokKind::SciNum {
                                mantissa: src[byte_start..mant_end].to_owned(),
                                mantissa_span: byte_start..mant_end,
                                exp_text: src[exp_start..end].to_owned(),
                                exp_span: exp_start..end,
                            },
                            span: byte_start..end,
                        });
                        i = k;
                        continue;
                    }
                }
                out.push(MTok {
                    kind: MTokKind::Atom(src[byte_start..mant_end].to_owned()),
                    span: byte_start..mant_end,
                });
                i = j;
            }
            _ if c.is_alphabetic() || matches!(c, 'π' | 'τ' | 'φ' | '°' | 'µ' | '_') => {
                let mut j = i + 1;
                while j < chars.len() && (chars[j].1.is_alphanumeric() || chars[j].1 == '_') {
                    j += 1;
                }
                let end = if j < chars.len() {
                    chars[j].0
                } else {
                    src.len()
                };
                let word = &src[byte_start..end];
                if word == "mod" {
                    out.push(MTok {
                        kind: MTokKind::Op("mod".into()),
                        span: byte_start..end,
                    });
                } else {
                    let pretty = match word {
                        "pi" => "π",
                        "tau" => "τ",
                        "phi" => "φ",
                        other => other,
                    };
                    out.push(MTok {
                        kind: MTokKind::Atom(pretty.to_owned()),
                        span: byte_start..end,
                    });
                }
                i = j;
            }
            _ => {
                out.push(MTok {
                    kind: MTokKind::Atom(c.to_string()),
                    span: byte_start..byte_end,
                });
                i += 1;
            }
        }
    }
    out
}

struct MathParser<'a> {
    toks: &'a [MTok],
    pos: usize,
    src_len: usize,
    depth: usize,
}

impl MathParser<'_> {
    fn peek(&self) -> Option<&MTok> {
        self.toks.get(self.pos)
    }

    fn bump(&mut self) -> Option<MTok> {
        let t = self.toks.get(self.pos).cloned();
        if t.is_some() {
            self.pos += 1;
        }
        t
    }

    fn parse_seq(&mut self, stop_at_rparen: bool, empty_byte: usize) -> MathNode {
        let mut items = Vec::new();
        while let Some(tok) = self.peek() {
            if stop_at_rparen && tok.kind == MTokKind::RParen {
                break;
            }
            match &tok.kind {
                MTokKind::Op(op) => {
                    let op = op.clone();
                    let span = tok.span.clone();
                    self.bump();
                    items.push(MathNode::Op { text: op, span });
                }
                MTokKind::Comma => {
                    let span = tok.span.clone();
                    self.bump();
                    items.push(MathNode::Op {
                        text: ",".into(),
                        span,
                    });
                }
                _ => {
                    items.push(self.parse_frac());
                }
            }
        }
        match items.len() {
            0 => MathNode::Slot {
                byte_pos: empty_byte,
                span: empty_byte..empty_byte,
            },
            1 => items.pop().unwrap_or(MathNode::Slot {
                byte_pos: empty_byte,
                span: empty_byte..empty_byte,
            }),
            _ => {
                let start = items.first().map_or(empty_byte, |n| n.span().start);
                let end = items.last().map_or(empty_byte, |n| n.span().end);
                MathNode::Seq {
                    items,
                    span: start..end,
                }
            }
        }
    }

    fn parse_frac(&mut self) -> MathNode {
        let mut lhs = self.parse_pow();
        while let Some(tok) = self.peek() {
            if tok.kind != MTokKind::Slash {
                break;
            }
            let slash_end = tok.span.end;
            self.bump();
            let rhs = if matches!(
                self.peek().map(|t| &t.kind),
                None | Some(MTokKind::RParen | MTokKind::Op(_) | MTokKind::Comma)
            ) {
                MathNode::Slot {
                    byte_pos: slash_end,
                    span: slash_end..slash_end,
                }
            } else {
                self.parse_pow()
            };
            let span = lhs.span().start..rhs.span().end;
            let num = unwrap_paren(lhs);
            let den = unwrap_paren(rhs);
            lhs = MathNode::Frac {
                num: Box::new(num),
                den: Box::new(den),
                span,
            };
        }
        lhs
    }

    fn parse_pow(&mut self) -> MathNode {
        let mut base = self.parse_primary();
        while let Some(tok) = self.peek() {
            match tok.kind {
                MTokKind::Sup2 => {
                    let tspan = tok.span.clone();
                    self.bump();
                    let span = base.span().start..tspan.end;
                    base = MathNode::Sup {
                        base: Box::new(base),
                        exp: Box::new(MathNode::Text {
                            text: "2".into(),
                            span: tspan,
                        }),
                        span,
                    };
                }
                MTokKind::Sup3 => {
                    let tspan = tok.span.clone();
                    self.bump();
                    let span = base.span().start..tspan.end;
                    base = MathNode::Sup {
                        base: Box::new(base),
                        exp: Box::new(MathNode::Text {
                            text: "3".into(),
                            span: tspan,
                        }),
                        span,
                    };
                }
                MTokKind::Caret => {
                    let caret_end = tok.span.end;
                    self.bump();
                    let exp = if matches!(
                        self.peek().map(|t| &t.kind),
                        None | Some(MTokKind::RParen | MTokKind::Op(_) | MTokKind::Comma)
                    ) {
                        MathNode::Slot {
                            byte_pos: caret_end,
                            span: caret_end..caret_end,
                        }
                    } else {
                        unwrap_paren(self.parse_primary())
                    };
                    let span = base.span().start..exp.span().end;
                    base = MathNode::Sup {
                        base: Box::new(base),
                        exp: Box::new(exp),
                        span,
                    };
                }
                _ => break,
            }
        }
        base
    }

    fn find_matching_rparen_tok(&self, lparen_idx: usize) -> Option<usize> {
        if self.toks.get(lparen_idx)?.kind != MTokKind::LParen {
            return None;
        }
        let mut depth = 0i32;
        for (idx, tok) in self.toks.iter().enumerate().skip(lparen_idx) {
            match tok.kind {
                MTokKind::LParen => depth += 1,
                MTokKind::RParen => {
                    depth -= 1;
                    if depth == 0 {
                        return Some(idx);
                    }
                }
                _ => {}
            }
        }
        None
    }

    fn try_parse_mixed_frac(&mut self, outer_lparen_span: &Range<usize>) -> Option<MathNode> {
        let whole_lp = self.pos;
        let whole_rp = self.find_matching_rparen_tok(whole_lp)?;
        let plus_idx = whole_rp + 1;
        if !matches!(self.toks.get(plus_idx).map(|t| &t.kind), Some(MTokKind::Op(op)) if op == "+")
        {
            return None;
        }
        let num_lp = plus_idx + 1;
        let num_rp = self.find_matching_rparen_tok(num_lp)?;
        let slash_idx = num_rp + 1;
        if !matches!(
            self.toks.get(slash_idx).map(|t| &t.kind),
            Some(MTokKind::Slash)
        ) {
            return None;
        }
        let den_lp = slash_idx + 1;
        let den_rp = self.find_matching_rparen_tok(den_lp)?;
        let outer_rp = den_rp + 1;
        if !matches!(
            self.toks.get(outer_rp).map(|t| &t.kind),
            Some(MTokKind::RParen)
        ) {
            return None;
        }
        let outer_end = self.toks[outer_rp].span.end;

        self.depth += 1;
        self.pos = whole_lp + 1;
        let whole = self.parse_seq(true, self.toks[whole_lp].span.end);
        self.pos = num_lp + 1;
        let num = self.parse_seq(true, self.toks[num_lp].span.end);
        self.pos = den_lp + 1;
        let den = self.parse_seq(true, self.toks[den_lp].span.end);
        self.depth -= 1;
        self.pos = outer_rp + 1;

        Some(MathNode::MixedFrac {
            whole: Box::new(whole),
            num: Box::new(num),
            den: Box::new(den),
            span: outer_lparen_span.start..outer_end,
        })
    }

    fn parse_primary(&mut self) -> MathNode {
        let Some(tok) = self.bump() else {
            return MathNode::Text {
                text: String::new(),
                span: self.src_len..self.src_len,
            };
        };
        match tok.kind {
            MTokKind::Slot => MathNode::Slot {
                byte_pos: tok.span.start,
                span: tok.span,
            },
            MTokKind::LParen => {
                if self.depth >= MAX_MATH_DEPTH {
                    return MathNode::Text {
                        text: "(".into(),
                        span: tok.span,
                    };
                }
                if let Some(mixed) = self.try_parse_mixed_frac(&tok.span) {
                    return mixed;
                }
                self.depth += 1;
                let inner_start = tok.span.end;
                let inner = self.parse_seq(true, inner_start);
                self.depth -= 1;
                let (end, closed) = if self.peek().is_some_and(|t| t.kind == MTokKind::RParen) {
                    (self.bump().map_or(inner.span().end, |t| t.span.end), true)
                } else {
                    (inner.span().end, false)
                };
                MathNode::Paren {
                    inner: Box::new(inner),
                    closed,
                    span: tok.span.start..end,
                }
            }
            MTokKind::SciNum {
                mantissa,
                mantissa_span,
                exp_text,
                exp_span,
            } => MathNode::SciNum {
                mantissa,
                mantissa_span,
                exp_text,
                exp_span,
                span: tok.span,
            },
            MTokKind::Atom(word) => {
                if word == "sqrt"
                    && self.depth < MAX_MATH_DEPTH
                    && self.peek().is_some_and(|t| t.kind == MTokKind::LParen)
                {
                    let lp = self.bump();
                    let inner_start = lp.map_or(tok.span.end, |t| t.span.end);
                    self.depth += 1;
                    let inner = self.parse_seq(true, inner_start);
                    self.depth -= 1;
                    let end = if self.peek().is_some_and(|t| t.kind == MTokKind::RParen) {
                        self.bump().map_or(inner.span().end, |t| t.span.end)
                    } else {
                        inner.span().end
                    };
                    MathNode::Sqrt {
                        inner: Box::new(inner),
                        span: tok.span.start..end,
                    }
                } else {
                    MathNode::Text {
                        text: word,
                        span: tok.span,
                    }
                }
            }
            MTokKind::Op(op) => MathNode::Op {
                text: op,
                span: tok.span,
            },
            MTokKind::Slash => MathNode::Op {
                text: "/".into(),
                span: tok.span,
            },
            MTokKind::Caret => MathNode::Op {
                text: "^".into(),
                span: tok.span,
            },
            MTokKind::Sup2 => MathNode::Text {
                text: "²".into(),
                span: tok.span,
            },
            MTokKind::Sup3 => MathNode::Text {
                text: "³".into(),
                span: tok.span,
            },
            MTokKind::RParen => MathNode::Text {
                text: ")".into(),
                span: tok.span,
            },
            MTokKind::Comma => MathNode::Op {
                text: ",".into(),
                span: tok.span,
            },
        }
    }
}

fn unwrap_paren(node: MathNode) -> MathNode {
    match node {
        MathNode::Paren { inner, .. } => *inner,
        other => other,
    }
}
