use lumina_core::Span;

#[inline]
pub fn floor_char_boundary(s: &str, idx: usize) -> usize {
    let mut i = idx.min(s.len());
    while i > 0 && !s.is_char_boundary(i) {
        i -= 1;
    }
    i
}

#[inline]
pub fn ceil_char_boundary(s: &str, idx: usize) -> usize {
    let mut i = idx.min(s.len());
    while i < s.len() && !s.is_char_boundary(i) {
        i += 1;
    }
    i
}

#[inline]
pub fn byte_to_utf16(s: &str, byte_idx: usize) -> u32 {
    let clamped = floor_char_boundary(s, byte_idx);
    s[..clamped].encode_utf16().count() as u32
}

pub fn span_to_utf16(s: &str, span: &Span) -> (u32, u32) {
    let start_b = floor_char_boundary(s, span.start);
    let end_b = ceil_char_boundary(s, span.end).max(start_b);
    let start_u16 = s[..start_b].encode_utf16().count() as u32;
    let end_u16 = s[..end_b].encode_utf16().count() as u32;
    (start_u16, end_u16)
}

pub fn error_span_to_utf16(s: &str, span: &Span) -> (u32, u32) {
    if s.is_empty() {
        return (0, 0);
    }
    if span.start == span.end {
        let end_b = floor_char_boundary(s, span.end);
        let start_b = s[..end_b]
            .char_indices()
            .next_back()
            .map_or(end_b, |(i, _)| i);
        let start_u16 = s[..start_b].encode_utf16().count() as u32;
        let end_u16 = s[..end_b].encode_utf16().count() as u32;
        (start_u16, end_u16)
    } else {
        span_to_utf16(s, span)
    }
}
