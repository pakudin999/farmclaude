# farmclaude

Workspace desktop (Windows) untuk akaun claude.ai, setiap satu dalam profil WebView2 berasingan. Dibina dengan Rust dan Tauri 2.

## Apa yang ada

- Sidebar akaun: tambah, tukar nama, buang.
- Tab dan bar URL; tab baru guna login akaun yang sama (had 12 setiap akaun).
- Hanya claude.ai, claude.com dan anthropic.com dibuka. Login guna e-mel; login Google dan Apple disekat.

## Data kau

- Sesi login disimpan di `%LOCALAPPDATA%\\local.farmclaude.desktop`. Sesiapa yang boleh masuk akaun Windows kau boleh menggunakannya.
- Kata laluan tak disimpan oleh farmclaude. "Buang" memadam data login akaun itu.
- Tiada telemetri, tiada automasi, tiada penyamaran cap jari.

## Had

- Tab tak dipulihkan selepas app ditutup.
- Satu akaun untuk satu orang. Jangan kongsi login.
- Projek bebas, tidak berkaitan dengan atau disokong oleh Anthropic. Dibina dengan bantuan AI.

## Bina

Perlu Rust (MSVC), C++ Build Tools dengan Windows SDK, dan WebView2 Runtime.

```
cd src-tauri
cargo test
cargo build --release
```

Hasil: `src-tauri/target/release/farmclaude.exe`
