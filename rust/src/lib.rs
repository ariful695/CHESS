use cozy_chess::*;
use std::collections::HashMap;
use std::time::{Duration, Instant};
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
/// Material, centre control, pawn advance and king safety, from the mover's side.
fn eval(b: &Board) -> i32 {
    let heavy = (b.pieces(Piece::Queen) | b.pieces(Piece::Rook)).len() > 2;
    let mut s = 0;
    for sq in b.occupied() {
        let p = b.piece_on(sq).unwrap();
        let white = b.color_on(sq) == Some(Color::White);
        let (f, r) = (sq.file() as i32, sq.rank() as i32);
        let adv = if white { r } else { 7 - r };
        let centre = 14 - (2 * f - 7).abs() - (2 * r - 7).abs();
        let v = value(p) + match p {
            Piece::Pawn => adv * if heavy { 5 } else { 15 } + centre,
            Piece::Knight | Piece::Bishop => centre * 3,
            Piece::King => if heavy { -adv * 20 + (2 * f - 7).abs() * 5 } else { centre * 4 },
            _ => centre,
        };
        s += if b.color_on(sq) == Some(b.side_to_move()) { v } else { -v };
    }
    s
}
const MATE: i32 = 100_000;
struct Search { tt: HashMap<u64, (u8, i32, u8, Move)>, stop: Instant, out: bool, nodes: u64 }
impl Search {
    fn run(&mut self, b: &Board, depth: u8, ply: i32, mut alpha: i32, beta: i32) -> i32 {
        self.nodes += 1;
        if self.nodes % 1024 == 0 && Instant::now() > self.stop { self.out = true; }
        if self.out { return 0; }
        match b.status() {
            GameStatus::Won => return -MATE + ply,
            GameStatus::Drawn => return 0,
            GameStatus::Ongoing => {}
        }
        let quiet = depth == 0;
        if quiet {
            // Keep searching captures so the engine never stops mid-exchange.
            let stand = eval(b);
            if stand >= beta || ply > 20 { return stand; }
            alpha = alpha.max(stand);
        }
        let mut first = None;
        if let Some(&(d, s, flag, m)) = self.tt.get(&b.hash()) {
            first = Some(m);
            if !quiet && d >= depth && s.abs() < MATE - 1000
                && (flag == 0 || (flag == 1 && s >= beta) || (flag == 2 && s <= alpha)) { return s; }
        }
        let mut list = moves(b);
        if quiet { list.retain(|m| b.color_on(m.to) == Some(!b.side_to_move())); }
        list.sort_by_cached_key(|&m| if Some(m) == first { i32::MIN } else if b.color_on(m.to) == Some(!b.side_to_move()) {
            -(b.piece_on(m.to).map_or(0, value) * 10 - b.piece_on(m.from).map_or(0, value) / 10)
        } else { 0 });
        let (old, mut best) = (alpha, None);
        for m in list {
            let mut n = b.clone();
            n.play_unchecked(m);
            let s = -self.run(&n, depth.saturating_sub(1), ply + 1, -beta, -alpha);
            if self.out { return 0; }
            if s > alpha { alpha = s; best = Some(m); }
            if alpha >= beta { break; }
        }
        if let (false, Some(m)) = (quiet, best) {
            let flag = if alpha >= beta { 1 } else if alpha > old { 0 } else { 2 };
            self.tt.insert(b.hash(), (depth, alpha, flag, m));
        }
        alpha
    }
}
/// Iterative deepening within a time budget. Returns the best move and its score.
fn think(b: &Board, max: u8, ms: u64) -> Option<(Move, i32)> {
    let mut s = Search { tt: HashMap::new(), stop: Instant::now() + Duration::from_millis(ms), out: false, nodes: 0 };
    let mut best = moves(b).first().map(|&m| (m, 0));
    for d in 1..=max {
        let score = s.run(b, d, 0, -MATE * 2, MATE * 2);
        if s.out { break; }
        if let Some(e) = s.tt.get(&b.hash()) { best = Some((e.3, score)); }
    }
    best
}
/// True if the moved piece can be taken and is worth clearly more than what it captured.
fn is_sacrifice(before: &Board, after: &Board, m: Move) -> bool {
    let to = shown_to(before, m);
    let gained = if before.color_on(m.to) == Some(!before.side_to_move()) { before.piece_on(m.to).map_or(0, value) } else { 0 };
    before.piece_on(m.from).map_or(0, value) - gained >= 200 && moves(after).iter().any(|r| r.to == to)
}
#[derive(uniffi::Record)]
pub struct Advice { pub from: u8, pub to: u8, pub text: String }
fn win_pct(cp: i32) -> f64 { 50.0 + 50.0 * (2.0 / (1.0 + (-0.00368208 * cp as f64).exp()) - 1.0) }
fn name(sq: Square) -> String { format!("{sq}") }

#[derive(uniffi::Record, Clone)]
pub struct MoveReview {
    pub move_number: u32,
    pub white_move: bool,
    pub played: String,
    pub best: String,
    pub classification: String,
    pub eval_before: i32,
    pub eval_after: i32,
    pub win_chance_loss: f64,
    pub explanation: String,
    pub fen: String,
}

#[uniffi::export]
impl Game {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> { Arc::new(Game(Mutex::new(vec![Board::default()]))) }
    /// Lesson positions. Falls back to the start position if the FEN is invalid.
    #[uniffi::constructor]
    pub fn from_fen(fen: String) -> Arc<Self> { Arc::new(Game(Mutex::new(vec![fen.parse().unwrap_or_default()]))) }

    /// Current position in standard Forsyth-Edwards Notation.
    pub fn fen(&self) -> String {
        self.0.lock().unwrap().last().unwrap().to_string()
    }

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
    /// Level 1 beginner, 2 casual, 3 club. Returns [from, to], empty if the game is over.
    pub fn bot_move(&self, level: u8) -> Vec<u8> {
        if self.is_over() { return vec![]; }
        let h = self.0.lock().unwrap().clone();
        let b = h.last().unwrap();
        let list = moves(b);
        // A beginner bot plays a loose move about one turn in three.
        let m = if level == 1 && b.hash() % 3 == 0 { Some(list[(b.hash() / 3) as usize % list.len()]) }
            else { think(b, [2, 4, 12][(level.clamp(1, 3) - 1) as usize], 1200).map(|x| x.0) };
        m.map_or(vec![], |m| vec![m.from as u8, shown_to(b, m) as u8])
    }
    /// Personality: 1 attacks, 2 defends. Picks a near-best move in that style.
    pub fn styled_move(&self, level: u8, style: u8) -> Vec<u8> {
        let base = self.bot_move(level);
        if base.is_empty() || level == 1 { return base; }
        let b = self.0.lock().unwrap().last().unwrap().clone();
        let score = |m: Move| { let mut n = b.clone(); n.play_unchecked(m); (-think(&n, 2, 40).map_or(0, |x| x.1), n) };
        let Some(best) = find(&b, base[0], base[1]) else { return base };
        let floor = score(best).0 - 40;
        let pick = moves(&b).into_iter().filter(|m| matches!(m.promotion, None | Some(Piece::Queen))).find(|&m| {
            let (s, n) = score(m);
            let fits = if style == 1 { !n.checkers().is_empty() || b.color_on(m.to) == Some(!b.side_to_move()) }
                else { shown_to(&b, m) != m.to };
            fits && s >= floor && n.status() == GameStatus::Ongoing
        });
        pick.map_or(base, |m| vec![m.from as u8, shown_to(&b, m) as u8])
    }
    /// The strongest move found, with a plain-English reason.
    pub fn advise(&self) -> Option<Advice> {
        if self.is_over() { return None; }
        let b = self.0.lock().unwrap().last().unwrap().clone();
        let (m, score) = think(&b, 14, 2500)?;
        let to = shown_to(&b, m);
        let mut n = b.clone();
        n.play_unchecked(m);
        let targets = n.null_move().map_or(0, |x| moves(&x).iter()
            .filter(|r| r.from == to && x.color_on(r.to) == Some(n.side_to_move()) && x.piece_on(r.to).map_or(true, |p| p != Piece::Pawn)).count());
        let why = if n.status() == GameStatus::Won { "It is checkmate." }
            else if score > MATE - 1000 { "It forces checkmate." }
            else if is_sacrifice(&b, &n, m) { "A brilliant sacrifice!" }
            else if targets >= 2 { "It attacks two pieces at once." }
            else if b.color_on(m.to) == Some(!b.side_to_move()) { "It wins material or trades well." }
            else if !n.checkers().is_empty() { "It gives check." }
            else if to != m.to { "Castling keeps your king safe." }
            else { "It improves your position." };
        let standing = if score > 200 { "You are winning." } else if score > 60 { "You are better." }
            else if score > -60 { "The game is equal." } else if score > -200 { "You are slightly behind." } else { "You are in trouble, so defend carefully." };
        Some(Advice { from: m.from as u8, to: to as u8, text: format!("Best: {} to {}. {why} {standing}", name(m.from), name(to)) })
    }
    /// Coach's comment on the last move played. Call it before the reply is made.
    pub fn review(&self) -> String {
        let h = self.0.lock().unwrap().clone();
        if h.len() < 2 { return String::new(); }
        let (before, after) = (&h[h.len() - 2], &h[h.len() - 1]);
        if after.status() == GameStatus::Won { return "Brilliant: checkmate!".into(); }
        let Some((best, top)) = think(before, 5, 600) else { return String::new() };
        let got = match after.status() {
            GameStatus::Drawn => 0,
            _ => -think(after, 4, 600).map_or(0, |x| x.1),
        };
        let loss = win_pct(top) - win_pct(got);
        let tip = format!("{} to {}", name(best.from), name(shown_to(before, best)));
        let reply = think(after, 3, 200).filter(|x| after.color_on(x.0.to) == Some(before.side_to_move()));
        let danger = reply.map_or(String::new(), |x| format!(" Watch your piece on {}.", name(x.0.to)));
        let played = moves(before).into_iter().find(|&m| { let mut n = before.clone(); n.play_unchecked(m); n.hash() == after.hash() });
        if loss < 3.0 && got > -50 && played.map_or(false, |m| is_sacrifice(before, after, m)) { "Brilliant!! A sacrifice that works.".into() }
        else if loss < 3.0 { "Good move.".into() }
        else if loss < 10.0 { format!("Fine, but {tip} was stronger.") }
        else if loss < 20.0 { format!("Mistake. Better was {tip}.{danger}") }
        else { format!("Blunder. Better was {tip}.{danger}") }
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
    /// Reviews every recorded ply using the built-in search engine.
    /// Scores are normalized to White's perspective; loss is measured in win-chance points.
    pub fn review_game(&self) -> Vec<MoveReview> {
        let history = self.0.lock().unwrap().clone();
        let mut report = Vec::new();
        for (idx, pair) in history.windows(2).enumerate() {
            let before = &pair[0];
            let after = &pair[1];
            let Some((best_move, best_score)) = think(before, 7, 260) else { continue };
            let played_move = moves(before).into_iter().find(|&m| {
                let mut next = before.clone();
                next.play_unchecked(m);
                next.hash() == after.hash()
            });
            let Some(played_move) = played_move else { continue };
            let played_score = if after.status() == GameStatus::Won {
                MATE
            } else if after.status() == GameStatus::Drawn {
                0
            } else {
                -think(after, 6, 220).map_or(0, |x| x.1)
            };
            let loss = (win_pct(best_score) - win_pct(played_score)).max(0.0);
            let is_best = shown_to(before, best_move) == shown_to(before, played_move);
            let brilliant = is_sacrifice(before, after, played_move) && loss < 2.5;
            let (classification, explanation) = if brilliant {
                ("Brilliant", "A sound sacrifice that keeps the position strong.")
            } else if is_best {
                ("Best", "You found the engine's top move.")
            } else if loss < 0.8 {
                ("Great", "An excellent move with almost no evaluation loss.")
            } else if loss < 2.0 {
                ("Excellent", "A very strong move.")
            } else if loss < 5.0 {
                ("Good", "A good move; the position remains close to the best line.")
            } else if loss < 10.0 {
                ("Inaccuracy", "A better continuation was available.")
            } else if loss < 20.0 {
                ("Mistake", "This gives away a meaningful part of your advantage.")
            } else {
                ("Blunder", "This substantially worsens your position.")
            };
            let white_before = if before.side_to_move() == Color::White { best_score } else { -best_score };
            let white_after = if before.side_to_move() == Color::White { played_score } else { -played_score };
            let coordinate = |m: Move| format!("{}{}", name(m.from), name(shown_to(before, m)));
            let best_text = coordinate(best_move);
            let played_text = coordinate(played_move);
            let fen = before.to_string();
            report.push(MoveReview {
                move_number: (idx / 2 + 1) as u32,
                white_move: before.side_to_move() == Color::White,
                played: played_text,
                best: best_text.clone(),
                classification: classification.into(),
                eval_before: white_before,
                eval_after: white_after,
                win_chance_loss: (loss * 10.0).round() / 10.0,
                explanation: if is_best { explanation.into() } else {
                    format!("{explanation} Best was {best_text}.")
                },
                fen,
            });
        }
        report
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
    #[test]
    fn lessons_are_playable() {
        let src = include_str!("../../android/app/src/main/java/com/example/chess/Lessons.kt");
        let mut n = 0;
        for line in src.lines().filter(|l| l.trim_start().starts_with("Lesson(\"")) {
            let q: Vec<&str> = line.split('"').collect();
            let (fen, mv, mate) = (q[5], q[7], q[9].contains("mate"));
            fen.parse::<Board>().unwrap();
            let sq = |s: &str| s.parse::<Square>().unwrap() as u8;
            let g = Game::from_fen(fen.into());
            assert!(g.play(sq(&mv[0..2]), sq(&mv[2..4])), "{line}");
            assert_eq!(g.status().starts_with("Checkmate"), mate, "{line}");
            n += 1;
        }
        assert_eq!(n, 20);
    }
    #[test]
    fn openings_are_legal() {
        let src = include_str!("../../android/app/src/main/java/com/example/chess/Openings.kt");
        for line in src.lines().filter(|l| l.trim_start().starts_with("Opening(\"")) {
            let g = Game::new();
            for mv in line.split('"').nth(5).unwrap().split(' ') {
                let sq = |s: &str| s.parse::<Square>().unwrap() as u8;
                assert!(g.play(sq(&mv[0..2]), sq(&mv[2..4])), "{line} {mv}");
            }
        }
    }
    #[test]
    fn advice_finds_mate() {
        let a = Game::from_fen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1".into()).advise().unwrap();
        assert_eq!((a.from, a.to), (0, 56));
        assert!(a.text.contains("checkmate"));
    }


}
