# Keselamatan

farmclaude ialah projek bebas, **bukan app rasmi Anthropic**.

*English summary: report vulnerabilities through GitHub private vulnerability reporting, never in a public issue. farmclaude's own code has no telemetry; logins stay in the app's local WebView profiles. The components it relies on (WebView, claude.ai, GitHub) have their own data practices.*

## Lapor isu keselamatan

Guna GitHub private vulnerability reporting: buka tab **Security**, tekan **Report a vulnerability**, atau terus ke <https://github.com/pakudin999/farmclaude/security/advisories/new>.

Jangan buka issue awam untuk butiran kelemahan. Kalau butang itu tak ada, buka issue yang cuma minta saluran peribadi, tanpa sebarang butiran.

Sertakan:

- platform (Android atau Windows) dan nombor binaan atau commit;
- langkah untuk ulang masalah, dan kesannya.

Jangan sekali-kali hantar kata laluan, cookie, token, fail profil WebView atau kandungan chat sebenar. Uji dengan akaun sendiri sahaja.

Pembetulan dibuat pada versi terbaru. Versi lama tak diselenggara. Tiada jaminan masa balasan.

## Apa yang app ini buat dengan data

Ini berdasarkan kod dalam repo.

**Login**

- Setiap akaun ada profil WebView sendiri di peranti. Kod farmclaude tak baca atau hantar cookie, token atau kata laluan ke mana-mana pelayan. WebView menghantarnya ke laman yang berkenaan, macam pelayar biasa.
- Windows: data di `%LOCALAPPDATA%\local.farmclaude.desktop`. farmclaude tak tambah enkripsi sendiri, jadi sesiapa yang boleh masuk akaun Windows kau patut dianggap boleh guna login itu.
- Android: data dalam storan peribadi app. `allowBackup="false"` ditetapkan. Pada Android 12 ke atas, tetapan ini mungkin tak menghalang pemindahan terus antara peranti yang disediakan pengeluar telefon.
- Buang akaun: Windows memadam profil WebView2. Android memadam cookie, storan web dan cache serta-merta, dan folder profil pada pelancaran seterusnya.

**Rangkaian**

- Tiada telemetri, analitik atau pelaporan ranap dalam kod farmclaude.
- Android System WebView, Microsoft Edge WebView2 dan claude.ai ada amalan data sendiri yang tak dikawal oleh farmclaude.
- **Semakan kemas kini (Android sahaja):** semasa app dibuka, ia ambil `versi.txt` dari GitHub Releases repo ini. Tiada data akaun dihantar, tetapi GitHub akan nampak alamat IP dan maklumat sambungan biasa. Kalau ada versi baru, app tanya dulu; muat turun dibuka dalam pelayar. Versi Windows tak semak kemas kini.

**Skrip kesan butang Stop (Android sahaja)**

Untuk notifikasi "sedang menjawab", app masukkan skrip kecil ke halaman `https://claude.ai`. Skrip itu semak sama ada butang berlabel `Stop response` wujud, dan bandingkan laluan halaman supaya tukar halaman tak dikira "siap". Ia hantar status `0`, `1` atau `2` kepada app dalam telefon. Ia tak baca teks chat dan tak klik apa-apa. Lihat `WATCHER` dalam `MainActivity.java`.

**Had navigasi**

Panel akaun hanya benarkan halaman utama `https` pada `claude.ai`, `claude.com`, `anthropic.com` dan subdomainnya. Ini had navigasi, bukan tembok api: halaman itu masih boleh muat sumber dari domain lain.

## Sahkan muat turun

Muat turun dari halaman [Releases](https://github.com/pakudin999/farmclaude/releases) repo ini sahaja. Setiap release automatik disertakan fail `.sha256`.
