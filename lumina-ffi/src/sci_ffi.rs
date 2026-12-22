use crate::error_i18n::{FfiError, FfiLang, to_ffi_error};
use crate::math_ast::{FfiMathAst, parse_math_ast};
use lumina_core::{
    AngleUnit, CalcError, Env, FormatOptions, Value, auto_close_parens, decimal_to_fraction,
    eval_str,
};
use std::sync::Mutex;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiAngleUnit {
    Deg,
    Rad,
    Grad,
}

impl From<AngleUnit> for FfiAngleUnit {
    fn from(u: AngleUnit) -> Self {
        match u {
            AngleUnit::Deg => FfiAngleUnit::Deg,
            AngleUnit::Rad => FfiAngleUnit::Rad,
            AngleUnit::Grad => FfiAngleUnit::Grad,
        }
    }
}

impl From<FfiAngleUnit> for AngleUnit {
    fn from(u: FfiAngleUnit) -> Self {
        match u {
            FfiAngleUnit::Deg => AngleUnit::Deg,
            FfiAngleUnit::Rad => AngleUnit::Rad,
            FfiAngleUnit::Grad => AngleUnit::Grad,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiDisplayMode {
    Fraction,
    MixedFraction,
    Decimal,
    Engineering,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FfiAfterCommit {
    Replace,
    ChainAns,
    Keep,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiSciHistoryItem {
    pub expr: String,
    pub result_display: String,
    pub result_plain: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiStackedFraction {
    pub sign_negative: bool,
    pub whole: Option<i64>,
    pub num: i64,
    pub den: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum FfiSciEval {
    Empty {
        has_empty_slot: bool,
    },
    Value {
        main_text: String,
        alt_text: Option<String>,
        plain_text: String,
        fraction: Option<FfiStackedFraction>,
    },
    Error {
        err: FfiError,
    },
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiSciSnapshot {
    pub expr: String,
    pub cursor_byte: u32,
    pub math_ast: FfiMathAst,
    pub angle_unit: FfiAngleUnit,
    pub display_mode: FfiDisplayMode,
    pub shift: bool,
    pub hyp: bool,
    pub memory_preview: Option<String>,
    pub committed: bool,
    pub has_empty_slot: bool,
    pub can_undo: bool,
    pub eval: FfiSciEval,
    pub history: Vec<FfiSciHistoryItem>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiSciCommitOutcome {
    pub snapshot: FfiSciSnapshot,
    pub is_error: bool,
    pub history_changed: bool,
}

struct SciEngine {
    expr: String,
    cursor: usize,
    angle_unit: AngleUnit,
    display_mode: FfiDisplayMode,
    shift: bool,
    hyp: bool,
    ans: Option<Value>,
    memory: Option<Value>,
    committed: bool,
    last_eval: Option<Result<Value, CalcError>>,
    history: Vec<FfiSciHistoryItem>,
    prng_state: u64,
    undo_stack: Vec<(String, usize)>,
}

impl SciEngine {
    fn new() -> Self {
        Self {
            expr: String::new(),
            cursor: 0,
            angle_unit: AngleUnit::Deg,
            display_mode: FfiDisplayMode::Fraction,
            shift: false,
            hyp: false,
            ans: None,
            memory: None,
            committed: false,
            last_eval: None,
            history: Vec::new(),
            prng_state: 0x9E37_79B9_7F4A_7C15,
            undo_stack: Vec::new(),
        }
    }

    fn clamp_cursor(&mut self) {
        if self.cursor > self.expr.len() {
            self.cursor = self.expr.len();
        }
        while self.cursor > 0 && !self.expr.is_char_boundary(self.cursor) {
            self.cursor -= 1;
        }
    }

    fn has_empty_slot(&self) -> bool {
        self.expr.contains("()") || self.expr.contains('□')
    }

    fn push_undo(&mut self) {
        if self
            .undo_stack
            .last()
            .is_some_and(|(e, c)| *e == self.expr && *c == self.cursor)
        {
            return;
        }
        if self.undo_stack.len() >= 64 {
            self.undo_stack.remove(0);
        }
        self.undo_stack.push((self.expr.clone(), self.cursor));
    }

    fn build_env(&self) -> Env {
        let mut env = Env {
            angle_unit: self.angle_unit,
            prev: self.ans.clone(),
            ..Env::default()
        };
        if let Some(m) = &self.memory {
            env.vars.insert("M".into(), m.clone());
        }
        env
    }

    fn recompute(&mut self) {
        self.clamp_cursor();
        let trimmed = self.expr.trim();
        if trimmed.is_empty() || self.has_empty_slot() {
            self.last_eval = None;
            return;
        }
        let env = self.build_env();
        let eval_input = if trimmed.ends_with('(') {
            std::borrow::Cow::Borrowed(trimmed)
        } else {
            auto_close_parens(trimmed)
        };
        self.last_eval = Some(eval_str(&eval_input, &env));
    }

    fn enclosing_parens_at(&self, pos: usize) -> Option<(usize, usize)> {
        if pos > self.expr.len() || !self.expr.is_char_boundary(pos) {
            return None;
        }
        let mut depth = 0i32;
        let mut open_pos = None;
        for (b, c) in self.expr[..pos].char_indices().rev() {
            match c {
                ')' => depth += 1,
                '(' => {
                    if depth == 0 {
                        open_pos = Some(b);
                        break;
                    }
                    depth -= 1;
                }
                _ => {}
            }
        }
        let open = open_pos?;
        let close = find_matching_close_paren(&self.expr, open)?;
        Some((open, close))
    }

    fn is_mixed_slot_paren(&self, open: usize, close: usize) -> bool {
        if parse_mixed_frac_at(&self.expr, open).is_some() {
            return true;
        }
        if let Some((parent_open, _)) = self.enclosing_parens_at(open)
            && let Some(mf) = parse_mixed_frac_at(&self.expr, parent_open)
        {
            return (open == mf.whole_open && close == mf.whole_close)
                || (open == mf.num_open && close == mf.num_close)
                || (open == mf.den_open && close == mf.den_close);
        }
        false
    }

    fn enclosing_template(&self) -> Option<TemplateCtx> {
        let mut probe = self.cursor;
        while let Some((open, close)) = self.enclosing_parens_at(probe) {
            if let Some((parent_open, _)) = self.enclosing_parens_at(open)
                && let Some(mf) = parse_mixed_frac_at(&self.expr, parent_open)
            {
                if open == mf.whole_open && close == mf.whole_close {
                    return Some(TemplateCtx::Mixed {
                        mf,
                        part: MixedPart::Whole,
                    });
                }
                if open == mf.num_open && close == mf.num_close {
                    return Some(TemplateCtx::Mixed {
                        mf,
                        part: MixedPart::Num,
                    });
                }
                if open == mf.den_open && close == mf.den_close {
                    return Some(TemplateCtx::Mixed {
                        mf,
                        part: MixedPart::Den,
                    });
                }
            }
            if let Some(mf) = parse_mixed_frac_at(&self.expr, open) {
                return Some(TemplateCtx::MixedOuter(mf));
            }
            let is_num = self.expr[close..].starts_with(")/(");
            let is_den = open >= 2 && self.expr[..open + 1].ends_with(")/(");
            if is_num || is_den {
                return Some(TemplateCtx::Simple {
                    open,
                    close,
                    is_num,
                });
            }
            probe = open;
        }
        None
    }

    fn in_template_slot(&self) -> bool {
        self.enclosing_template().is_some()
    }

    fn insert_token_mode(&mut self, token: &str, mode: FfiAfterCommit) {
        self.push_undo();
        if self.committed {
            match mode {
                FfiAfterCommit::Replace => {
                    self.expr.clear();
                    self.cursor = 0;
                }
                FfiAfterCommit::ChainAns if self.ans.is_some() => {
                    self.expr.clear();
                    self.expr.push_str("Ans");
                    self.cursor = self.expr.len();
                }
                FfiAfterCommit::ChainAns | FfiAfterCommit::Keep => {}
            }
        }
        self.committed = false;
        self.clamp_cursor();

        let unclosed_parens = token
            .bytes()
            .filter(|&b| b == b'(')
            .count()
            .saturating_sub(token.bytes().filter(|&b| b == b')').count());

        if (token == "-" || token == "−")
            && let Some(TemplateCtx::Mixed {
                mf,
                part: MixedPart::Whole,
            }) = self.enclosing_template()
            && self.cursor == mf.whole_open + 1
        {
            self.expr.insert(mf.outer_open, '-');
            self.cursor += 1;
            self.shift = false;
            self.recompute();
            return;
        }

        if !token.is_empty()
            && token.chars().all(|c| c.is_ascii_digit())
            && !matches!(
                self.enclosing_template(),
                Some(TemplateCtx::Mixed { mf, .. } | TemplateCtx::MixedOuter(mf)) if self.cursor == mf.num_open
            )
            && let Some((num_open, _num_close, _den_open, den_close)) =
                parse_simple_frac_at(&self.expr, self.cursor)
        {
            let prev_ch = self.expr[..num_open].chars().next_back();
            let standalone = prev_ch.is_none()
                || matches!(
                    prev_ch,
                    Some(' ' | '(' | ',' | '+' | '-' | '−' | '*' | '×' | '÷' | '^')
                );
            if standalone {
                let frac_str = self.expr[num_open..=den_close].to_owned();
                let replacement = format!("(({token}) + {frac_str})");
                self.expr.replace_range(num_open..=den_close, &replacement);
                self.cursor = num_open + 2 + token.len();
                self.shift = false;
                self.recompute();
                return;
            }
        }

        if unclosed_parens > 0 && self.in_template_slot() {
            let mut balanced = String::with_capacity(token.len() + unclosed_parens);
            balanced.push_str(token);
            for _ in 0..unclosed_parens {
                balanced.push(')');
            }
            self.expr.insert_str(self.cursor, &balanced);
            self.cursor += token.len();
        } else {
            self.expr.insert_str(self.cursor, token);
            self.cursor += token.len();
        }
        self.shift = false;
        self.recompute();
    }

    fn operand_start_before_cursor(&self) -> Option<usize> {
        let before = &self.expr[..self.cursor];
        let trimmed_end = before.trim_end().len();
        if trimmed_end == 0 {
            return None;
        }
        let slice = &before[..trimmed_end];
        let last = slice.chars().next_back()?;

        if last == ')' {
            let b = find_matching_open_paren(slice, slice.len() - 1)?;
            let mut start = b;
            for (fb, fc) in slice[..b].char_indices().rev() {
                if fc.is_alphanumeric() || fc == '_' {
                    start = fb;
                } else {
                    break;
                }
            }
            return Some(start);
        }

        if last.is_alphanumeric() || matches!(last, '.' | '_' | 'π' | 'τ' | 'φ' | '²' | '³' | '!')
        {
            let mut start = trimmed_end;
            for (b, c) in slice.char_indices().rev() {
                if c.is_alphanumeric() || matches!(c, '.' | '_' | 'π' | 'τ' | 'φ' | '²' | '³' | '!')
                {
                    start = b;
                } else {
                    break;
                }
            }
            if slice[start..trimmed_end]
                .bytes()
                .all(|b| b.is_ascii_digit())
                && start >= 2
                && matches!(slice.as_bytes()[start - 1], b'+' | b'-')
                && matches!(slice.as_bytes()[start - 2], b'e' | b'E')
            {
                let e_idx = start - 2;
                let mut m_start = e_idx;
                for (b, c) in slice[..e_idx].char_indices().rev() {
                    if c.is_ascii_digit() || c == '.' || c == '_' {
                        m_start = b;
                    } else {
                        break;
                    }
                }
                let prev_ok = slice[..m_start]
                    .chars()
                    .next_back()
                    .is_none_or(|c| !c.is_alphabetic() && c != '_');
                if prev_ok && slice[m_start..e_idx].bytes().any(|b| b.is_ascii_digit()) {
                    start = m_start;
                }
            }
            return Some(start);
        }
        None
    }

    fn insert_fraction(&mut self, mixed: bool) {
        self.push_undo();
        if self.committed {
            self.expr.clear();
            self.cursor = 0;
            self.committed = false;
        }
        self.shift = false;
        self.clamp_cursor();

        if mixed {
            if let Some(op_start) = self.operand_start_before_cursor() {
                let trimmed_end = self.expr[..self.cursor].trim_end().len();
                let operand = self.expr[op_start..trimmed_end].to_owned();
                let (prefix, whole, suffix) =
                    split_mixed_whole_sign(&operand, &self.expr[..op_start]);
                let replacement = format!("{prefix}(({whole}) + ()/()){suffix}");
                let num_cursor = op_start + prefix.len() + 2 + whole.len() + 5;
                self.expr.replace_range(op_start..self.cursor, &replacement);
                self.cursor = num_cursor;
            } else {
                self.expr.insert_str(self.cursor, "(() + ()/())");
                self.cursor += 2;
            }
            self.recompute();
            return;
        }

        if let Some(op_start) = self.operand_start_before_cursor() {
            let trimmed_end = self.expr[..self.cursor].trim_end().len();
            let operand = self.expr[op_start..trimmed_end].to_owned();
            let replacement = format!("({operand})/()");
            let den_cursor = op_start + replacement.len() - 1;
            self.expr.replace_range(op_start..self.cursor, &replacement);
            self.cursor = den_cursor;
        } else {
            self.expr.insert_str(self.cursor, "()/()");
            self.cursor += 1;
        }
        self.recompute();
    }

    fn insert_open_paren(&mut self) {
        self.push_undo();
        if self.committed {
            self.expr.clear();
            self.cursor = 0;
        }
        self.committed = false;
        self.shift = false;
        self.clamp_cursor();

        if self.in_template_slot() {
            self.expr.insert_str(self.cursor, "()");
            self.cursor += 1;
        } else {
            self.expr.insert(self.cursor, '(');
            self.cursor += 1;
        }
        self.recompute();
    }

    fn insert_close_paren(&mut self) {
        self.clamp_cursor();
        self.committed = false;
        self.shift = false;

        if self.expr[self.cursor..].starts_with(')')
            && let Some((open, close)) = self.enclosing_parens_at(self.cursor)
            && close == self.cursor
        {
            let is_template_delim = self.expr[close..].starts_with(")/(")
                || (open >= 2 && self.expr[..open + 1].ends_with(")/("))
                || self.is_mixed_slot_paren(open, close);
            if !is_template_delim {
                self.cursor += 1;
                self.recompute();
                return;
            }
        }

        let mut depth = 0i32;
        for ch in self.expr[..self.cursor].chars() {
            match ch {
                '(' => depth += 1,
                ')' => depth = (depth - 1).max(0),
                _ => {}
            }
        }
        let min_depth = match self.enclosing_template() {
            Some(TemplateCtx::Mixed { .. }) => 2,
            Some(TemplateCtx::MixedOuter(_) | TemplateCtx::Simple { .. }) => 1,
            None => 0,
        };
        if depth > min_depth {
            self.push_undo();
            self.expr.insert(self.cursor, ')');
            self.cursor += 1;
            self.recompute();
        }
    }

    fn backspace(&mut self) {
        self.clamp_cursor();
        self.committed = false;
        self.shift = false;

        if self.cursor == 0 {
            return;
        }
        self.push_undo();

        if self.cursor >= 2
            && self.expr[..self.cursor].ends_with(')')
            && let Some(outer_open) = find_matching_open_paren(&self.expr, self.cursor - 1)
            && let Some(mf) = parse_mixed_frac_at(&self.expr, outer_open)
            && mf.outer_close + 1 == self.cursor
        {
            self.cursor = mf.den_close;
            if mf.den_open + 1 == mf.den_close {
                self.backspace();
            } else if let Some((prev_b, _)) = self.expr[..self.cursor].char_indices().next_back() {
                self.expr.replace_range(prev_b..self.cursor, "");
                self.cursor = prev_b;
                self.recompute();
            }
            return;
        }

        if let Some(TemplateCtx::Mixed { mf, part }) = self.enclosing_template() {
            let whole_empty = mf.whole_open + 1 == mf.whole_close;
            let num_empty = mf.num_open + 1 == mf.num_close;
            let den_empty = mf.den_open + 1 == mf.den_close;
            match part {
                MixedPart::Whole if self.cursor == mf.whole_open + 1 => {
                    if whole_empty {
                        if num_empty && den_empty {
                            self.expr.replace_range(mf.outer_open..=mf.outer_close, "");
                            self.cursor = mf.outer_open;
                        } else {
                            let frac_only = self.expr[mf.num_open..=mf.den_close].to_owned();
                            self.expr
                                .replace_range(mf.outer_open..=mf.outer_close, &frac_only);
                            self.cursor = mf.outer_open;
                        }
                        self.recompute();
                    } else {
                        self.cursor = mf.outer_open;
                    }
                    return;
                }
                MixedPart::Num if self.cursor == mf.num_open + 1 => {
                    if num_empty && den_empty {
                        let whole_inner = self.expr[mf.whole_open + 1..mf.whole_close].to_owned();
                        let new_cursor = mf.outer_open + whole_inner.len();
                        self.expr
                            .replace_range(mf.outer_open..=mf.outer_close, &whole_inner);
                        self.cursor = new_cursor;
                        self.recompute();
                    } else {
                        self.cursor = mf.whole_close;
                    }
                    return;
                }
                MixedPart::Den if self.cursor == mf.den_open + 1 => {
                    if num_empty && den_empty {
                        let whole_inner = self.expr[mf.whole_open + 1..mf.whole_close].to_owned();
                        let new_cursor = mf.outer_open + whole_inner.len();
                        self.expr
                            .replace_range(mf.outer_open..=mf.outer_close, &whole_inner);
                        self.cursor = new_cursor;
                        self.recompute();
                    } else {
                        self.cursor = mf.num_close;
                    }
                    return;
                }
                _ => {}
            }
        }

        if self.expr[..self.cursor].ends_with('(') && self.expr[self.cursor..].starts_with(")/()") {
            self.expr
                .replace_range(self.cursor - 1..self.cursor + 4, "");
            self.cursor -= 1;
            self.recompute();
            return;
        }

        if self.cursor >= 3
            && self.expr[..self.cursor].ends_with(")/(")
            && self.expr[self.cursor..].starts_with(')')
        {
            let num_close = self.cursor - 3;
            if let Some(open) = find_matching_open_paren(&self.expr, num_close) {
                let inner = self.expr[open + 1..num_close].to_owned();
                let new_cursor = open + inner.len();
                self.expr.replace_range(open..=self.cursor, &inner);
                self.cursor = new_cursor;
                self.recompute();
                return;
            }
        }

        if self.cursor >= 1
            && self.expr[..self.cursor].ends_with('(')
            && self.expr[self.cursor..].starts_with(')')
        {
            let del_len = smart_token_len_before(&self.expr[..self.cursor]).max(1);
            let start = self.cursor.saturating_sub(del_len);
            if self.expr.is_char_boundary(start) {
                self.expr.replace_range(start..self.cursor + 1, "");
                self.cursor = start;
                self.recompute();
                return;
            }
        }

        if self.expr[..self.cursor].ends_with(')') {
            let close = self.cursor - 1;
            if let Some(open) = find_matching_open_paren(&self.expr, close)
                && open >= 2
                && self.expr[..open + 1].ends_with(")/(")
            {
                self.cursor = close;
                if close == open + 1 {
                    self.backspace();
                } else if let Some((prev_b, _)) =
                    self.expr[..self.cursor].char_indices().next_back()
                {
                    self.expr.replace_range(prev_b..self.cursor, "");
                    self.cursor = prev_b;
                    self.recompute();
                }
                return;
            }
        }

        let del_len = smart_token_len_before(&self.expr[..self.cursor]);
        if del_len > 0 && del_len <= self.cursor {
            let start = self.cursor - del_len;
            if self.expr.is_char_boundary(start) {
                self.expr.replace_range(start..self.cursor, "");
                self.cursor = start;
                self.recompute();
            }
        }
    }

    fn move_left(&mut self) {
        self.clamp_cursor();
        self.committed = false;
        if self.cursor >= 2
            && self.expr[..self.cursor].ends_with(')')
            && let Some(outer_open) = find_matching_open_paren(&self.expr, self.cursor - 1)
            && let Some(mf) = parse_mixed_frac_at(&self.expr, outer_open)
            && mf.outer_close + 1 == self.cursor
        {
            self.cursor = mf.den_close;
            return;
        }
        if let Some(TemplateCtx::Mixed { mf, part }) = self.enclosing_template() {
            match part {
                MixedPart::Den if self.cursor == mf.den_open + 1 => {
                    self.cursor = mf.num_close;
                    return;
                }
                MixedPart::Num if self.cursor == mf.num_open + 1 => {
                    self.cursor = mf.whole_close;
                    return;
                }
                MixedPart::Whole if self.cursor == mf.whole_open + 1 => {
                    self.cursor = mf.outer_open;
                    return;
                }
                _ => {}
            }
        }
        if self.expr[..self.cursor].ends_with(")/(") {
            self.cursor -= 3;
            return;
        }
        if let Some((b, _)) = self.expr[..self.cursor].char_indices().next_back() {
            self.cursor = b;
        }
    }

    fn move_right(&mut self) {
        self.clamp_cursor();
        self.committed = false;
        if let Some(mf) = parse_mixed_frac_at(&self.expr, self.cursor) {
            self.cursor = mf.whole_open + 1;
            return;
        }
        if let Some(TemplateCtx::Mixed { mf, part }) = self.enclosing_template() {
            match part {
                MixedPart::Whole if self.cursor == mf.whole_close => {
                    self.cursor = mf.num_open + 1;
                    return;
                }
                MixedPart::Num if self.cursor == mf.num_close => {
                    self.cursor = mf.den_open + 1;
                    return;
                }
                MixedPart::Den if self.cursor == mf.den_close => {
                    self.cursor = mf.outer_close + 1;
                    return;
                }
                _ => {}
            }
        }
        if self.expr[self.cursor..].starts_with(")/(") {
            self.cursor += 3;
            return;
        }
        if let Some(ch) = self.expr[self.cursor..].chars().next() {
            self.cursor += ch.len_utf8();
        }
    }

    fn jump_down(&mut self) -> bool {
        self.clamp_cursor();
        self.committed = false;
        match self.enclosing_template() {
            Some(TemplateCtx::Mixed { mf, part }) => {
                self.cursor = match part {
                    MixedPart::Whole => mf.num_close,
                    MixedPart::Num => mf.den_close,
                    MixedPart::Den => (mf.outer_close + 1).min(self.expr.len()),
                };
                self.clamp_cursor();
                return true;
            }
            Some(TemplateCtx::MixedOuter(mf)) => {
                self.cursor = (mf.outer_close + 1).min(self.expr.len());
                self.clamp_cursor();
                return true;
            }
            Some(TemplateCtx::Simple {
                open,
                close,
                is_num,
            }) => {
                if is_num {
                    let den_open = close + 2;
                    if let Some(den_close) = find_matching_close_paren(&self.expr, den_open) {
                        self.cursor = den_close;
                        return true;
                    }
                    self.cursor = (close + 3).min(self.expr.len());
                    self.clamp_cursor();
                    return true;
                }
                if open >= 2 && self.expr[..open + 1].ends_with(")/(") {
                    self.cursor = (close + 1).min(self.expr.len());
                    self.clamp_cursor();
                    return true;
                }
            }
            None => {}
        }
        if let Some(rel) = self.expr[self.cursor..].find("()") {
            self.cursor += rel + 1;
            self.clamp_cursor();
            return true;
        }
        false
    }

    fn jump_up(&mut self) -> bool {
        self.clamp_cursor();
        self.committed = false;
        match self.enclosing_template() {
            Some(TemplateCtx::Mixed {
                mf,
                part: MixedPart::Den,
            }) => {
                self.cursor = mf.num_close;
                self.clamp_cursor();
                return true;
            }
            Some(TemplateCtx::Mixed {
                mf,
                part: MixedPart::Num,
            }) => {
                self.cursor = mf.whole_close;
                self.clamp_cursor();
                return true;
            }
            Some(TemplateCtx::Simple {
                open,
                is_num: false,
                ..
            }) if open >= 2 && self.expr[..open + 1].ends_with(")/(") => {
                self.cursor = open - 2;
                self.clamp_cursor();
                return true;
            }
            _ => {}
        }
        false
    }

    fn next_random(&mut self) -> String {
        let mut x = self.prng_state;
        x ^= x >> 12;
        x ^= x << 25;
        x ^= x >> 27;
        self.prng_state = x;
        let v = (x.wrapping_mul(0x2545_F491_4F6C_DD1D) >> 11) as f64 / ((1u64 << 53) as f64);
        format!("{v:.4}")
    }

    fn format_value_text(&self, val: &Value, precision: u32) -> (String, Option<String>) {
        let prec = precision.clamp(1, 15);
        let opts = FormatOptions {
            precision: prec,
            grouping: Some(' '),
        };
        let dec = val.display(&opts);
        if !val.is_dimensionless() {
            return (dec, None);
        }
        let allow_frac = !val.is_approx();
        match self.display_mode {
            FfiDisplayMode::Fraction => {
                if allow_frac && let Some((num, den)) = decimal_to_fraction(val.si, 10_000) {
                    let prefix = if is_exact_fraction_decimal(val, num, den, &dec, prec) {
                        "="
                    } else {
                        "≈"
                    };
                    (format!("{num}/{den}"), Some(format!("{prefix} {dec}")))
                } else {
                    (dec, None)
                }
            }
            FfiDisplayMode::MixedFraction => {
                if allow_frac && let Some((num, den)) = decimal_to_fraction(val.si, 10_000) {
                    let sign = if num < 0 { "-" } else { "" };
                    let (an, ad) = (num.unsigned_abs(), den.unsigned_abs());
                    let txt = if an > ad {
                        format!("{sign}{} {}/{}", an / ad, an % ad, ad)
                    } else {
                        format!("{num}/{den}")
                    };
                    let prefix = if is_exact_fraction_decimal(val, num, den, &dec, prec) {
                        "="
                    } else {
                        "≈"
                    };
                    (txt, Some(format!("{prefix} {dec}")))
                } else {
                    (dec, None)
                }
            }
            FfiDisplayMode::Decimal => {
                let alt = if allow_frac {
                    decimal_to_fraction(val.si, 10_000).map(|(n, d)| format!("= {n}/{d}"))
                } else {
                    None
                };
                (dec, alt)
            }
            FfiDisplayMode::Engineering => {
                let eng = val.format_engineering_value(prec.min(8));
                (eng, Some(format!("= {dec}")))
            }
        }
    }

    fn snapshot(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let prec = precision.clamp(1, 15);
        let eval = match &self.last_eval {
            Some(Ok(val)) => {
                let (main_text, alt_text) = self.format_value_text(val, prec);
                let plain_text = val.plain(prec);
                let fraction = if val.is_dimensionless()
                    && !val.is_approx()
                    && matches!(
                        self.display_mode,
                        FfiDisplayMode::Fraction | FfiDisplayMode::MixedFraction
                    ) {
                    decimal_to_fraction(val.si, 10_000).map(|(num, den)| {
                        let sign_negative = num < 0;
                        let an = num.unsigned_abs() as i64;
                        let ad = den.unsigned_abs() as i64;
                        if self.display_mode == FfiDisplayMode::MixedFraction && an > ad {
                            FfiStackedFraction {
                                sign_negative,
                                whole: Some(an / ad),
                                num: an % ad,
                                den: ad,
                            }
                        } else {
                            FfiStackedFraction {
                                sign_negative,
                                whole: None,
                                num: an,
                                den: ad,
                            }
                        }
                    })
                } else {
                    None
                };
                FfiSciEval::Value {
                    main_text,
                    alt_text,
                    plain_text,
                    fraction,
                }
            }
            Some(Err(err)) => FfiSciEval::Error {
                err: to_ffi_error(&self.expr, err, lang),
            },
            None => FfiSciEval::Empty {
                has_empty_slot: self.has_empty_slot(),
            },
        };

        FfiSciSnapshot {
            expr: self.expr.clone(),
            cursor_byte: self.cursor as u32,
            math_ast: parse_math_ast(&self.expr),
            angle_unit: self.angle_unit.into(),
            display_mode: self.display_mode,
            shift: self.shift,
            hyp: self.hyp,
            memory_preview: self.memory.as_ref().map(|m| m.plain(6)),
            committed: self.committed,
            has_empty_slot: self.has_empty_slot(),
            can_undo: !self.undo_stack.is_empty(),
            eval,
            history: self.history.clone(),
        }
    }
}

#[derive(uniffi::Object)]
pub struct ScientificSession {
    inner: Mutex<SciEngine>,
}

#[uniffi::export]
impl ScientificSession {
    #[uniffi::constructor]
    pub fn new() -> Self {
        Self {
            inner: Mutex::new(SciEngine::new()),
        }
    }

    pub fn snapshot(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.snapshot(precision, lang)
    }

    pub fn restore_state(
        &self,
        history: Vec<FfiSciHistoryItem>,
        angle_unit: FfiAngleUnit,
        precision: u32,
        lang: FfiLang,
    ) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.history = history.into_iter().take(40).collect();
        eng.angle_unit = angle_unit.into();
        eng.recompute();
        eng.snapshot(precision, lang)
    }

    pub fn insert_token(
        &self,
        token: String,
        after_commit: FfiAfterCommit,
        precision: u32,
        lang: FfiLang,
    ) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.insert_token_mode(&token, after_commit);
        eng.snapshot(precision, lang)
    }

    pub fn insert_hyp_token(
        &self,
        token: String,
        after_commit: FfiAfterCommit,
        precision: u32,
        lang: FfiLang,
    ) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.insert_token_mode(&token, after_commit);
        eng.hyp = false;
        eng.snapshot(precision, lang)
    }

    pub fn insert_open_paren(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.insert_open_paren();
        eng.snapshot(precision, lang)
    }

    pub fn insert_close_paren(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.insert_close_paren();
        eng.snapshot(precision, lang)
    }

    pub fn insert_fraction(&self, mixed: bool, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.insert_fraction(mixed);
        eng.snapshot(precision, lang)
    }

    pub fn insert_random(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let r = eng.next_random();
        eng.insert_token_mode(&r, FfiAfterCommit::Replace);
        eng.snapshot(precision, lang)
    }

    pub fn backspace(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.backspace();
        eng.snapshot(precision, lang)
    }

    pub fn clear_all(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        if !eng.expr.is_empty() {
            eng.push_undo();
        }
        eng.expr.clear();
        eng.cursor = 0;
        eng.committed = false;
        eng.shift = false;
        eng.hyp = false;
        eng.last_eval = None;
        eng.snapshot(precision, lang)
    }

    pub fn evaluate_commit(&self, precision: u32, lang: FfiLang) -> FfiSciCommitOutcome {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let prec = precision.clamp(1, 15);
        eng.clamp_cursor();
        let trimmed = eng.expr.trim();
        if !trimmed.is_empty() && !eng.has_empty_slot() {
            let closed = auto_close_parens(trimmed);
            if matches!(closed, std::borrow::Cow::Owned(_)) {
                let env = eng.build_env();
                if eval_str(&closed, &env).is_ok() {
                    eng.expr = closed.into_owned();
                    eng.cursor = eng.expr.len();
                }
            }
        }
        eng.shift = false;
        eng.recompute();

        let mut is_error = false;
        let mut history_changed = false;
        match &eng.last_eval {
            Some(Ok(val)) => {
                let val = val.clone();
                let (shown, _) = eng.format_value_text(&val, prec);
                let plain = val.plain(prec);
                let expr_clean = eng.expr.trim().to_owned();
                if !expr_clean.is_empty() {
                    let dup = eng
                        .history
                        .first()
                        .is_some_and(|h| h.expr == expr_clean && h.result_plain == plain);
                    if !dup {
                        eng.history.insert(
                            0,
                            FfiSciHistoryItem {
                                expr: expr_clean,
                                result_display: shown,
                                result_plain: plain,
                            },
                        );
                        eng.history.truncate(40);
                        history_changed = true;
                    }
                }
                eng.ans = Some(val);
                eng.committed = true;
                eng.cursor = eng.expr.len();
            }
            Some(Err(_)) => {
                is_error = true;
            }
            None => {
                if eng.has_empty_slot() {
                    is_error = true;
                }
            }
        }
        let snapshot = eng.snapshot(prec, lang);
        FfiSciCommitOutcome {
            snapshot,
            is_error,
            history_changed,
        }
    }

    pub fn toggle_shift(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.shift = !eng.shift;
        eng.snapshot(precision, lang)
    }

    pub fn toggle_hyp(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.hyp = !eng.hyp;
        eng.snapshot(precision, lang)
    }

    pub fn cycle_angle_unit(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.angle_unit = eng.angle_unit.next();
        eng.recompute();
        eng.snapshot(precision, lang)
    }

    pub fn toggle_sd(&self, mixed_toggle: bool, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let use_mixed = mixed_toggle || std::mem::take(&mut eng.shift);
        if use_mixed {
            eng.display_mode = if eng.display_mode == FfiDisplayMode::MixedFraction {
                FfiDisplayMode::Fraction
            } else {
                FfiDisplayMode::MixedFraction
            };
        } else {
            eng.display_mode = match eng.display_mode {
                FfiDisplayMode::Fraction | FfiDisplayMode::MixedFraction => FfiDisplayMode::Decimal,
                FfiDisplayMode::Decimal | FfiDisplayMode::Engineering => FfiDisplayMode::Fraction,
            };
        }
        eng.snapshot(precision, lang)
    }

    pub fn cycle_display_mode(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.display_mode = match eng.display_mode {
            FfiDisplayMode::Fraction => FfiDisplayMode::MixedFraction,
            FfiDisplayMode::MixedFraction => FfiDisplayMode::Decimal,
            FfiDisplayMode::Decimal => FfiDisplayMode::Engineering,
            FfiDisplayMode::Engineering => FfiDisplayMode::Fraction,
        };
        eng.snapshot(precision, lang)
    }

    pub fn toggle_engineering(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.display_mode = if eng.display_mode == FfiDisplayMode::Engineering {
            FfiDisplayMode::Decimal
        } else {
            FfiDisplayMode::Engineering
        };
        eng.snapshot(precision, lang)
    }

    pub fn mem_clear(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.memory = None;
        eng.shift = false;
        eng.recompute();
        eng.snapshot(precision, lang)
    }

    pub fn mem_store(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.shift = false;
        eng.recompute();
        if let Some(Ok(v)) = &eng.last_eval {
            eng.memory = Some(v.clone());
        }
        eng.snapshot(precision, lang)
    }

    pub fn mem_add(&self, sign: i8, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.shift = false;
        eng.recompute();
        if let Some(Ok(val)) = &eng.last_eval {
            let mut v = val.clone();
            if sign < 0 {
                v.negate();
            }
            match &mut eng.memory {
                Some(m) if m.dim == v.dim => {
                    if m.is_approx() || v.is_approx() {
                        let sum = m.to_f64() + v.to_f64();
                        if sum.is_finite() {
                            let updated = Value::num_f64(sum);
                            m.si = updated.si;
                            m.approx_f64 = updated.approx_f64;
                        }
                    } else if let Some(sum) = m.si.checked_add(v.si) {
                        m.si = sum;
                    }
                }
                _ => {
                    eng.memory = Some(v);
                }
            }
        }
        eng.snapshot(precision, lang)
    }

    pub fn move_left(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.move_left();
        eng.snapshot(precision, lang)
    }

    pub fn move_right(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.move_right();
        eng.snapshot(precision, lang)
    }

    pub fn jump_up(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.jump_up();
        eng.snapshot(precision, lang)
    }

    pub fn jump_down(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.jump_down();
        eng.snapshot(precision, lang)
    }

    pub fn set_cursor_byte(&self, byte_pos: u32, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.cursor = byte_pos as usize;
        eng.clamp_cursor();
        eng.committed = false;
        eng.snapshot(precision, lang)
    }

    pub fn undo(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        if let Some((expr, cursor)) = eng.undo_stack.pop() {
            eng.expr = expr;
            eng.cursor = cursor;
            eng.clamp_cursor();
            eng.committed = false;
            eng.recompute();
        }
        eng.snapshot(precision, lang)
    }

    pub fn recall_history(&self, index: u32, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(item) = eng.history.get(index as usize).cloned() {
            eng.push_undo();
            eng.expr = item.expr;
            eng.cursor = eng.expr.len();
            eng.committed = false;
            eng.recompute();
        }
        eng.snapshot(precision, lang)
    }

    pub fn clear_history(&self, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        eng.history.clear();
        eng.snapshot(precision, lang)
    }

    pub fn paste_text(&self, raw: String, precision: u32, lang: FfiLang) -> FfiSciSnapshot {
        let mut eng = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let cleaned: String = raw.chars().filter(|c| !c.is_control()).collect();
        if !cleaned.is_empty() {
            eng.insert_token_mode(&cleaned, FfiAfterCommit::Replace);
        }
        eng.snapshot(precision, lang)
    }
}

impl Default for ScientificSession {
    fn default() -> Self {
        Self::new()
    }
}

fn is_exact_fraction_decimal(val: &Value, num: i64, den: i64, dec: &str, precision: u32) -> bool {
    if den <= 0 || dec.contains('e') || dec.contains('E') {
        return false;
    }
    let norm = val.si.normalize();
    let scale = norm.scale();
    if scale > precision {
        return false;
    }
    let Some(pow10) = 10i128.checked_pow(scale) else {
        return false;
    };
    let lhs = norm.mantissa().checked_mul(den as i128);
    let rhs = (num as i128).checked_mul(pow10);
    lhs.is_some() && lhs == rhs
}

fn smart_token_len_before(before: &str) -> usize {
    const FIXED: &[&str] = &[
        " * 10^", "^(-1)", " mod ", "^(1/", "10^(", " + ", " - ", " * ", " / ", " ÷ ", ", ",
    ];
    for tok in FIXED {
        if before.ends_with(tok) {
            return tok.len();
        }
    }

    if let Some(stem) = before.strip_suffix('(') {
        let mut start = stem.len();
        for (b, c) in stem.char_indices().rev() {
            if c.is_alphanumeric() || c == '_' {
                start = b;
            } else {
                break;
            }
        }
        let lead_digits = stem[start..]
            .bytes()
            .take_while(|b| b.is_ascii_digit())
            .count();
        let name_start = start + lead_digits;
        let name = &stem[name_start..];
        if !name.is_empty() && lumina_core::eval::function(name).is_some() {
            return before.len() - name_start;
        }
    }

    const ATOMIC_IDENTS: &[&str] = &["Ans", "ans", "ANS", "tau", "phi", "pi"];
    for ident in ATOMIC_IDENTS {
        if let Some(prefix) = before.strip_suffix(ident) {
            let boundary_ok = prefix
                .chars()
                .next_back()
                .is_none_or(|c| !c.is_alphabetic() && c != '_');
            if boundary_ok {
                return ident.len();
            }
        }
    }

    before.chars().next_back().map_or(0, char::len_utf8)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
struct MixedFracSpan {
    outer_open: usize,
    whole_open: usize,
    whole_close: usize,
    num_open: usize,
    num_close: usize,
    den_open: usize,
    den_close: usize,
    outer_close: usize,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum MixedPart {
    Whole,
    Num,
    Den,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum TemplateCtx {
    Mixed {
        mf: MixedFracSpan,
        part: MixedPart,
    },
    MixedOuter(MixedFracSpan),
    Simple {
        open: usize,
        close: usize,
        is_num: bool,
    },
}

fn find_matching_close_paren(s: &str, open_byte: usize) -> Option<usize> {
    let tail = s.get(open_byte..)?;
    if !tail.starts_with('(') {
        return None;
    }
    let mut depth = 0i32;
    for (rel, c) in tail.char_indices() {
        match c {
            '(' => depth += 1,
            ')' => {
                depth -= 1;
                if depth == 0 {
                    return Some(open_byte + rel);
                }
            }
            _ => {}
        }
    }
    None
}

fn parse_mixed_frac_at(s: &str, outer_open: usize) -> Option<MixedFracSpan> {
    if !s.get(outer_open..)?.starts_with("((") {
        return None;
    }
    let whole_open = outer_open + 1;
    let whole_close = find_matching_close_paren(s, whole_open)?;
    if !s.get(whole_close..)?.starts_with(") + (") {
        return None;
    }
    let num_open = whole_close + 4;
    let num_close = find_matching_close_paren(s, num_open)?;
    if !s.get(num_close..)?.starts_with(")/(") {
        return None;
    }
    let den_open = num_close + 2;
    let den_close = find_matching_close_paren(s, den_open)?;
    let outer_close = den_close + 1;
    if s.as_bytes().get(outer_close) != Some(&b')') {
        return None;
    }
    Some(MixedFracSpan {
        outer_open,
        whole_open,
        whole_close,
        num_open,
        num_close,
        den_open,
        den_close,
        outer_close,
    })
}

fn parse_simple_frac_at(s: &str, num_open: usize) -> Option<(usize, usize, usize, usize)> {
    let num_close = find_matching_close_paren(s, num_open)?;
    if !s.get(num_close..)?.starts_with(")/(") {
        return None;
    }
    let den_open = num_close + 2;
    let den_close = find_matching_close_paren(s, den_open)?;
    Some((num_open, num_close, den_open, den_close))
}

fn has_top_level_add_sub(s: &str) -> bool {
    let mut depth = 0i32;
    for c in s.chars() {
        match c {
            '(' => depth += 1,
            ')' => depth = (depth - 1).max(0),
            '+' | '-' | '−' if depth == 0 => return true,
            _ => {}
        }
    }
    false
}

fn split_mixed_whole_sign<'a>(
    operand: &'a str,
    before_op: &str,
) -> (&'static str, &'a str, &'static str) {
    let trimmed = operand.trim();
    if trimmed.starts_with('(') && find_matching_close_paren(trimmed, 0) == Some(trimmed.len() - 1)
    {
        let inner = trimmed[1..trimmed.len() - 1].trim();
        let rest = inner
            .strip_prefix('-')
            .or_else(|| inner.strip_prefix('−'))
            .map(str::trim);
        if let Some(unsigned) = rest
            && !unsigned.is_empty()
            && !has_top_level_add_sub(unsigned)
        {
            let need_wrap = before_op.trim_end().ends_with(['+', '-', '−']);
            return if need_wrap {
                ("(-", unsigned, ")")
            } else {
                ("-", unsigned, "")
            };
        }
    }
    ("", operand, "")
}

fn find_matching_open_paren(s: &str, close_byte: usize) -> Option<usize> {
    let prefix = s.get(..=close_byte)?;
    let mut depth = 0i32;
    for (b, c) in prefix.char_indices().rev() {
        match c {
            ')' => depth += 1,
            '(' => {
                depth -= 1;
                if depth == 0 {
                    return Some(b);
                }
            }
            _ => {}
        }
    }
    None
}
