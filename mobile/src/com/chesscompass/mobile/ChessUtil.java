package com.chesscompass.mobile;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveGenerator;
import com.github.bhlangonijr.chesslib.move.MoveList;

import java.util.ArrayList;
import java.util.List;

/** Thin wrapper over chesslib (Maven/JitPack 1.3.3) for SAN replay and UCI -> SAN. */
public final class ChessUtil {

    /** Replay SAN tokens from the initial position. Returns full FEN (with castling/ep) or null. */
    public static String replaySan(List<String> sans) {
        try {
            MoveList ml = new MoveList();
            for (String s : sans) {
                if (s == null) continue;
                String t = s.trim();
                if (t.isEmpty()) continue;
                // replay=true resets chesslib's shared ThreadLocal board to start positions;
                // the 1-arg addSanMove() keeps stale state on later calls (library bug).
                ml.addSanMove(t, true, true);
            }
            return ml.getFen();
        } catch (Throwable e) {
            return null;
        }
    }

    /** Convert a UCI bestmove (e.g. "e2e4", "e7e8q", "e1g1") into SAN for the given FEN. */
    public static String bestMoveToSan(String fen, String uci) {
        try {
            if (fen == null || uci == null || uci.length() < 4) return uci;
            Board b = new Board();
            b.loadFromFen(fen);
            String from = uci.substring(0, 2).toUpperCase();
            String to = uci.substring(2, 4).toUpperCase();
            char promo = uci.length() >= 5 ? Character.toLowerCase(uci.charAt(4)) : 0;
            List<Move> legal = MoveGenerator.generateLegalMoves(b);
            Move best = null;
            for (Move m : legal) {
                if (!m.getFrom().name().equalsIgnoreCase(from)) continue;
                if (!m.getTo().name().equalsIgnoreCase(to)) continue;
                if (promo != 0) {
                    PieceType pt = typeFromChar(promo);
                    if (m.getPromotion() != Piece.NONE && m.getPromotion().getPieceType() == pt) {
                        best = m;
                        break;
                    }
                } else if (m.getPromotion() == Piece.NONE) {
                    best = m;
                    break;
                }
            }
            if (best == null) return uci;
            return sanOf(b, best, legal);
        } catch (Throwable e) {
            return uci;
        }
    }

    private static PieceType typeFromChar(char c) {
        switch (c) {
            case 'q': return PieceType.QUEEN;
            case 'r': return PieceType.ROOK;
            case 'b': return PieceType.BISHOP;
            case 'n': return PieceType.KNIGHT;
            default: return null;
        }
    }

    private static String letterOf(PieceType t) {
        switch (t) {
            case KNIGHT: return "N";
            case BISHOP: return "B";
            case ROOK: return "R";
            case QUEEN: return "Q";
            case KING: return "K";
            default: return "";
        }
    }

    /** Manual SAN generation (handles castling, disambiguation, promotions, ep, check/mate). */
    private static String sanOf(Board board, Move move, List<Move> legal) {
        Piece piece = board.getPiece(move.getFrom());
        if (piece == null || piece == Piece.NONE) return move.toString();
        PieceType type = piece.getPieceType();
        String fromName = move.getFrom().name(); // e.g. E2
        String toName = move.getTo().name();     // e.g. E4
        char fromFile = Character.toLowerCase(fromName.charAt(0));
        char fromRank = fromName.charAt(1);
        char toFile = Character.toLowerCase(toName.charAt(0));
        char toRank = toName.charAt(1);
        boolean capture = board.getPiece(move.getTo()) != Piece.NONE;
        StringBuilder sb = new StringBuilder();

        if (type == PieceType.KING && Math.abs(fromFile - toFile) == 2) {
            sb.append(toFile > fromFile ? "O-O" : "O-O-O");
        } else if (type == PieceType.PAWN) {
            if (fromFile != toFile) {
                capture = true;
                sb.append(fromFile).append('x');
            }
            sb.append(toFile).append(toRank);
            if (move.getPromotion() != Piece.NONE && move.getPromotion() != Piece.NONE) {
                sb.append('=').append(letterOf(move.getPromotion().getPieceType()));
            }
        } else {
            sb.append(letterOf(type));
            boolean ambiguous = false, sameFile = false, sameRank = false;
            for (Move m : legal) {
                if (m.getFrom() == move.getFrom()) continue;
                if (m.getTo() != move.getTo()) continue;
                Piece p = board.getPiece(m.getFrom());
                if (p == null || p == Piece.NONE || p.getPieceType() != type) continue;
                ambiguous = true;
                String f = m.getFrom().name();
                if (f.charAt(0) == fromName.charAt(0)) sameFile = true;
                if (f.charAt(1) == fromName.charAt(1)) sameRank = true;
            }
            if (ambiguous) {
                if (!sameFile) sb.append(fromFile);
                else if (!sameRank) sb.append(fromRank);
                else sb.append(fromFile).append(fromRank);
            }
            if (capture) sb.append('x');
            sb.append(toFile).append(toRank);
        }

        try {
            board.doMove(move);
            if (board.isMated()) sb.append('#');
            else if (board.isKingAttacked()) sb.append('+');
        } catch (Throwable ignored) {}
        return sb.toString();
    }

    /** Unit-test helper: convert FEN+UCI pairs passed as args. */
    public static void main(String[] args) throws Exception {
        String[][] cases = {
            {"6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", "a1a8"},
            {"8/P6k/8/8/8/8/7K/8 w - - 0 1", "a7a8q"},
            {"r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", "e1g1"},
            {"r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", "d5e6"},
            {"rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3", "e5f6"},
            {"r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4", "f3g5"},
            {"1k1r4/pp1b1R2/3q2pp/4p3/2B5/4Q3/PPP2B2/2K5 b - - 0 1", "d6d1"},
            {"4k3/8/8/8/8/8/8/4K3 w - - 0 1", "e1e2"},
        };
        for (String[] c : cases) {
            System.out.println(c[1] + " => " + bestMoveToSan(c[0], c[1]));
        }
        List<String> sans = new ArrayList<>();
        sans.add("e4"); sans.add("c5"); sans.add("Nf3"); sans.add("Nc6"); sans.add("Bc4"); sans.add("Nf6"); sans.add("O-O");
        System.out.println("replay: " + replaySan(sans));
        System.out.println("replay empty: " + replaySan(new ArrayList<String>()));
    }

    private ChessUtil() {}
}
