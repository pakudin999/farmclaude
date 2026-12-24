//! Senarai profil: disimpan sebagai JSON, ditulis secara atomik, dengan salinan .bak.
use serde::{Deserialize, Serialize};
use std::{fs, io, io::Write, path::{Path, PathBuf}, thread, time::{Duration, SystemTime, UNIX_EPOCH}};

const SCHEMA_VERSION: u32 = 1;

#[derive(Serialize, Deserialize, Clone)]
pub struct Profile {
    pub id: uuid::Uuid,
    pub name: String,
    /// Label pendek pilihan pengguna. Hilang dalam fail lama; serde isi None.
    #[serde(default)]
    pub tag: Option<String>,
    /// Indeks 0-7 ke palet warna tag tetap. Diabaikan bila `tag` kosong.
    #[serde(default)]
    pub tag_color: Option<u8>,
}

#[derive(Serialize, Deserialize)]
struct File {
    schema_version: u32,
    profiles: Vec<Profile>,
}

pub struct Store {
    path: PathBuf,
    pub profiles: Vec<Profile>,
    /// Diisi bila senarai terpaksa dipulihkan.
    pub warning: Option<String>,
}

enum Read {
    Missing,
    Broken,
    Good(Vec<Profile>),
}

/// Ralat cakera (cth fail dikunci antivirus) dicuba semula, kemudian dipulangkan sebagai ralat:
/// senarai lama atau kosong tak boleh menggantikannya secara senyap.
fn read(path: &Path) -> io::Result<Read> {
    let mut attempt = 0;
    let json = loop {
        match fs::read(path) {
            Ok(bytes) => break bytes,
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(Read::Missing),
            Err(e) if attempt == 5 => return Err(e),
            Err(_) => thread::sleep(Duration::from_millis(200)),
        }
        attempt += 1;
    };
    let Ok(value) = serde_json::from_slice::<serde_json::Value>(&json) else { return Ok(Read::Broken) };
    if value["schema_version"].as_u64().is_some_and(|v| v > u64::from(SCHEMA_VERSION)) {
        return Err(io::Error::other("Fail ini dibuat oleh farmclaude versi lebih baru. Guna versi itu."));
    }
    Ok(match serde_json::from_value::<File>(value) {
        Ok(file) if file.schema_version == SCHEMA_VERSION => Read::Good(file.profiles),
        _ => Read::Broken,
    })
}

/// Id akaun daripada folder profil WebView2, supaya login tak jadi yatim bila senarai rosak.
fn profile_folders(dir: &Path) -> Vec<uuid::Uuid> {
    let Ok(entries) = fs::read_dir(dir.join("EBWebView")) else { return Vec::new() };
    entries
        .filter_map(|e| uuid::Uuid::try_parse(e.ok()?.file_name().to_str()?.strip_prefix("WV2Profile_")?).ok())
        .collect()
}

impl Store {
    /// Baca fail utama, kemudian .bak. Fail rosak disimpan di tepi, tak ditimpa.
    pub fn load(dir: &Path) -> io::Result<Self> {
        fs::create_dir_all(dir)?;
        let path = dir.join("profiles.json");
        let bak = path.with_extension("json.bak");
        let mut warning = None;
        let profiles = match read(&path)? {
            Read::Good(profiles) => profiles,
            state => {
                let broken = matches!(state, Read::Broken);
                if broken {
                    let time = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs());
                    fs::copy(&path, path.with_extension(format!("json.rosak-{time}")))?;
                }
                let (mut profiles, had_backup) = match read(&bak)? {
                    Read::Good(profiles) => (profiles, true),
                    _ => (Vec::new(), false),
                };
                if broken || had_backup {
                    for id in profile_folders(dir) {
                        if !profiles.iter().any(|p| p.id == id) {
                            let name = format!("Akaun dipulihkan {}", profiles.len() + 1);
                            profiles.push(Profile { id, name, tag: None, tag_color: None });
                        }
                    }
                    warning = Some("Senarai akaun rosak atau hilang, jadi ia dipulihkan. Semak nama akaun.".to_owned());
                }
                profiles
            }
        };
        let store = Self { path, profiles, warning };
        if store.warning.is_some() {
            store.save()?;
        }
        Ok(store)
    }

    pub fn add(&mut self, name: &str) -> io::Result<Profile> {
        let profile = Profile { id: uuid::Uuid::new_v4(), name: name.to_owned(), tag: None, tag_color: None };
        self.profiles.push(profile.clone());
        if let Err(e) = self.save() {
            self.profiles.pop();
            return Err(e);
        }
        Ok(profile)
    }

    /// Tukar nama. Pulangkan None kalau profil tiada.
    pub fn rename(&mut self, id: uuid::Uuid, name: &str) -> io::Result<Option<Profile>> {
        let Some(profile) = self.profiles.iter_mut().find(|p| p.id == id) else { return Ok(None) };
        let old = std::mem::replace(&mut profile.name, name.to_owned());
        if let Err(e) = self.save() {
            if let Some(profile) = self.profiles.iter_mut().find(|p| p.id == id) {
                profile.name = old;
            }
            return Err(e);
        }
        Ok(self.profiles.iter().find(|p| p.id == id).cloned())
    }

    /// Tukar tag. `tag: None` buang tag. Pulangkan None kalau profil tiada.
    pub fn set_tag(&mut self, id: uuid::Uuid, tag: Option<String>, color: Option<u8>) -> io::Result<Option<Profile>> {
        let Some(profile) = self.profiles.iter_mut().find(|p| p.id == id) else { return Ok(None) };
        let old_tag = std::mem::replace(&mut profile.tag, tag);
        let old_color = std::mem::replace(&mut profile.tag_color, color);
        if let Err(e) = self.save() {
            if let Some(profile) = self.profiles.iter_mut().find(|p| p.id == id) {
                profile.tag = old_tag;
                profile.tag_color = old_color;
            }
            return Err(e);
        }
        Ok(self.profiles.iter().find(|p| p.id == id).cloned())
    }

    pub fn remove(&mut self, id: uuid::Uuid) -> io::Result<()> {
        let Some(i) = self.profiles.iter().position(|p| p.id == id) else { return Ok(()) };
        let old = self.profiles.remove(i);
        if let Err(e) = self.save() {
            self.profiles.insert(i, old);
            return Err(e);
        }
        Ok(())
    }

    fn save(&self) -> io::Result<()> {
        let file = File { schema_version: SCHEMA_VERSION, profiles: self.profiles.clone() };
        let json = serde_json::to_string_pretty(&file)?;
        let tmp = self.path.with_extension("json.tmp");
        let mut out = fs::File::create(&tmp)?;
        out.write_all(json.as_bytes())?;
        out.sync_all()?;
        drop(out);
        if matches!(read(&self.path), Ok(Read::Good(_))) {
            fs::copy(&self.path, self.path.with_extension("json.bak"))?;
        }
        fs::rename(&tmp, &self.path)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp() -> PathBuf {
        std::env::temp_dir().join(format!("farmclaude-ujian-{}", uuid::Uuid::new_v4()))
    }

    #[test]
    fn profil_kekal_selepas_dibaca_semula() -> io::Result<()> {
        let dir = temp();
        Store::load(&dir)?.add("Akaun 1")?;
        assert_eq!(Store::load(&dir)?.profiles.len(), 1);
        fs::remove_dir_all(dir)
    }

    #[test]
    fn tukar_nama_dan_buang_kekal() -> io::Result<()> {
        let dir = temp();
        let mut store = Store::load(&dir)?;
        let (a, b) = (store.add("A")?, store.add("B")?);
        assert_eq!(store.rename(a.id, "Kerja")?.map(|p| p.name), Some("Kerja".to_owned()));
        assert!(store.rename(uuid::Uuid::new_v4(), "x")?.is_none());
        store.remove(b.id)?;
        let names: Vec<String> = Store::load(&dir)?.profiles.into_iter().map(|p| p.name).collect();
        assert_eq!(names, ["Kerja"]);
        fs::remove_dir_all(dir)
    }

    #[test]
    fn tag_kekal_dan_fail_lama_tanpa_tag_dibaca() -> io::Result<()> {
        let dir = temp();
        fs::create_dir_all(&dir)?;
        let id = uuid::Uuid::new_v4();
        fs::write(dir.join("profiles.json"), format!(r#"{{"schema_version":1,"profiles":[{{"id":"{id}","name":"Lama"}}]}}"#))?;
        let mut store = Store::load(&dir)?;
        assert!(store.profiles[0].tag.is_none());
        store.set_tag(id, Some("Kerja".to_owned()), Some(3))?;
        let loaded = Store::load(&dir)?;
        assert_eq!((loaded.profiles[0].tag.as_deref(), loaded.profiles[0].tag_color), (Some("Kerja"), Some(3)));
        Store::load(&dir)?.set_tag(id, None, None)?;
        assert!(Store::load(&dir)?.profiles[0].tag.is_none());
        fs::remove_dir_all(dir)
    }

    #[test]
    fn fail_rosak_dipulihkan_dari_bak() -> io::Result<()> {
        let dir = temp();
        let mut store = Store::load(&dir)?;
        store.add("Akaun 1")?;
        store.add("Akaun 2")?;
        fs::write(dir.join("profiles.json"), "{rosak")?;
        let loaded = Store::load(&dir)?;
        assert_eq!(loaded.profiles.len(), 1);
        assert!(loaded.warning.is_some());
        let kept = fs::read_dir(&dir)?.filter_map(Result::ok);
        assert!(kept.map(|e| e.file_name()).any(|n| n.to_string_lossy().starts_with("profiles.json.rosak-")));
        fs::remove_dir_all(dir)
    }

    #[test]
    fn folder_profil_yatim_dipulihkan_dan_versi_baru_ditolak() -> io::Result<()> {
        let dir = temp();
        let lost = uuid::Uuid::new_v4();
        fs::create_dir_all(dir.join("EBWebView").join(format!("WV2Profile_{}", lost.simple())))?;
        fs::write(dir.join("profiles.json"), "{rosak")?;
        assert_eq!(Store::load(&dir)?.profiles.first().map(|p| p.id), Some(lost));
        fs::write(dir.join("profiles.json"), r#"{"schema_version":2,"profiles":[]}"#)?;
        assert!(Store::load(&dir).is_err());
        fs::remove_dir_all(dir)
    }
}
