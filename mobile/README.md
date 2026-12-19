# Chess Compass Mobile - APK Android (overlay buat APK chess.com)

Versi HP dari Chess Compass: **APK Android yang nempel di APK chess.com** lewat overlay + AccessibilityService.
- baca papan otomatis tiap langkah dari label kotak chess.com (tanpa screenshot, tanpa root),
- hitung langkah terbaik pakai **Stockfish 16 NNUE** yang jalan di dalam APK (offline, tanpa izin INTERNET),
- gambar **panah langkah** + panel vonis `PASTI MENANG` / `UNGGUL` / `SEIMBANG` / `TERTEKAN` / `KALAH`,
- **warna kita = sisi bawah papan** (papan normal = kita Putih; papan flip = kita Hitam).

File APK: `dist/ChessCompass-mobile.apk` (33 MB, arm64-v8a, minSdk 24 / Android 7+, targetSdk 34). Versi terbaru: **v1.1.0** (tambah Mode Aman anti-deteksi).

## Install di HP (sekali saja)

1. Kirim / buka `ChessCompass-mobile.apk` di HP, lalu install (izinkan **Install unknown apps** kalau diminta).
2. Buka app **Chess Compass**.
3. **Langkah 1 - izin overlay**: tombol *Buka izin overlay* -> aktifkan *Display over other apps / Tampilkan di atas aplikasi lain*.
4. **Langkah 2 - service aksesibilitas**: tombol *Buka Aksesibilitas* -> pilih **Chess Compass** -> aktifkan.
   - Di **Android 13+**, kalau Chess Compass abu-abu/tidak bisa diaktifkan (aplikasi sideload): buka *Info aplikasi* -> tombol titik tiga kanan atas -> **Izinkan pengaturan terbatas**, lalu aktifkan lagi.
5. Balik ke app; kedua status harus **AKTIF**. (Opsional: tekan *Tes Engine* -> harus muncul `Ra8# · PASTI MENANG (mate 1)`.)
6. Buka **chess.com**, main vs bot / live / puzzle. Panel + panah muncul otomatis.

## Cara pakai di chess.com

- **Giliran kita**: baris langkah hijau/biru/merah berisi langkah terbaik; panah di papan menunjuk langkah itu. Kalau `PASTI MENANG`, langkah diawali `★` dan panah hijau.
- **Giliran lawan**: baris langkah jadi `Lawan: ...`, panah abu-abu = prediksi langkah lawan. Badge/eval tetap dari sudut pandang kita, jadi vonis tidak tertukar.
- **Eval** selalu dari sudut pandang warna kita (sisi bawah papan).
- Panel bisa **digeser** lewat header; tombol **–** menyusutkan panel jadi koin `♞` (masih bisa digeser, tap `♞` buat buka lagi).
- Tombol preset di panel (dan di app) mengganti kekuatan:
  - **Cepat**: depth 14, 1.2 detik per langkah
  - **Normal**: depth 18, 2.5 detik (default)
  - **Dalam**: depth 22, 5 detik
- Sumber posisi:
  - `riwayat langkah` = SAN move list chess.com di-replay -> FEN exact (castling, en passant, giliran).
  - `papan` = susunan papan saja (puzzle / kalau move list tidak terbaca); hak castling ditebak dari raja + benteng di kotak awal, en passant dideteksi dari langkah dobel pion.
- Kalau HP mematikan service saat layar mati: matikan optimasi baterai (Battery optimization -> Not optimized) untuk Chess Compass dan izinkan autostart kalau merek HP kamu punya fitur itu.

## Mode Aman (anti-deteksi) - v1.1.0

Mode Aman aktif secara default dan bisa diubah dari kartu **MODE AMAN** di app atau tombol **Aman: ON/OFF** di panel overlay.

- **Variasi langkah**: engine jalan dengan `MultiPV 3` (3 kandidat terbaik). Pada giliran kita, dengan peluang 28% overlay memilih kandidat ke-2 (70%) atau ke-3 (30%) asal kerugian eval <= 0.45 pawn (rank 2) / <= 0.80 pawn (rank 3). Kalau posisi sudah menang > +3.0, ambang dilonggarkan jadi 0.9 / 1.6 pawn. Posisi kalah (eval < -0.5) atau ada mate paksa tetap pakai langkah terbaik.
- **Jeda pikir**: panah + langkah baru muncul setelah total waktu pikir acak 2,2-6,0 detik sejak papan berubah (termasuk waktu engine). Selama menunggu, panel menampilkan `Menghitung...` dengan penanda `· aman`. Giliran lawan tidak diberi jeda (prediksi langsung tampil).
- **Label service dinetralkan**: service aksesibilitas muncul sebagai **Papan Bantuan** dengan deskripsi generik, bukan "Chess Compass"/"Stockfish". Di panel, indikator `· aman` dan tombol `Aman: ON` hanya muncul saat mode aktif.
- Matikan Mode Aman untuk perilaku lama (langkah terbaik murni, tanpa jeda).

Catatan jujur: ini mengurangi sinyal statistik yang biasa dipakai deteksi kecurangan (akurasi 100%, langkah engine identik, waktu tetap), tapi bukan jaminan bebas ban. Faktor lain seperti pemakaian tiap game, selalu menang telak, atau aplikasi overlay itu sendiri tetap berisiko. Pakai wajar.

## Yang sudah diuji `[terbukti]`

Diuji di LDPlayer 9 (Android 9, x86_64 + translasi ARM) dengan **chess.com 4.10.38**:
- Panel + panah muncul otomatis di game vs bot, puzzle, dan saat resume tanpa tap apa pun.
- Alur bot Putih: `e4`, `Nf3`, `d4` -> overlay update tiap langkah; setelah `d4 cxd4` rekomendasi berubah jadi `Nxd4` + panah f3-d4; sumber `riwayat langkah`.
- Bot Hitam (papan flip): rekomendasi `e5`/`Nc6`/`Nf6`, panah mengikuti orientasi flip.
- Sudut pandang warna kita: saat giliran lawan panel menampilkan `Lawan: d4`, badge `TERTEKAN`, `Eval -1.60 · lawan jalan (Putih)` dengan panah abu-abu; saat giliran kita `Eval -0.39 · giliranmu (Hitam)`.
- Puzzle: posisi menang menampilkan `★ Nf5+`, badge hijau `PASTI MENANG`, `Eval +4.66`, panah hijau e3-f5.
- Undo (`Urung`): papan + rekomendasi balik sesuai posisi sebelumnya.
- Panel collapse/expand, drag (expanded maupun pill `♞`), preset Cepat/Normal/Dalam (depth & label berubah, posisi dianalisa ulang).
- Tes engine mate-in-1: `Ra8# · PASTI MENANG (mate 1) · depth 14`.
- Overlay hilang saat pindah ke halaman tanpa papan (home / setup bot / tab Teka-Teki) dan muncul lagi saat masuk permainan.
- Izin overlay + aksesibilitas terbaca `AKTIF` di layar setup.
- **v1.1.0** di LDPlayer 9 (Android 9, chess.com 4.10.38, tamu + bot Grook 300):
  - `Mode Aman: ON` tampil di app; service terdaftar sebagai `Papan Bantuan`.
  - Main `e4`, bot balas `d5`: sekitar 3 dtk setelah papan berubah panel masih `Menghitung...` (jeda aktif), lalu hasil `c3` + panah c2-c3 muncul (sekitar 6 dtk) dengan `Eval +0.30`, `depth 14`, penanda `· aman`.
  - Tap `Aman: ON` di panel -> berubah `Aman: OFF`, hasil langsung dianalisa ulang tanpa penanda `· aman`; tap lagi kembali ON.
  - Tes engine mate-in-1 di app: `Ra8# · PASTI MENANG (mate 1) · depth 14`.
- **v1.1.0** uji logika `Humanizer` (200.000 undian): variasi total 28% (rank2 19.6%, rank3 8.5%), posisi kalah/mate paksa selalu langkah terbaik, ambang longgar saat menang besar, jeda 2200-6000 ms saat engine 0 dtk dan minimal 180 ms saat analisa lama. Semua lolos.

## Yang belum diuji

- Belum dites di HP fisik (baru emulator Android 9). Perilaku OEM Android 10-15 (autostart, battery saver, restricted settings Android 13+) belum diverifikasi.
- Efektivitas Mode Aman menurunkan risiko ban belum diukur ke akun live (baru uji fungsi + simulasi statistik offline). Nama paket `com.chesscompass.mobile` juga masih bisa dibaca aplikasi lain; label service sudah generik.
- Mode live vs manusia belum dites (matchmaking tidak sempat dapat lawan di emulator); papan yang dipakai sama dengan bot/puzzle.
- APK **lichess** belum ditangani (baru `com.chess`). Bisa ditambah nanti setelah pohon accessibility-nya dicek.
- Locale selain Indonesia: tabel kata `LocaleTable` diambil dari 46 locale strings.xml chess.com, tapi baru diuji di locale Indonesia.
- HP 32-bit / armv7 belum disertakan (APK hanya berisi `arm64-v8a`). Chess.com 4.10.38 sendiri butuh Android 9+.
- Chess960 / varian lain belum ditangani.

## Teknis singkat

- Aksesibilitas: di activity permainan chess.com tiap kotak adalah View dengan `contentDescription` seperti `Putih Pion di e2`, `Hitam Kuda di b8`, `a6, kosong` (format dari string `accessibility_piece_on_square` / `accessibility_empty_square`; semua 46 locale di-generate ke `LocaleTable.java`).
- Engine: Stockfish 16 di-compile dari source resmi (`sf_16`) pakai NDK 27 untuk `arm64-v8a`, net NNUE `nn-5af11540bbfe.nnue` di-embed di binary (`libstockfish.so`, 41.8 MB). Komunikasi UCI lewat pipe; Threads 1, Hash 16 MB.
- SAN: UCI -> SAN dan replay move list pakai `chesslib` 1.3.3 (JitPack). Catatan: `MoveList.addSanMove(s, true, true)` dipakai karena overload 1-arg menyimpan state board ThreadLocal (bug library).
- Tanpa izin INTERNET: tidak ada data posisi yang dikirim keluar.
- Source: `src/com/chesscompass/mobile/`:
  - `MainActivity.java` layar setup + tes engine
  - `ChessAccessibilityService.java` pembaca event + orkestrasi + POV warna kita
  - `BoardReader.java` parse papan + move list + fallback castling/en-passant/giliran
  - `EngineController.java` proses Stockfish UCI
  - `OverlayController.java` panel + panah + drag/collapse
  - `Humanizer.java` Mode Aman: pemilih kandidat (variasi 28%, ambang eval) + hitung sisa jeda pikir (target 2,2-6 dtk)
- `ChessUtil.java`, `Verdict.java`, `Prefs.java`, `LocaleTable.java`
- `EngineController.java` memakai `MultiPV 3` dan menyimpan kandidat rank 1-3 (`Candidate`) untuk `Humanizer`; `ChessAccessibilityService.java` menahan hasil (`scheduleShow`) selama jeda pikir saat giliran kita.

## Build ulang (tanpa Gradle)

Butuh Android SDK build-tools 34 + 36, platform android-34, JDK 21, dan library Stockfish arm64 hasil compile NDK (sudah ada di `jniLibs/arm64-v8a/libstockfish.so`):

```bash
python tools/build.py
# hasil: dist/ChessCompass-mobile.apk (arm64-v8a)
python tools/build.py --universal
# hasil: dist/ChessCompass-mobile-universal.apk (arm64-v8a + x86_64, untuk emulator)
```

`tools/gen_locale_table.py` membuat ulang `LocaleTable.java` dari hasil decode `strings.xml` APK chess.com (butuh folder hasil apktool di `C:/Temp/opencode/chess-dec/res`).
