const { invoke } = window.__TAURI__.core;
const nav = document.getElementById('tabs');
const url = document.getElementById('url');
const noteBox = document.getElementById('note');
const SVG = 'http://www.w3.org/2000/svg';
let shown = '';
let note = '';
let built = null;
let noteTimer;

function setNote(text) {
  note = text;
  clearTimeout(noteTimer);
  if (text) noteTimer = setTimeout(() => { note = ''; refresh().catch(() => {}); }, 6000);
}

async function run(command, args) {
  setNote('');
  try { await invoke(command, args); } catch (e) { setNote(String(e)); }
  await refresh();
}

function icon(name) {
  const svg = document.createElementNS(SVG, 'svg');
  const use = document.createElementNS(SVG, 'use');
  use.setAttribute('href', `#i-${name}`);
  svg.append(use);
  return svg;
}

function iconButton(name, title, onclick) {
  const b = document.createElement('button');
  b.type = 'button';
  b.className = 'icon';
  b.title = title;
  b.setAttribute('aria-label', title);
  b.onclick = onclick;
  b.append(icon(name));
  return b;
}

function paint(item, t) {
  const pick = item.firstElementChild;
  const title = t.title || 'Tab baru';
  if (pick.textContent !== title) pick.textContent = title;
  pick.title = title;
  pick.setAttribute('aria-current', String(t.active));
  if (t.active && !item.classList.contains('active')) item.scrollIntoView({ inline: 'nearest', block: 'nearest' });
  item.classList.toggle('active', t.active);
}

function tab(t) {
  const item = document.createElement('div');
  item.className = 'tab';
  const pick = document.createElement('button');
  pick.type = 'button';
  pick.className = 'pick';
  pick.onclick = () => run('select_tab', { label: t.label });
  item.append(pick, iconButton('close', 'Tutup tab', () => run('close_tab', { label: t.label })));
  return item;
}

async function refresh() {
  const state = await invoke('bar_state');
  document.body.classList.toggle('empty', state.tabs.length === 0);
  // Jangan timpa alamat yang sedang ditaip.
  if (!(document.hasFocus() && document.activeElement === url)) url.value = state.url;
  if (state.blocked) setNote(state.blocked);
  const key = JSON.stringify([state.tabs, note]);
  if (key === shown) return;
  shown = key;
  // Bina semula hanya bila set tab berubah, supaya klik dan fokus tak hilang.
  const labels = state.tabs.map((t) => t.label).join();
  if (labels !== built) {
    built = labels;
    const plus = iconButton('plus', 'Tab baru, login akaun yang sama', () => run('new_tab'));
    plus.id = 'new';
    nav.replaceChildren(...state.tabs.map(tab), plus);
  }
  state.tabs.forEach((t, i) => paint(nav.children[i], t));
  noteBox.hidden = !note;
  noteBox.lastElementChild.textContent = note;
  noteBox.title = note;
}

url.onfocus = () => url.select();
window.onblur = () => url.blur();
window.__TAURI__.event.listen('tabs', () => refresh().catch(() => {}));
document.getElementById('address').onsubmit = (event) => {
  event.preventDefault();
  const address = url.value;
  url.blur();
  run('go', { address });
};
for (const b of document.querySelectorAll('[data-step]')) {
  b.onclick = () => run('step', { action: b.dataset.step });
}
// Tab baru, supaya chat yang sedang dibuka tak diganti.
document.getElementById('usage').onclick = async () => {
  setNote('');
  try {
    await invoke('new_tab');
    await invoke('go', { address: 'https://claude.ai/settings/usage' });
  } catch (e) { setNote(String(e)); }
  await refresh();
};
refresh().catch(() => {});
setInterval(() => refresh().catch(() => {}), 600);
