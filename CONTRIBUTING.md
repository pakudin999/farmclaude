# Menyumbang kepada farmclaude

Terima kasih sebab nak bantu. farmclaude ialah projek bebas, **bukan app rasmi Anthropic**.

*English summary: bug reports and small, focused pull requests are welcome. We reject anything that bypasses usage limits or terms of service, automates the site, or shares or exports login sessions. Report security issues privately (see [SECURITY.md](SECURITY.md)).*

## Skop

Tujuan app: seorang pengguna urus akaun claude.ai miliknya, setiap satu dengan login berasingan, dan guna sendiri secara manual.

## Ciri yang akan ditolak

- **Memintas had atau terma:** elak had penggunaan, tukar akaun automatik bila kena had, gabung kuota, elak sekatan atau pengesanan, atau apa-apa yang melanggar terma Anthropic.
- **Automasi laman:** auto-klik, auto-taip, hantar prompt berjadual atau pukal, ambil (scrape) kandungan chat atau penggunaan, atau panggil API dalaman claude.ai.
- **Kongsi atau eksport sesi:** eksport, import, sandar, segerak atau pindah cookie, token atau profil WebView; kongsi satu login antara orang.
- Telemetri atau analitik.
- Melonggarkan had domain, atau memberi laman luar akses kepada fungsi app.

Skrip kesan butang Stop di Android cuma semak sama ada butang itu wujud. Jangan luaskan ia untuk baca kandungan atau klik apa-apa.

Kalau tak pasti sesuatu idea masuk skop, buka issue dulu sebelum tulis kod.

## Lapor pepijat

Buka issue: platform, versi Android atau Windows, nombor binaan, langkah untuk ulang, apa dijangka dan apa berlaku. Buang maklumat peribadi daripada tangkapan skrin.

Isu keselamatan jangan dibuka sebagai issue awam. Ikut [SECURITY.md](SECURITY.md).

## Pull request

- Satu perubahan setiap PR, sekecil yang boleh. Terangkan sebab dan cara kau uji.
- Teks dalam app dan komen kod dalam Bahasa Melayu, ikut gaya sedia ada.
- Elak dependency baru kalau boleh.
- Jangan commit kunci tandatangan, rahsia atau data login.
- Jangan ubah `applicationId` Android atau `identifier` Windows: data login pengguna bergantung padanya.

## Bina dan uji

Keperluan ada dalam [README.md](README.md#bina-sendiri).

```
cd src-tauri
cargo test
cargo build --release
```

```
cd android
gradle assembleDebug
```

Projek Android belum ada ujian automatik, jadi uji pada telefon atau emulator dan nyatakan dalam PR.
