//! Rekod tab setiap akaun. Tiada panggilan webview di sini, jadi boleh diuji.
use serde::Serialize;
use std::collections::{HashMap, HashSet};
use uuid::Uuid;

struct Tab {
    label: String,
    title: String,
}

#[derive(Default)]
struct Account {
    tabs: Vec<Tab>,
    active: usize,
}

#[derive(Serialize)]
pub struct TabView {
    label: String,
    title: String,
    active: bool,
}

#[derive(Default)]
pub struct Tabs {
    accounts: HashMap<Uuid, Account>,
    current: Option<Uuid>,
    next: u64,
    /// Akaun yang sedang dibuang: tak boleh dibuka atau diberi tab.
    deleting: HashSet<Uuid>,
    /// Mesej pautan disekat yang belum dipaparkan.
    pub blocked: Option<String>,
}

impl Tabs {
    /// Jadikan akaun ini semasa. Pulangkan true kalau ia belum ada tab.
    pub fn open(&mut self, id: Uuid) -> bool {
        self.current = Some(id);
        self.accounts.entry(id).or_default().tabs.is_empty()
    }

    pub fn count(&self, id: Uuid) -> usize {
        self.accounts.get(&id).map_or(0, |a| a.tabs.len())
    }

    pub fn current(&self) -> Option<Uuid> {
        self.current
    }

    /// Daftar tab baru dan jadikan ia aktif dalam akaunnya.
    pub fn add(&mut self, id: Uuid) -> String {
        self.next += 1;
        let label = format!("tab-{}", self.next);
        let account = self.accounts.entry(id).or_default();
        account.tabs.push(Tab { label: label.clone(), title: "Tab baru".into() });
        account.active = account.tabs.len() - 1;
        label
    }

    pub fn select(&mut self, label: &str) -> Result<(), String> {
        let account = self.current.and_then(|id| self.accounts.get_mut(&id));
        let account = account.ok_or("Pilih akaun dulu.")?;
        account.active = account.tabs.iter().position(|t| t.label == label).ok_or("Tab tak dijumpai.")?;
        Ok(())
    }

    /// Buang tab. Pulangkan akaunnya dan sama ada akaun itu kini kosong.
    pub fn remove(&mut self, label: &str) -> Option<(Uuid, bool)> {
        for (id, account) in &mut self.accounts {
            if let Some(i) = account.tabs.iter().position(|t| t.label == label) {
                account.tabs.remove(i);
                if account.active > i || account.active >= account.tabs.len() {
                    account.active = account.active.saturating_sub(1);
                }
                return Some((*id, account.tabs.is_empty()));
            }
        }
        None
    }

    /// Buang semua tab satu akaun. Pulangkan label webview yang perlu ditutup.
    pub fn remove_account(&mut self, id: Uuid) -> Vec<String> {
        if self.current == Some(id) {
            self.current = None;
        }
        let account = self.accounts.remove(&id);
        account.map(|a| a.tabs.into_iter().map(|t| t.label).collect()).unwrap_or_default()
    }

    /// Pulangkan false kalau akaun ini memang sedang dibuang.
    pub fn start_deleting(&mut self, id: Uuid) -> bool {
        self.deleting.insert(id)
    }

    pub fn stop_deleting(&mut self, id: Uuid) {
        self.deleting.remove(&id);
    }

    pub fn is_deleting(&self, id: Uuid) -> bool {
        self.deleting.contains(&id)
    }

    pub fn set_title(&mut self, label: &str, title: String) {
        let tab = self.accounts.values_mut().flat_map(|a| &mut a.tabs).find(|t| t.label == label);
        if let Some(tab) = tab {
            tab.title = title;
        }
    }

    pub fn active_label(&self) -> Option<String> {
        let account = self.accounts.get(&self.current?)?;
        account.tabs.get(account.active).map(|t| t.label.clone())
    }

    pub fn view(&self) -> Vec<TabView> {
        let Some(account) = self.current.and_then(|id| self.accounts.get(&id)) else {
            return Vec::new();
        };
        let tabs = account.tabs.iter().enumerate();
        tabs.map(|(i, t)| TabView { label: t.label.clone(), title: t.title.clone(), active: i == account.active })
            .collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tutup_tab_pilih_jiran_dan_akaun_berasingan() {
        let (a, b) = (Uuid::new_v4(), Uuid::new_v4());
        let mut tabs = Tabs::default();
        assert!(tabs.open(a));
        let first = tabs.add(a);
        let second = tabs.add(a);
        assert!(tabs.open(b));
        let other = tabs.add(b);
        assert_eq!(tabs.active_label(), Some(other));
        assert!(!tabs.open(a));
        assert_eq!(tabs.active_label(), Some(second.clone()));
        assert_eq!((tabs.count(a), tabs.count(b)), (2, 1));
        assert_eq!(tabs.remove(&second), Some((a, false)));
        assert_eq!(tabs.active_label(), Some(first.clone()));
        assert_eq!(tabs.remove(&first), Some((a, true)));
        assert_eq!(tabs.active_label(), None);
        assert_eq!(tabs.remove_account(b).len(), 1);
        assert_eq!((tabs.count(b), tabs.current()), (0, Some(a)));
        assert!(tabs.remove_account(a).is_empty());
        assert_eq!(tabs.current(), None);
    }
}
