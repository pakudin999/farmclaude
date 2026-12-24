const { invoke } = window.__TAURI__.core;
const list = document.getElementById('list');
const msg = document.getElementById('msg');
const submit = document.getElementById('submit');
const SVG = 'http://www.w3.org/2000/svg';
const PLOTS = 5;
const TAG_COLOURS = ['Oren', 'Merah', 'Hijau', 'Biru', 'Emas', 'Ungu', 'Kelabu', 'Merah jambu'];
let active = null;
// Baris yang sedang ditukar nama atau menunggu pengesahan buang: { id, kind }.
let mode = null;
let pending = 0;

async function run(action) {
  msg.textContent = '';
  submit.disabled = ++pending > 0;
  try { await action(); } catch (e) { msg.textContent = String(e); }
  submit.disabled = --pending > 0;
}

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

function iconButton(name, title, onclick, extra = '') {
  const b = el('button', `icon ${extra}`.trim());
  b.type = 'button';
  b.title = title;
  b.setAttribute('aria-label', title);
  b.onclick = onclick;
  const svg = document.createElementNS(SVG, 'svg');
  const use = document.createElementNS(SVG, 'use');
  use.setAttribute('href', `#i-${name}`);
  svg.append(use);
  b.append(svg);
  return b;
}

function tile(index) {
  const node = el('span', 'tile mono', String(index + 1).padStart(2, '0'));
  node.style.setProperty('--plot', `var(--plot-${(index % PLOTS) + 1})`);
  return node;
}

function setMode(next) {
  mode = next;
  return run(render);
}

function viewRow(profile, index) {
  const li = el('li');
  const button = el('button', 'row');
  button.dataset.id = profile.id;
  button.title = profile.tag ? `${profile.name} · ${profile.tag}` : profile.name;
  button.setAttribute('aria-current', String(profile.id === active));
  button.append(tile(index), el('span', 'name', profile.name));
  if (profile.tag) {
    const badge = el('span', 'badge', profile.tag);
    paint(badge, profile.tag_color);
    button.append(badge);
  }
  button.onclick = () => run(() => open(profile.id));
  const acts = el('span', 'acts');
  acts.append(
    iconButton('tag', `Tag ${profile.name}`, () => setMode({ id: profile.id, kind: 'tag' })),
    iconButton('edit', `Tukar nama ${profile.name}`, () => setMode({ id: profile.id, kind: 'edit' })),
    iconButton('trash', `Buang ${profile.name}`, () => setMode({ id: profile.id, kind: 'delete' }), 'danger'),
  );
  li.append(button, acts);
  return li;
}

function editRow(profile, index) {
  const li = el('li');
  const form = el('form', 'edit');
  const input = el('input');
  input.dataset.key = `edit:${profile.id}`;
  input.value = profile.name;
  input.maxLength = 40;
  input.required = true;
  input.setAttribute('aria-label', `Nama baru untuk ${profile.name}`);
  input.onkeydown = (event) => { if (event.key === 'Escape') leave(profile.id); };
  const save = iconButton('check', 'Simpan nama', null);
  save.type = 'submit';
  form.append(tile(index), input, save, iconButton('close', 'Batal', () => leave(profile.id)));
  form.onsubmit = (event) => {
    event.preventDefault();
    run(async () => {
      await invoke('rename_profile', { id: profile.id, name: input.value });
      mode = null;
      await render();
      focusRow(profile.id);
    });
  };
  li.append(form);
  return li;
}

function paint(node, colour) {
  node.style.setProperty('--tag', `var(--tag-${colour ?? 0})`);
  node.style.setProperty('--tag-ink', `var(--tag-${colour ?? 0}-ink)`);
}

function tagRow(profile, index) {
  const li = el('li');
  const form = el('form', 'tagger');
  const line = el('div', 'edit');
  const input = el('input');
  input.dataset.key = `tag:${profile.id}`;
  input.value = profile.tag ?? '';
  input.maxLength = 16;
  input.placeholder = 'Tag (kosongkan untuk buang)';
  input.setAttribute('aria-label', `Tag untuk ${profile.name}`);
  const save = iconButton('check', 'Simpan tag', null);
  save.type = 'submit';
  line.append(tile(index), input, save, iconButton('close', 'Batal', () => leave(profile.id)));
  let colour = mode.colour ?? profile.tag_color ?? 0;
  const swatches = el('div', 'swatches');
  swatches.setAttribute('role', 'group');
  swatches.setAttribute('aria-label', 'Warna tag');
  TAG_COLOURS.forEach((name, i) => {
    const swatch = el('button', 'swatch');
    swatch.type = 'button';
    swatch.title = name;
    swatch.setAttribute('aria-label', name);
    swatch.setAttribute('aria-pressed', String(i === colour));
    paint(swatch, i);
    swatch.onclick = () => {
      mode.colour = colour = i;
      [...swatches.children].forEach((s, j) => s.setAttribute('aria-pressed', String(j === i)));
    };
    swatches.append(swatch);
  });
  form.onkeydown = (event) => { if (event.key === 'Escape') leave(profile.id); };
  form.onsubmit = (event) => {
    event.preventDefault();
    run(async () => {
      await invoke('set_tag', { id: profile.id, tag: input.value, color: colour });
      mode = null;
      await render();
      focusRow(profile.id);
    });
  };
  form.append(line, swatches);
  li.append(form);
  return li;
}

function deleteRow(profile) {
  const li = el('li', 'confirm');
  const buttons = el('div');
  const remove = el('button', 'danger', 'Buang');
  remove.type = 'button';
  remove.onclick = () => run(async () => {
    remove.disabled = cancel.disabled = true;
    remove.textContent = 'Membuang…';
    // Tab akaun ini ditutup dahulu, jadi ia bukan lagi yang aktif walaupun pemadaman gagal.
    if (active === profile.id) active = null;
    try {
      await invoke('delete_profile', { id: profile.id });
    } finally {
      mode = null;
      await render();
    }
  });
  const cancel = el('button', 'cancel', 'Batal');
  cancel.type = 'button';
  cancel.onclick = () => leave(profile.id);
  buttons.append(remove, cancel);
  li.onkeydown = (event) => { if (event.key === 'Escape' && !cancel.disabled) leave(profile.id); };
  li.append(el('p', '', `Buang “${profile.name}”? Login dan data akaun ini dipadam dari app ini.`), buttons);
  return li;
}

function focusRow(id) {
  list.querySelector(`.row[data-id="${id}"]`)?.focus();
}

async function leave(id) {
  await setMode(null);
  focusRow(id);
}

async function render() {
  const profiles = await invoke('list_profiles');
  // Teks yang sedang ditaip dalam kotak tukar nama dikekalkan.
  const old = list.querySelector('.edit input');
  const typed = mode && old?.dataset.key === `${mode.kind}:${mode.id}` ? old.value : undefined;
  list.replaceChildren(...profiles.map((profile, index) => {
    if (mode?.id !== profile.id) return viewRow(profile, index);
    if (mode.kind === 'tag') return tagRow(profile, index);
    return mode.kind === 'edit' ? editRow(profile, index) : deleteRow(profile);
  }));
  document.getElementById('empty').hidden = profiles.length > 0;
  document.getElementById('count').textContent = profiles.length ? `${profiles.length} akaun` : '';
  const input = list.querySelector('.edit input');
  if (input) {
    if (typed === undefined) input.select();
    else {
      input.value = typed;
      input.focus();
    }
  }
  list.querySelector('.confirm .cancel')?.focus({ focusVisible: true });
}

async function open(id) {
  await invoke('open_profile', { id });
  active = id;
  if (mode?.id === id) mode = null;
  await render();
}

document.getElementById('add').onsubmit = (event) => {
  event.preventDefault();
  const input = document.getElementById('name');
  run(async () => {
    const profile = await invoke('add_profile', { name: input.value });
    input.value = '';
    await open(profile.id);
  });
};

run(async () => {
  await render();
  const warning = await invoke('startup_warning');
  if (warning) msg.textContent = warning;
});
