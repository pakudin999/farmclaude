#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod profiles;
mod tabs;

use profiles::{Profile, Store};
use serde::Serialize;
use std::{sync::{Mutex, MutexGuard}, time::Duration};
use tabs::Tabs;
use tauri::{
    webview::{NewWindowResponse, WebviewBuilder},
    window::WindowBuilder,
    AppHandle, Emitter, LogicalPosition, LogicalSize, Manager, State, Url, WebviewUrl, WindowEvent,
};

const SIDEBAR: f64 = 220.0;
/// Tinggi baris tab + bar URL; sama dengan --h-tabs + --h-address dalam tokens.css.
const BAR: f64 = 80.0;
const HOME: &str = "https://claude.ai/";
/// Domain Guard: hanya laman ini boleh dibuka dalam panel akaun.
const ALLOWED: [&str; 3] = ["claude.ai", "claude.com", "anthropic.com"];
/// Had tab setiap akaun, supaya memori tak habis.
const MAX_TABS: usize = 12;

struct AppState {
    store: Mutex<Store>,
    /// Kunci ini tak boleh dipegang semasa memanggil webview: thread utama juga menggunakannya.
    tabs: Mutex<Tabs>,
    /// Satu operasi tab pada satu masa. Thread utama tak pernah ambil kunci ini.
    busy: Mutex<()>,
}

fn allowed(url: &Url) -> bool {
    url.scheme() == "https"
        && url.host_str().is_some_and(|host| {
            ALLOWED.iter().any(|d| host == *d || host.ends_with(&format!(".{d}")))
        })
}

/// Tukar teks bar URL kepada URL yang dibenarkan.
fn parse_address(input: &str) -> Result<Url, String> {
    let input = input.trim();
    let full = if input.contains("://") { input.to_owned() } else { format!("https://{input}") };
    let url = Url::parse(&full).map_err(|_| "Alamat tak sah.".to_string())?;
    if allowed(&url) {
        Ok(url)
    } else {
        Err("Disekat: hanya claude.ai, claude.com dan anthropic.com.".into())
    }
}

/// Catat pautan yang disekat supaya bar boleh memberitahu pengguna.
fn note_blocked(app: &AppHandle, url: &Url) {
    if let (Some(host), Ok(mut tabs)) = (url.host_str(), app.state::<AppState>().tabs.lock()) {
        let login = ["accounts.google.com", "appleid.apple.com"].contains(&host);
        let hint = if login { " Untuk login, guna e-mel." } else { "" };
        tabs.blocked = Some(format!("Disekat: {host}.{hint}"));
    }
}

fn is_tab(name: &str) -> bool {
    name.starts_with("tab-")
}

fn text<E: std::fmt::Display>(e: E) -> String {
    e.to_string()
}

fn lock<T>(mutex: &Mutex<T>) -> Result<MutexGuard<'_, T>, String> {
    mutex.lock().map_err(text)
}

/// Benar bila tiada tab untuk dipaparkan; bar kemudian mengisi ruang kanan dengan skrin sambutan.
fn no_tab(app: &AppHandle) -> bool {
    let Some(state) = app.try_state::<AppState>() else { return true };
    let Ok(tabs) = state.tabs.lock() else { return true };
    tabs.active_label().is_none()
}

/// Susun sidebar, bar dan tab ikut saiz tetingkap semasa.
fn layout(app: &AppHandle) -> tauri::Result<()> {
    let Some(window) = app.get_window("main") else { return Ok(()) };
    let size = window.inner_size()?.to_logical::<f64>(window.scale_factor()?);
    let width = (size.width - SIDEBAR).max(0.0);
    let bar = if no_tab(app) { size.height } else { BAR };
    for (name, view) in app.webviews() {
        let (x, y, w, h) = match name.as_str() {
            "ui" => (0.0, 0.0, SIDEBAR, size.height),
            "bar" => (SIDEBAR, 0.0, width, bar),
            _ => (SIDEBAR, BAR, width, (size.height - BAR).max(0.0)),
        };
        view.set_position(LogicalPosition::new(x, y))?;
        view.set_size(LogicalSize::new(w, h))?;
    }
    Ok(())
}

/// Paparkan tab aktif sahaja. `focus` hanya bila pengguna sendiri memilih tab, supaya
/// huruf yang sedang ditaip di sidebar tak melompat ke dalam laman.
fn show_active(app: &AppHandle, focus: bool) -> Result<(), String> {
    let active = lock(&app.state::<AppState>().tabs)?.active_label();
    for (name, view) in app.webviews() {
        if Some(&name) == active.as_ref() {
            view.show().map_err(text)?;
            if focus {
                view.set_focus().map_err(text)?;
            }
        } else if is_tab(&name) {
            view.hide().map_err(text)?;
        }
    }
    layout(app).map_err(text)?;
    app.emit_to("bar", "tabs", ()).map_err(text)
}

/// Tab baru dalam profil yang sama: kongsi profil WebView2, jadi kongsi sesi login.
fn create_tab(app: &AppHandle, profile: uuid::Uuid, url: Url) -> Result<(), String> {
    let window = app.get_window("main").ok_or("Tetingkap tiada.")?;
    let state = app.state::<AppState>();
    let label = {
        let mut tabs = lock(&state.tabs)?;
        if tabs.is_deleting(profile) {
            return Err("Akaun sedang dibuang.".into());
        }
        if tabs.count(profile) >= MAX_TABS {
            return Err(format!("Had {MAX_TABS} tab setiap akaun. Tutup satu dulu."));
        }
        tabs.add(profile)
    };
    let (nav_app, popup_app) = (app.clone(), app.clone());
    let builder = WebviewBuilder::new(label.clone(), WebviewUrl::External(url))
        .profile_identifier(profile.into_bytes())
        .focused(false)
        .on_navigation(move |url| {
            let ok = allowed(url) || url.as_str() == "about:blank";
            if !ok {
                note_blocked(&nav_app, url);
            }
            ok
        })
        .on_new_window(move |url, _| {
            // Pautan "buka tab baru" jadi tab app. Thread lain supaya tak deadlock.
            if allowed(&url) {
                let app = popup_app.clone();
                std::thread::spawn(move || {
                    let opened = lock(&app.state::<AppState>().busy).and_then(|_busy| {
                        create_tab(&app, profile, url)?;
                        show_active(&app, false)
                    });
                    if let Err(e) = opened {
                        eprintln!("tab baru gagal: {e}");
                    }
                });
            } else {
                note_blocked(&popup_app, &url);
            }
            NewWindowResponse::Deny
        })
        .on_document_title_changed(|view, title| {
            if let Ok(mut tabs) = view.state::<AppState>().tabs.lock() {
                tabs.set_title(view.label(), title);
            }
            let _ = view.emit_to("bar", "tabs", ());
        });
    let added = window.add_child(
        builder,
        LogicalPosition::new(SIDEBAR, BAR),
        LogicalSize::new(800.0, 600.0),
    );
    if let Err(e) = added {
        lock(&app.state::<AppState>().tabs)?.remove(&label);
        return Err(text(e));
    }
    Ok(())
}

fn home() -> Result<Url, String> {
    Url::parse(HOME).map_err(text)
}

#[tauri::command]
async fn list_profiles(state: State<'_, AppState>) -> Result<Vec<Profile>, String> {
    Ok(lock(&state.store)?.profiles.clone())
}

fn clean_name(name: &str) -> Result<&str, String> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 40 {
        return Err("Nama mesti 1 hingga 40 huruf.".into());
    }
    Ok(name)
}

/// Amaran semasa mula (senarai akaun dipulihkan), dipaparkan sekali di sidebar.
#[tauri::command]
async fn startup_warning(state: State<'_, AppState>) -> Result<Option<String>, String> {
    Ok(lock(&state.store)?.warning.take())
}

#[tauri::command]
async fn add_profile(name: String, state: State<'_, AppState>) -> Result<Profile, String> {
    lock(&state.store)?.add(clean_name(&name)?).map_err(text)
}

#[tauri::command]
async fn rename_profile(id: uuid::Uuid, name: String, state: State<'_, AppState>) -> Result<Profile, String> {
    let renamed = lock(&state.store)?.rename(id, clean_name(&name)?).map_err(text)?;
    renamed.ok_or_else(|| "Profil tak dijumpai.".into())
}

/// Tag kosong membuang tag. Warna ialah indeks palet 0 hingga 7.
#[tauri::command]
async fn set_tag(id: uuid::Uuid, tag: String, color: u8, state: State<'_, AppState>) -> Result<Profile, String> {
    let tag = tag.trim();
    if tag.chars().count() > 16 || color > 7 {
        return Err("Tag mesti 16 huruf atau kurang.".into());
    }
    let (tag, color) = if tag.is_empty() { (None, None) } else { (Some(tag.to_owned()), Some(color)) };
    let changed = lock(&state.store)?.set_tag(id, tag, color).map_err(text)?;
    changed.ok_or_else(|| "Profil tak dijumpai.".into())
}

/// Buang akaun. Sepanjang proses ini akaun ditanda, jadi ia tak boleh dibuka semula.
#[tauri::command]
async fn delete_profile(id: uuid::Uuid, app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    {
        let _busy = lock(&state.busy)?;
        if !lock(&state.tabs)?.start_deleting(id) {
            return Err("Akaun sedang dibuang.".into());
        }
    }
    let result = erase(id, &app, &state).await;
    lock(&state.tabs)?.stop_deleting(id);
    result
}

/// Tutup tab, padam profil WebView2 (login) dari cakera, kemudian buang dari senarai.
/// Senarai dikemas kini paling akhir, supaya kegagalan boleh dicuba semula.
async fn erase(id: uuid::Uuid, app: &AppHandle, state: &AppState) -> Result<(), String> {
    {
        let _busy = lock(&state.busy)?;
        let labels = lock(&state.tabs)?.remove_account(id);
        let mut failed = None;
        for label in labels {
            if let Some(view) = app.get_webview(&label) {
                if let Err(e) = view.close() {
                    failed = Some(text(e));
                }
            }
        }
        show_active(app, false)?;
        if let Some(e) = failed {
            return Err(e);
        }
    }
    let bytes = id.into_bytes();
    // WebView2 melepaskan profil sejurus selepas tab ditutup, jadi cuba beberapa kali.
    for attempt in 0..20 {
        if !app.fetch_profile_identifiers().await.map_err(text)?.contains(&bytes) {
            break;
        }
        match app.remove_profile(bytes).await {
            Ok(()) => break,
            Err(e) if attempt == 19 => return Err(format!("Data login belum dapat dipadam. Cuba lagi. ({e})")),
            Err(_) => tauri::async_runtime::spawn_blocking(|| std::thread::sleep(Duration::from_millis(300)))
                .await
                .map_err(text)?,
        }
    }
    lock(&state.store)?.remove(id).map_err(text)
}

// Command yang cipta webview mesti async: command segerak boleh deadlock di Windows.
#[tauri::command]
async fn open_profile(id: uuid::Uuid, app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let _busy = lock(&state.busy)?;
    if !lock(&state.store)?.profiles.iter().any(|p| p.id == id) {
        return Err("Profil tak dijumpai.".into());
    }
    let empty = {
        let mut tabs = lock(&state.tabs)?;
        if tabs.is_deleting(id) {
            return Err("Akaun sedang dibuang.".into());
        }
        tabs.open(id)
    };
    if empty {
        create_tab(&app, id, home()?)?;
    }
    show_active(&app, false)
}

#[tauri::command]
async fn new_tab(app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let _busy = lock(&state.busy)?;
    let profile = lock(&state.tabs)?.current().ok_or("Pilih akaun dulu.")?;
    create_tab(&app, profile, home()?)?;
    show_active(&app, true)
}

#[tauri::command]
async fn select_tab(label: String, app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let _busy = lock(&state.busy)?;
    lock(&state.tabs)?.select(&label)?;
    show_active(&app, true)
}

#[tauri::command]
async fn close_tab(label: String, app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let _busy = lock(&state.busy)?;
    let (profile, empty) = lock(&state.tabs)?.remove(&label).ok_or("Tab tak dijumpai.")?;
    if let Some(view) = app.get_webview(&label) {
        view.close().map_err(text)?;
    }
    // Akaun yang dibuka sentiasa ada sekurang-kurangnya satu tab.
    if empty {
        create_tab(&app, profile, home()?)?;
    }
    show_active(&app, true)
}

fn active_view(app: &AppHandle, state: &AppState) -> Result<tauri::Webview, String> {
    let label = lock(&state.tabs)?.active_label().ok_or("Pilih akaun dulu.")?;
    app.get_webview(&label).ok_or_else(|| "Tab tiada.".into())
}

#[tauri::command]
async fn go(address: String, app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let url = parse_address(&address)?;
    active_view(&app, &state)?.navigate(url).map_err(text)
}

#[tauri::command]
async fn step(action: String, app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let view = active_view(&app, &state)?;
    match action.as_str() {
        "back" => view.eval("history.back()"),
        "forward" => view.eval("history.forward()"),
        "reload" => view.reload(),
        _ => return Err("Tindakan tak dikenali.".into()),
    }
    .map_err(text)
}

#[derive(Serialize)]
struct BarState {
    tabs: Vec<tabs::TabView>,
    url: String,
    blocked: Option<String>,
}

#[tauri::command]
async fn bar_state(app: AppHandle, state: State<'_, AppState>) -> Result<BarState, String> {
    let (list, blocked) = {
        let mut tabs = lock(&state.tabs)?;
        (tabs.view(), tabs.blocked.take())
    };
    let url = match active_view(&app, &state) {
        Ok(view) => view.url().map(|u| u.to_string()).unwrap_or_default(),
        Err(_) => String::new(),
    };
    // Tab baru bermula di about:blank sebelum laman dimuat; jangan paparkannya.
    let url = if url == "about:blank" { String::new() } else { url };
    Ok(BarState { tabs: list, url, blocked })
}

/// Kotak mesej Windows: binaan keluaran tiada konsol, jadi ralat mula mesti nampak di sini.
fn alert(message: &str) {
    #[link(name = "user32")]
    extern "system" {
        fn MessageBoxW(window: *mut std::ffi::c_void, text: *const u16, caption: *const u16, kind: u32) -> i32;
    }
    let wide = |s: &str| s.encode_utf16().chain([0]).collect::<Vec<u16>>();
    let (body, title) = (wide(message), wide("farmclaude"));
    // SAFETY: kedua-dua penimbal tamat dengan sifar dan hidup sepanjang panggilan.
    unsafe { MessageBoxW(std::ptr::null_mut(), body.as_ptr(), title.as_ptr(), 0x10) };
}

/// Tauri hanya menetapkan ikon kecil (bar tajuk). Taskbar guna ikon besar, dan tanpanya
/// Windows memakai gambar lama dari cache, jadi ambil terus dari sumber dalam exe.
fn set_taskbar_icon(window: std::ptr::NonNull<std::ffi::c_void>) {
    use std::ffi::c_void;
    #[link(name = "kernel32")]
    extern "system" {
        fn GetModuleHandleW(name: *const u16) -> *mut c_void;
    }
    #[link(name = "user32")]
    extern "system" {
        fn LoadImageW(module: *mut c_void, name: *const u16, kind: u32, x: i32, y: i32, flags: u32) -> *mut c_void;
        fn SendMessageW(window: *mut c_void, message: u32, wparam: usize, lparam: isize) -> isize;
    }
    const APP_ICON: usize = 32512; // id yang digunakan tauri-build untuk icons/icon.ico
    // SAFETY: pemegang tetingkap sah semasa setup; ikon dimuat sekali dan dipakai selagi app hidup.
    unsafe {
        let icon = LoadImageW(GetModuleHandleW(std::ptr::null()), APP_ICON as *const u16, 1, 48, 48, 0);
        if !icon.is_null() {
            SendMessageW(window.as_ptr(), 0x80, 1, icon as isize); // WM_SETICON, ICON_BIG
        }
    }
}

fn main() {
    let result = tauri::Builder::default()
        // Mesti plugin pertama: salinan kedua app hanya memfokuskan tetingkap sedia ada.
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            if let Some(window) = app.get_window("main") {
                let _ = window.unminimize();
                let _ = window.set_focus();
            }
        }))
        .invoke_handler(tauri::generate_handler![
            list_profiles, startup_warning, add_profile, rename_profile, set_tag, delete_profile, open_profile, new_tab, select_tab, close_tab, go, step, bar_state
        ])
        .setup(|app| {
            let dir = app.path().app_local_data_dir()?;
            let store = Store::load(&dir).unwrap_or_else(|e| {
                alert(&format!("Senarai akaun tak dapat dibaca. Login kau tak dipadam.\n\n{e}\n\n{}", dir.display()));
                std::process::exit(1);
            });
            app.manage(AppState {
                store: Mutex::new(store),
                tabs: Mutex::new(Tabs::default()),
                busy: Mutex::new(()),
            });
            // Binaan ujian mesti nampak lain daripada app sebenar.
            let test = app.config().identifier.ends_with(".ujian");
            let mut builder = WindowBuilder::new(app, "main")
                .title(if test { "farmclaude UJIAN" } else { "farmclaude" })
                .inner_size(1280.0, 800.0)
                .min_inner_size(800.0, 500.0);
            // Tetapkan ikon pada tetingkap sendiri, supaya taskbar tak guna ikon lama dalam cache Windows.
            if let Some(icon) = app.default_window_icon() {
                builder = builder.icon(icon.clone())?;
            }
            let window = builder.build()?;
            if let Some(handle) = std::ptr::NonNull::new(window.hwnd()?.0) {
                set_taskbar_icon(handle);
            }
            for (name, page) in [("ui", "index.html"), ("bar", "bar.html")] {
                window.add_child(
                    WebviewBuilder::new(name, WebviewUrl::App(page.into())),
                    LogicalPosition::new(0.0, 0.0),
                    LogicalSize::new(SIDEBAR, BAR),
                )?;
            }
            layout(app.handle())?;
            Ok(())
        })
        .on_window_event(|window, event| {
            if matches!(event, WindowEvent::Resized(_) | WindowEvent::ScaleFactorChanged { .. }) {
                if let Err(e) = layout(window.app_handle()) {
                    eprintln!("susun atur gagal: {e}");
                }
            }
        })
        .run(tauri::generate_context!());
    if let Err(e) = result {
        alert(&format!("farmclaude gagal dimulakan.\n\n{e}"));
        std::process::exit(1);
    }
}

#[cfg(test)]
mod tests {
    use super::parse_address;

    #[test]
    fn bar_url_ikut_domain_guard() {
        assert!(parse_address("claude.ai/new").is_ok());
        assert!(parse_address("https://docs.claude.com/x").is_ok());
        for bad in ["http://claude.ai", "example.com", "claude.ai.evil.com", "file:///c:/x", "evil.com/claude.ai"] {
            assert!(parse_address(bad).is_err(), "{bad}");
        }
    }
}
