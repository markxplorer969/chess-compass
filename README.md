# Chess cheat (Stockfish 19 lokal)

Kasih posisi, keluar langkah terbaik plus vonis **PASTI MENANG** atau tidak. Semua offline, tidak kirim posisi ke server siapa pun.

- Engine: `stockfish.exe` (Stockfish 19, 98.3 MB, sha256 `45BC8E49...1BCBD0`)
- Validasi langkah: `chess.js` (langkah ilegal ditolak, bukan ditebak)
- Vonis: mate = bukti mati, `cp >= 3.5` = unggul menang (bisa diatur `--min-pawns`)

## Pakai

```bash
# 1) posisi dari FEN
node cheat.mjs --fen "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"

# 2) dari deret langkah SAN (dari posisi awal)
node cheat.mjs --moves "e4 e5 Nf3 Nc6 Bb5 a6"

# 3) mode tempel (REPL): tempel FEN atau langkah, ketik quit
node cheat.mjs

# 4) cuma mau output kalau memang menang
node cheat.mjs --fen "<FEN>" --only-winning

# 5) buat script lain: JSON
node cheat.mjs --fen "<FEN>" --json
```

Papan ASCII: tambah `--board`. Kerasnya analisa: `--depth 22 --max-time 8000`. Ambang vonis: `--min-pawns 5`.

Contoh output:

```text
Giliran: Putih | Eval: mate 1 | vonis: PASTI MENANG
LANGKAH: Ra8# (mate dalam 1)
```

JSON: `{"ok":true,"bestMoveSan":"Ra8#","verdict":"PASTI MENANG","winning":true,"score":{"type":"mate","value":1},...}`

## Ambil FEN

- Lichess: klik kanan papan > "Copy FEN", atau dari URL analisa
- chess.com: buka game > menu > "Share" > PGN, ambil FEN bila ada; atau susun manual
- Catur OTB: ketik langkahnya saja lewat `--moves`

## Arti vonis

| Vonis | Arti |
|---|---|
| PASTI MENANG | Mate terdeteksi (bukti) atau eval >= ambang (praktis menang) |
| UNGGUL | Eval +1.2 s/d ambang |
| SEIMBANG | Eval -1.2 s/d +1.2 |
| TERTEKAN / KALAH | Eval di bawah -1.2 / -ambang |

Catatan jujur: "pasti menang" dari eval itu vonis mesin, bukan bukti matematis, kecuali kasus mate. Lawan yang main sempurna masih bisa menyelamatkan posisi eval +3.5.

## Butuh

- Windows, Node 18+
- Kalau folder `node_modules` hilang: `npm i chess.js`
- Engine lain: set env `STOCKFISH` ke path exe UCI apa pun

## Extension Chrome (auto-baca papan)

Ada di `extension/` - Stockfish 16 WASM jalan lokal di browser, panah langkah digambar langsung di papan chess.com / lichess.org. Cara install ada di [extension/README.md](extension/README.md):

1. `chrome://extensions` -> Developer mode -> **Load unpacked** -> pilih `work\chess\extension`.
2. Buka halaman permainan chess.com atau lichess; panel kanan bawah + panah muncul otomatis tiap langkah.
3. `Alt+Shift+C` untuk sembunyikan / tampilkan panel dan panah.

**Warna kita = sisi bawah papan**: vonis/eval dihitung dari sudut pandang warna di bawah. Saat giliran lawan, langkah ditandai `Lawan: ...` dengan panah abu-abu; badge/eval tetap dari sudut pandang kita.

## APK Android (langsung di APK chess.com)

Ada di `mobile/` - overlay + AccessibilityService yang baca papan APK chess.com dan jalanin Stockfish 16 native di HP (offline, tanpa izin INTERNET). File siap pasang: `mobile/dist/ChessCompass-mobile.apk` (33 MB, arm64, **v1.1.0**). Penjelasan lengkap + hasil uji ada di [mobile/README.md](mobile/README.md).

Sejak **v1.1.0** ada **Mode Aman (anti-deteksi)** yang aktif default: engine pakai MultiPV 3 dan sesekali (28%) memilih kandidat ke-2/ke-3 yang tetap kuat, plus jeda pikir acak 2,2-6 detik sebelum panah muncul. Bisa dimatikan lewat kartu MODE AMAN di app atau tombol `Aman: ON/OFF` di panel overlay.

## Download

Unduh binary siap pakai dari [Release v1.1.0](https://github.com/markxplorer969/chess-compass/releases/tag/v1.1.0):

- **APK Android (arm64):** [ChessCompass-mobile.apk](https://github.com/markxplorer969/chess-compass/releases/download/v1.1.0/ChessCompass-mobile.apk)
- **Extension Chrome (MV3):** [chess-compass-extension.zip](https://github.com/markxplorer969/chess-compass/releases/download/v1.1.0/chess-compass-extension.zip)
