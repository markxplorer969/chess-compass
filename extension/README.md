# Chess Compass - extension Chrome (Stockfish lokal)

Extension Chrome (Manifest V3) yang **nempel di chess.com dan lichess.org**:
- baca papan otomatis tiap langkah (tidak perlu tempel FEN),
- hitung langkah terbaik dengan **Stockfish 16 NNUE** yang jalan di dalam browser (offline, tidak kirim posisi ke server mana pun),
- gambar **panah langkah** langsung di atas papan,
- tampilkan panel vonis: `PASTI MENANG` / `UNGGUL` / `SEIMBANG` / `TERTEKAN` / `KALAH`.

## Install (sekali saja)

1. Buka `chrome://extensions` di Chrome / Edge / Brave.
2. Nyalakan **Developer mode** (kanan atas).
3. Klik **Load unpacked**, pilih folder:
   `work\chess\extension`
4. Buka / refresh halaman chess.com atau lichess.org. Panel **Chess Compass** muncul di kanan bawah; panah muncul begitu hasil analisa selesai (1-3 detik).

## Cara pakai

- Main seperti biasa. Setiap posisi berubah, extension otomatis baca ulang papan dan menganalisa lagi.
- **Warna kita = sisi bawah papan** (papan di-flip berarti kita Hitam). Ini yang dipakai buat vonis dan eval.
- **Panah** = langkah terbaik Stockfish untuk pemain yang sedang jalan. Kalau **giliran kita**, panah berwarna (hijau = posisi menang, biru = imbang/unggul, merah = tertekan/kalah) dan langkahnya pakai `★` kalau `PASTI MENANG`. Kalau **giliran lawan**, panah abu-abu dan labelnya `Lawan: ...` (prediksi langkah lawan), sedangkan badge/eval tetap dari sudut pandang kita.
- **Panel kanan bawah**:
  - `Eval` + `vonis` dihitung dari sudut pandang **warna kita (sisi bawah papan)**. Saat giliran lawan, skor engine dibalik supaya vonis tidak tertukar.
  - `depth` dan `pv` = kedalaman analisa dan 5 langkah varian utama.
  - `baca papan` / `baca riwayat langkah` = sumber posisi (riwayat langkah = FEN hasil replay SAN, paling akurat untuk hak castling & en passant).
  - **Dropdown kekuatan**: Cepat (depth 14, 1.2 dtk), Normal (depth 18, 2.5 dtk), Dalam (depth 22, 5 dtk).
  - **Giliran: Putih/Hitam**: hanya muncul di papan tanpa riwayat langkah (mis. analysis board dengan FEN custom) untuk membalik giliran manual.
- **Alt+Shift+C** atau tombol `×`: sembunyikan panel + panah. Klik ikon kuda `♞` di kanan bawah untuk membuka lagi.

## Situs yang didukung

| Situs | Baca papan | Giliran | Riwayat langkah |
|---|---|---|---|
| chess.com (`wc-chess-board`) | class `square-xy` + `piece` | class warna langkah terakhir di `wc-move-list` | ya, `.main-line-row > .node` |
| lichess.org (`cg-board`) | transform posisi `piece` + orientasi `.cg-wrap` | clock `.rclock.running`, FEN di URL `/analysis/...`, atau paritas langkah | kalau `.movelist` ada |

- Papan yang di-flip (hitam di bawah) sudah ditangani: koordinat panah menyesuaikan orientasi.
- Chess960 / varian lain belum diuji.

## Batasan jujur

- `PASTI MENANG` untuk eval >= +3.5 (bisa diubah lewat `chrome.storage.local` kunci `ccSettings.minPawns`) adalah vonis mesin, bukan bukti matematis, kecuali kasus mate.
- Kalau situs mengganti struktur DOM-nya, selector di `src/content.js` mungkin perlu disesuaikan.
- Posisi tanpa riwayat langkah (FEN custom): hak castling ditebak dari posisi raja + benteng di kotak awal, en passant tidak terbaca.
- Extension membaca layar, bukan koneksi game; tetap butuh halaman permainan terbuka di Chrome.
- Stockfish yang dipakai: `stockfish-nnue-16-single` (single-thread) + net NNUE `nn-5af11540bbfe.nnue` utuh (40 MB, sha256 `5af11540bbfe...a8929b`) dari paket npm `stockfish@16.0.0`; chess.js 1.4.0 untuk validasi SAN.
- `src/engine/stockfish-nnue-16-single.js` sudah dibersihkan dari header komentar yang rawan terpotong saat copy-paste: file sekarang langsung mulai `!function(){...` (tetap JS valid). Kalau kamu punya salinan lama yang diawali `*/`, ganti dengan file dari zip ini.

## Struktur file

```
extension/
  manifest.json
  src/
    background.js        relay pesan content <-> offscreen
    content.js           baca papan, panel UI, panah, auto-update
    offscreen.html       host engine (origin extension penuh)
    engine-frame.js      Stockfish UCI + replay SAN via chess.js
    lib/chess.mjs        chess.js 1.4.0
    engine/
      stockfish-nnue-16-single.js
      stockfish-nnue-16-single.wasm
      nn-5af11540bbfe.nnue
```

## Troubleshooting

- **Panel bilang "Mencari papan..."**: pastikan halaman permainan/analysis sudah terbuka dan papan terlihat; refresh halaman setelah load extension.
- **"Engine error"**: buka `chrome://extensions` -> Chess Compass -> Service worker / Errors; pastikan file `src/engine/*` lengkap.
- **Hasil terasa lambat**: pilih preset `Cepat`, atau turunkan `movetime` di kode. Di game bullet, analisa bisa tertinggal karena default 2.5 detik per langkah.
- Setelah mengubah file extension: klik **Reload** di `chrome://extensions`, lalu refresh tab chess.
