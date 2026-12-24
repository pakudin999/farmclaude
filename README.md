# farmclaude

Satu app untuk banyak akaun claude.ai, setiap satu dengan login sendiri. Ada versi Android (Java, WebView) dan Windows (Rust, Tauri 2).

**Bukan app rasmi Anthropic.** Projek bebas, tidak berkaitan dengan atau disokong oleh Anthropic. Dibina dengan bantuan AI.

## Ciri

- Banyak akaun terasing: setiap akaun ada profil WebView sendiri, jadi login tak bercampur.
- Tambah, tukar nama dan buang akaun.
- Tag berwarna pada akaun (sehingga 16 huruf, 8 warna).
- Hanya claude.ai, claude.com dan anthropic.com boleh dibuka dalam panel akaun.
- Windows sahaja: tab dan bar URL. Tab baru guna login akaun yang sama (had 12 tab setiap akaun).
- Butang **Usage** (Windows dan Android) buka halaman usage Claude untuk akaun yang dipilih. Pelan Free mungkin tak nampak halaman itu.
- Android: kekal hidup di latar dengan notifikasi setiap akaun yang sedang menjawab (boleh tekan **Henti**). Sesetengah telefon tetap matikan app latar.
- Android: notis bila ada versi baru.

## Pasang di Android

Perlu Android 8.0 ke atas.

1. Muat turun [farmclaude.apk](https://github.com/pakudin999/farmclaude/releases/latest/download/farmclaude.apk).
2. Buka fail itu. Kalau Android minta, benarkan pemasangan daripada app yang kau guna (contoh Chrome atau Files).
3. Buka farmclaude, tambah akaun, dan login guna **e-mel**.

Kalau app kata WebView telefon tak sokong profil berasingan, kemas kini "Android System WebView" di Play Store.

## Windows

Belum ada muat turun awam. Fail `farmclaude.exe` cuma ada sebagai artifact GitHub Actions: buka tab **Actions**, pilih workflow **bina**, buka satu run yang berjaya, dan muat turun `farmclaude-windows`. Perlu login GitHub, dan artifact disimpan 14 hari sahaja. Komputer perlu ada WebView2 Runtime.

## Bina sendiri

**Windows.** Perlu Rust (MSVC), C++ Build Tools dengan Windows SDK, dan WebView2 Runtime.

```
cd src-tauri
cargo test
cargo build --release
```

Hasil: `src-tauri/target/release/farmclaude.exe`

**Android.** Perlu JDK (CI guna 21), Android SDK 36 dan Gradle (CI guna 9.9.4; repo tiada Gradle wrapper).

```
cd android
gradle assembleDebug
```

Hasil: `android/app/build/outputs/apk/debug/app-debug.apk`

Binaan sendiri ditandatangani dengan kunci lain, jadi ia tak boleh dipasang menimpa APK awam.

## Di mana data login disimpan

- **Windows:** `%LOCALAPPDATA%\local.farmclaude.desktop`. Sesiapa yang boleh masuk akaun Windows kau boleh guna login itu.
- **Android:** dalam storan peribadi app di telefon. Sandaran Android dimatikan untuk app ini. Uninstall app akan padam login.
- farmclaude tak simpan kata laluan dan tiada telemetri.
- "Buang" akaun memadam data login akaun itu dari app.

## Had

- Login Google dan Apple disekat. Guna e-mel.
- Android belum boleh muat turun fail (muat naik fail boleh).
- Windows: tab tak dipulihkan selepas app ditutup.
- Satu akaun untuk satu orang. Jangan kongsi login.
