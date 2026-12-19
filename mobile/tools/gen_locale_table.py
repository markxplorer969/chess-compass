"""Generate LocaleTable.java from chess.com APK string resources.

Source: res/values*/strings.xml decoded from chess.com 4.10.38 APK (apktool).
Keys used: accessibility_color_white/black + accessibility_piece_pawn/knight/
bishop/rook/queen/king. The app builds square labels like "%color %piece di %square"
(localized) and empty squares like "%square, kosong". Our reader walks all
content descriptions and matches these localized words token by token.
"""
import glob
import html
import os
import re

BASE = r'C:/Temp/opencode/chess-dec/res'
OUT = os.path.join(os.path.dirname(__file__), '..', 'src', 'com', 'chesscompass', 'mobile', 'LocaleTable.java')
KEYS = [
    'accessibility_color_white', 'accessibility_color_black',
    'accessibility_piece_pawn', 'accessibility_piece_knight', 'accessibility_piece_bishop',
    'accessibility_piece_rook', 'accessibility_piece_queen', 'accessibility_piece_king',
]


def java_escape(s: str) -> str:
    return s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', ' ').replace('\r', ' ')


def main():
    rows = []
    seen = set()
    for d in sorted(glob.glob(os.path.join(BASE, 'values*'))):
        p = os.path.join(d, 'strings.xml')
        if not os.path.isfile(p):
            continue
        s = open(p, encoding='utf-8').read()
        items = dict(re.findall(r'<string name="([^"]+)">(.*?)</string>', s, re.S))
        vals = []
        ok = True
        for k in KEYS:
            if k not in items:
                ok = False
                break
            v = html.unescape(items[k]).strip()
            v = re.sub(r'\s+', ' ', v)
            if not v:
                ok = False
                break
            vals.append(v)
        if not ok:
            continue
        # Skip rows with placeholders / format artifacts.
        if any('%' in v or '{' in v for v in vals):
            continue
        key = tuple(v.lower() for v in vals)
        if key in seen:
            continue
        seen.add(key)
        rows.append((os.path.basename(d), vals))

    colors = {}
    pieces = {}
    for loc, vals in rows:
        colors.setdefault(vals[0].lower(), set()).add('w')
        colors.setdefault(vals[1].lower(), set()).add('b')
        for w, code in zip(vals[2:], ['p', 'n', 'b', 'r', 'q', 'k']):
            pieces.setdefault(w.lower(), set()).add(code)
    print('locales:', len(rows))
    print('color tokens:', len(colors), 'piece tokens:', len(pieces))
    cross = sorted(set(colors) & set(pieces))
    print('cross collisions (token in both color & piece):', cross)
    amb_colors = {k: v for k, v in colors.items() if len(v) > 1}
    amb_pieces = {k: v for k, v in pieces.items() if len(v) > 1}
    print('ambiguous colors:', amb_colors)
    print('ambiguous pieces:', amb_pieces)

    lines = []
    lines.append('package com.chesscompass.mobile;')
    lines.append('')
    lines.append('import java.util.HashMap;')
    lines.append('import java.util.Locale;')
    lines.append('import java.util.Map;')
    lines.append('')
    lines.append('/** Localized chess.com accessibility words (generated from APK strings.xml). */')
    lines.append('public final class LocaleTable {')
    lines.append('    public static final Map<String, String> COLOR = new HashMap<>();')
    lines.append('    public static final Map<String, String> PIECE = new HashMap<>();')
    lines.append('')
    lines.append('    static {')
    lines.append('        // colorWhite, colorBlack, pawn, knight, bishop, rook, queen, king')
    for loc, vals in rows:
        args = ', '.join('"%s"' % java_escape(v) for v in vals)
        lines.append('        add(%s); // %s' % (args, loc))
    lines.append('    }')
    lines.append('')
    lines.append('    private static void add(String white, String black, String pawn, String knight,')
    lines.append('                             String bishop, String rook, String queen, String king) {')
    lines.append('        COLOR.put(white.toLowerCase(Locale.ROOT), "w");')
    lines.append('        COLOR.put(black.toLowerCase(Locale.ROOT), "b");')
    lines.append('        PIECE.put(pawn.toLowerCase(Locale.ROOT), "p");')
    lines.append('        PIECE.put(knight.toLowerCase(Locale.ROOT), "n");')
    lines.append('        PIECE.put(bishop.toLowerCase(Locale.ROOT), "b");')
    lines.append('        PIECE.put(rook.toLowerCase(Locale.ROOT), "r");')
    lines.append('        PIECE.put(queen.toLowerCase(Locale.ROOT), "q");')
    lines.append('        PIECE.put(king.toLowerCase(Locale.ROOT), "k");')
    lines.append('    }')
    lines.append('')
    lines.append('    private LocaleTable() {}')
    lines.append('}')
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines) + '\n')
    print('wrote', os.path.abspath(OUT))


if __name__ == '__main__':
    main()
