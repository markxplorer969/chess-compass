package com.chesscompass.mobile;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Localized chess.com accessibility words (generated from APK strings.xml). */
public final class LocaleTable {
    public static final Map<String, String> COLOR = new HashMap<>();
    public static final Map<String, String> PIECE = new HashMap<>();

    static {
        // colorWhite, colorBlack, pawn, knight, bishop, rook, queen, king
        add("White", "Black", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King"); // values
        add("White", "Black", "Pion", "Ruiter", "Loper", "Toring", "Dame", "Koning"); // values-af
        add("الأبيض", "الأسود", "بيدق", "حصان", "فيل", "قلعة", "وزير", "ملك"); // values-ar
        add("Бял", "Черен", "Пешка", "Кон", "Офицер", "Топ", "Царица", "Цар"); // values-bg
        add("সাদা", "কালো", "সৈন্য", "ঘোড়া", "হাতি", "নৌকা", "রাণী", "রাজা"); // values-bn
        add("White", "Black", "Pješak", "Skakač", "Lovac", "Top", "Kraljica", "Kralj"); // values-bs
        add("Blanques", "Negres", "Peó", "Cavall", "Alfil", "Torre", "Dama", "Rei"); // values-ca
        add("Bílý", "Černý", "Pěšec", "Jezdec", "Střelec", "Věž", "Dáma", "Král"); // values-cs
        add("Hvid", "Sort", "Bonde", "Springer", "Løber", "Tårn", "Dronning", "Konge"); // values-da
        add("White", "Black", "Bauer", "Springer", "Läufer", "Turm", "Dame", "König"); // values-de
        add("Λευκά", "Μαύρα", "Πιόνι", "Ίππος", "Αξιωματικός", "Πύργος", "Βασίλισσα", "Βασιλιάς"); // values-el
        add("Blancas", "Negras", "Peón", "Caballo", "Alfil", "Torre", "Dama", "Rey"); // values-es-rES
        add("White", "Black", "Ettur", "Ratsu", "Oda", "Vanker", "Lipp", "Kuningas"); // values-et
        add("سفید", "سیاه", "پیاده", "اسب", "فیل", "رخ", "وزیر", "شاه"); // values-fa
        add("White", "Black", "Sotilas", "Ratsu", "Lähetti", "Torni", "Kuningatar", "Kuningas"); // values-fi
        add("Puti", "Itim", "Pawn", "Kabayo", "Bishop", "Rook", "Reyna", "Hari"); // values-fil
        add("Blancs", "Noirs", "Pion", "Cavalier", "Fou", "Tour", "Dame", "Roi"); // values-fr
        add("White", "Black", "प्यादा", "घोड़ा", "ऊंट", "हाथी", "रानी", "राजा"); // values-hi
        add("Bijeli", "Crni", "Pješak", "Skakač", "Lovac", "Top", "Dama", "Kralj"); // values-hr
        add("Világos", "Sötét", "Gyalog", "Huszár", "Futó", "Bástya", "Vezér", "Király"); // values-hu
        add("Սպիտակ", "Սև", "Զինվոր", "Ձի", "Փիղ", "Նավակ", "Թագուհի", "Արքա"); // values-hy-rAM
        add("Putih", "Hitam", "Pion", "Kuda", "Gajah", "Benteng", "Menteri", "Raja"); // values-in
        add("Bianco", "Nero", "Pedone", "Cavallo", "Alfiere", "Torre", "Donna", "Re"); // values-it
        add("白", "黒", "ポーン", "ナイト", "ビショップ", "ルーク", "クイーン", "キング"); // values-ja
        add("თეთრები", "შავები", "პაიკი", "მხედარი", "კუ", "ეტლი", "ლაზიერი", "მეფე"); // values-ka
        add("백", "흑", "폰", "나이트", "비숍", "룩", "퀸", "킹"); // values-ko
        add("Baltosios", "Juodosios", "Pėstininkas", "Žirgas", "Rikis", "Bokštas", "Valdovė", "Karalius"); // values-lt
        add("Baltie", "Melnie", "Bandinieks", "Zirdziņš", "Laidnis", "Tornis", "Dāma", "Karalis"); // values-lv
        add("Putih", "Hitam", "Bidak", "Kuda", "Biskop", "Rook", "Ratu", "Raja"); // values-ms
        add("Hvit", "Svart", "Bonde", "Hest", "Løper", "Tårn", "Dronning", "Konge"); // values-nb
        add("Wit", "Zwart", "Pion", "Paard", "Loper", "Toren", "Dame", "Koning"); // values-nl
        add("Białe", "Czarne", "Pion", "Skoczek", "Goniec", "Wieża", "Hetman", "Król"); // values-pl
        add("Brancas", "Pretas", "Peão", "Cavalo", "Bispo", "Torre", "Dama", "Rei"); // values-pt-rBR
        add("Alb", "Negru", "Pion", "Cal", "Nebun", "Turn", "Damă", "Rege"); // values-ro
        add("белые", "черные", "Пешка", "Конь", "Слон", "Ладья", "Ферзь", "Король"); // values-ru
        add("Beli", "Črni", "Kmet", "Skakač", "Lovec", "Trdnjava", "Dama", "Kralj"); // values-sl
        add("I bardhi", "I Zi", "Ushtar", "Kali", "Oficer", "Torrë", "Mbretëreshë", "Mbret"); // values-sq
        add("Бели", "Црни", "Пешак", "Скакач", "Ловац", "Топ", "Краљица", "Краљ"); // values-sr
        add("Vit", "Svart", "Bonde", "Springare", "Löpare", "Torn", "Dam", "Kung"); // values-sv-rSE
        add("White", "Black", "Pyýada", "At", "Pil", "Ruh", "Wezir", "Şa"); // values-tk
        add("Beyaz", "Siyah", "Piyon", "At", "Fil", "Kale", "Vezir", "Şah"); // values-tr
        add("Білі", "Чорні", "Пішак", "Кінь", "Слон", "Тура", "Ферзь", "Король"); // values-uk
        add("White", "Black", "پیادا", "گهوڑا", "اونٹ", "ہاتھی", "ملکہ", "بادشاہ"); // values-ur-rPK
        add("Trắng", "Quân đen", "Tốt", "Ngựa", "Tượng", "Xe", "Hậu", "Vua"); // values-vi
        add("白棋", "黑棋", "兵", "马", "象", "车", "后", "王"); // values-zh-rCN
        add("白棋", "黑棋", "士兵", "騎士", "主教", "城堡", "皇后", "國王"); // values-zh-rTW
    }

    private static void add(String white, String black, String pawn, String knight,
                             String bishop, String rook, String queen, String king) {
        COLOR.put(white.toLowerCase(Locale.ROOT), "w");
        COLOR.put(black.toLowerCase(Locale.ROOT), "b");
        PIECE.put(pawn.toLowerCase(Locale.ROOT), "p");
        PIECE.put(knight.toLowerCase(Locale.ROOT), "n");
        PIECE.put(bishop.toLowerCase(Locale.ROOT), "b");
        PIECE.put(rook.toLowerCase(Locale.ROOT), "r");
        PIECE.put(queen.toLowerCase(Locale.ROOT), "q");
        PIECE.put(king.toLowerCase(Locale.ROOT), "k");
    }

    private LocaleTable() {}
}
