use cozy_chess::*;
use std::sync::{Arc, Mutex};
uniffi::setup_scaffolding!();

/// Holds every position so undo and repetition work.
#[derive(uniffi::Object)]
pub struct Game(Mutex<Vec<Board>>);

/// cozy-chess encodes castling as king-takes-rook; the UI wants the king's landing square.
fn shown_to(b: &Board, m: Move) -> Square {
    let us = b.side_to_move();
    if b.piece_on(m.from) == Some(Piece::King) && b.color_on(m.to) == Some(us) {
        let f = if m.to.file() > m.from.file() { File::G } else { File::C };
        Square::new(f, m.from.rank())
    } else { m.to }
}
fn moves(b: &Board) -> Vec<Move> {
    let mut v = Vec::new();
    b.generate_moves(|m| { v.extend(m); false });
    v
}
fn find(b: &Board, from: u8, to: u8) -> Option<Move> {
    moves(b).into_iter().find(|&m| m.from as u8 == from && shown_to(b, m) as u8 == to
        && matches!(m.promotion, None | Some(Piece::Queen)))
}
fn value(p: Piece) -> i32 {
    match p { Piece::Pawn => 100, Piece::Knight => 320, Piece::Bishop => 330,
              Piece::Rook => 500, Piece::Queen => 900, Piece::King => 0 }
}
/// Material plus a small pull toward the centre, from the mover's side.
fn eval(b: &Board) -> i32 {
    let mut s = 0;
    for sq in b.occupied() {
        let p = b.piece_on(sq).unwrap();
        let (f, r) = (sq.file() as i32, sq.rank() as i32);
        let centre = if p == Piece::King { 0 } else { 14 - (2 * f - 7).abs() - (2 * r - 7).abs() };
        let v = value(p) + centre;
        s += if b.color_on(sq) == Some(b.side_to_move()) { v } else { -v };
    }
    s
}
fn search(b: &Board, depth: u8, mut alpha: i32, beta: i32) -> i32 {
    match b.status() {
        GameStatus::Won => return -100_000 - depth as i32,
        GameStatus::Drawn => return 0,
        GameStatus::Ongoing => {}
    }
    if depth == 0 { return eval(b); }
    let mut list = moves(b);
    list.sort_by_key(|m| -b.piece_on(m.to).map_or(0, value));
    for m in list {
        let mut n = b.clone();
        n.play_unchecked(m);
        let s = -search(&n, depth - 1, -beta, -alpha);
        if s >= beta { return beta; }
        alpha = alpha.max(s);
    }
    alpha
}

#[uniffi::export]
impl Game {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> { Arc::new(Game(Mutex::new(vec![Board::default()]))) }

    /// 64 characters from a1 to h8; uppercase is White, '.' is empty.
    pub fn squares(&self) -> String {
        let h = self.0.lock().unwrap();
        let b = h.last().unwrap();
        (0..64).map(|i| {
            let sq = Square::index(i);
            match b.piece_on(sq) {
                None => '.',
                Some(p) => {
                    let c = ['p', 'n', 'b', 'r', 'q', 'k'][p as usize];
                    if b.color_on(sq) == Some(Color::White) { c.to_ascii_uppercase() } else { c }
                }
            }
        }).collect()
    }
    pub fn targets(&self, from: u8) -> Vec<u8> {
        if self.is_over() { return vec![]; }
        let h = self.0.lock().unwrap();
        let b = h.last().unwrap();
        let mut v: Vec<u8> = moves(b).into_iter().filter(|m| m.from as u8 == from)
            .map(|m| shown_to(b, m) as u8).collect();
        v.dedup();
        v
    }
    pub fn play(&self, from: u8, to: u8) -> bool {
        if self.is_over() { return false; }
        let mut h = self.0.lock().unwrap();
        let mut b = h.last().unwrap().clone();
        let Some(m) = find(&b, from, to) else { return false };
        b.play_unchecked(m);
        h.push(b);
        true
    }
    /// Depth-limited practice opponent. Returns [from, to], empty if the game is over.
    pub fn bot_move(&self, depth: u8) -> Vec<u8> {
        if self.is_over() { return vec![]; }
        let b = self.0.lock().unwrap().last().unwrap().clone();
        let best = moves(&b).into_iter()
            .filter(|m| matches!(m.promotion, None | Some(Piece::Queen)))
            .max_by_key(|&m| {
                let mut n = b.clone();
                n.play_unchecked(m);
                -search(&n, depth.clamp(1, 5) - 1, -200_000, 200_000)
            });
        best.map_or(vec![], |m| vec![m.from as u8, shown_to(&b, m) as u8])
    }
    /// Takes back one full turn (your move and the reply).
    pub fn undo(&self) {
        let mut h = self.0.lock().unwrap();
        let n = if h.len() % 2 == 1 { 2 } else { 1 };
        let keep = h.len().saturating_sub(n).max(1);
        h.truncate(keep);
    }
    pub fn reset(&self) { self.0.lock().unwrap().truncate(1); }
    pub fn checked_king(&self) -> Option<u8> {
        let h = self.0.lock().unwrap();
        let b = h.last().unwrap();
        (!b.checkers().is_empty()).then(|| b.king(b.side_to_move()) as u8)
    }
    pub fn is_over(&self) -> bool { self.status() != "Your move" && self.status() != "Black to move" }
    pub fn status(&self) -> String {
        let h = self.0.lock().unwrap();
        let b = h.last().unwrap();
        let white = b.side_to_move() == Color::White;
        let minors = b.pieces(Piece::Knight) | b.pieces(Piece::Bishop);
        let bare = b.occupied().len() <= 3 && (b.occupied().len() == 2 || !minors.is_empty());
        let s = match b.status() {
            GameStatus::Won => if white { "Checkmate, you lost" } else { "Checkmate, you won" },
            _ if moves(b).is_empty() => "Draw by stalemate",
            GameStatus::Drawn => "Draw by fifty-move rule",
            _ if bare => "Draw, not enough material",
            _ if h.iter().filter(|p| p.same_position(b)).count() >= 3 => "Draw by repetition",
            _ => if white { "Your move" } else { "Black to move" },
        };
        s.to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn perft(b: &Board, d: u8) -> u64 {
        if d == 0 { return 1; }
        moves(b).into_iter().map(|m| { let mut n = b.clone(); n.play_unchecked(m); perft(&n, d - 1) }).sum()
    }
    #[test]
    fn kiwipete() {
        let b: Board = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1".parse().unwrap();
        assert_eq!(perft(&b, 4), 4_085_603);
    }
    #[test]
    fn fools_mate_and_undo() {
        let g = Game::new();
        for (f, t) in [(13, 21), (52, 36), (14, 30), (59, 31)] { assert!(g.play(f, t)); }
        assert_eq!(g.status(), "Checkmate, you lost");
        g.undo();
        assert_eq!(g.status(), "Your move");
        assert_eq!(g.bot_move(3).len(), 2);
    }
}
