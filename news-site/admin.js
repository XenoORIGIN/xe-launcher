// Xenion news admin: posts news to the news repo with the owner's own token.
// The publishing logic (publish, remove, makeId) has no DOM and is tested by admin.test.mjs in node.

/**
 * Where the news lives. Moving the news to another repo or folder is a change here only (and NewsFeed.BASE in
 * the app). `path` is the folder inside the repo ('' = the repo root); `site` is where GitHub Pages serves it.
 */
export const CONFIG = {
  owner: 'XenoORIGIN',
  repo: 'xenion-news',
  branch: 'main',
  path: '',
  site: 'https://xenoorigin.github.io/xenion-news/',
};
export const LIVE_FEED = CONFIG.site + 'feed.json';
export const MAX_CLIP = 15 * 1024 * 1024;
export const MAX_ITEMS = 30;
const TOKEN_KEY = 'xenion-news-token';

// ---------- publishing (no DOM) ----------

/** "2026-12-20-xenion-1-0-full-release": the date and a short slug of the English title, -2, -3… on a clash. */
export function makeId(date, title, existing) {
  const day = date.toISOString().slice(0, 10);
  const slug = String(title || '').toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 40).replace(/-+$/, '') || 'post';
  const base = `${day}-${slug}`;
  let id = base;
  for (let n = 2; existing.includes(id); n++) id = `${base}-${n}`;
  return id;
}

const blank = (s) => !s || !String(s).trim();
const clean = (map) => Object.fromEntries(Object.entries(map || {}).map(([k, v]) => [k, String(v ?? '').trim()]).filter(([, v]) => v));
const newestFirst = (a, b) => String(b.published || '').localeCompare(String(a.published || ''));

function encodeText(text) {
  const bytes = new TextEncoder().encode(text);
  let bin = '';
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(bin);
}

async function readFeed(api) {
  const f = await api.get('feed.json');
  if (!f) return { feed: { v: 1, items: [] }, sha: null };
  let feed;
  try { feed = JSON.parse(f.content); } catch { throw new Error('feed.json on GitHub is not valid JSON — fix it before posting.'); }
  if (!feed || !Array.isArray(feed.items)) feed = { v: 1, items: [] };
  return { feed, sha: f.sha };
}

/** Reads the feed, changes it, writes it back with the sha it read; tries again if someone wrote it meanwhile. */
async function updateFeed(api, message, change) {
  for (let attempt = 0; ; attempt++) {
    const { feed, sha } = await readFeed(api);
    const items = change(feed.items.slice());
    const text = JSON.stringify({ v: 1, items }, null, 2) + '\n';
    try {
      await api.put('feed.json', encodeText(text), sha, message);
      return items;
    } catch (e) {
      if ((e.status === 409 || e.status === 422) && attempt < 2) continue;
      throw e;
    }
  }
}

async function putFile(api, path, base64, message) {
  const old = await api.get(path);
  await api.put(path, base64, old ? old.sha : null, message);
}

/**
 * Publishes [item] (new, or an edit when it has an id): uploads its cover and clip first, then the feed.
 * files = { cover?: {base64, size}, clip?: {base64, size} }. Returns the item as saved.
 */
export async function publish(api, item, files = {}, { now = new Date(), onStep = () => {} } = {}) {
  const title = clean(item.title);
  if (blank(title.en) && blank(title.th)) throw new Error('A title (English or Thai) is needed.');
  if (files.clip && files.clip.size > MAX_CLIP) throw new Error('The clip is over 15 MB. Make it shorter or smaller.');
  let id = item.id;
  if (!id) {
    const { feed } = await readFeed(api);
    id = makeId(now, title.en || title.th, feed.items.map((i) => i.id));
  }
  const saved = {
    id,
    published: item.published || now.toISOString(),
    title,
    body: clean(item.body),
    ...(item.cover ? { cover: item.cover } : {}),
    ...(item.clip ? { clip: item.clip } : {}),
    ...(item.link && !blank(item.link.url) ? { link: { url: item.link.url.trim(), label: clean(item.link.label) } } : {}),
    notify: item.notify !== false,
  };
  // A new name for every upload: phones cache pictures by URL, so an edited cover must not reuse the old one.
  const stamp = now.getTime().toString(36);
  const before = item.id ? (await readFeed(api)).feed.items.find((i) => i.id === id) : null;
  const replaced = [];
  if (files.cover) {
    onStep('cover');
    saved.cover = `media/${id}-cover-${stamp}.jpg`;
    await putFile(api, saved.cover, files.cover.base64, `news: cover for ${id}`);
    if (before && before.cover && before.cover !== saved.cover) replaced.push(before.cover);
  }
  if (files.clip) {
    onStep('clip');
    saved.clip = `media/${id}-clip-${stamp}.mp4`;
    await putFile(api, saved.clip, files.clip.base64, `news: clip for ${id}`);
    if (before && before.clip && before.clip !== saved.clip) replaced.push(before.clip);
  }
  onStep('feed');
  let dropped = [];
  await updateFeed(api, `news: ${item.id ? 'edit' : 'post'} ${id}`, (items) => {
    const all = [saved, ...items.filter((i) => i.id !== id)].sort(newestFirst);
    dropped = all.slice(MAX_ITEMS);
    return all.slice(0, MAX_ITEMS);
  });
  // The feed no longer points at these, so they can go (posts past the newest 30, and replaced media).
  await deleteMedia(api, [...replaced, ...dropped.flatMap((i) => [i.cover, i.clip])], `news: tidy media after ${id}`);
  return saved;
}

async function deleteMedia(api, paths, message) {
  for (const path of paths) {
    if (!path || !path.startsWith('media/')) continue;
    const f = await api.get(path);
    if (f) await api.del(path, f.sha, message);
  }
}

/** Takes a post out of the feed, then deletes its cover and clip. */
export async function remove(api, id) {
  let gone = null;
  await updateFeed(api, `news: delete ${id}`, (items) => {
    gone = items.find((i) => i.id === id) || null;
    return items.filter((i) => i.id !== id);
  });
  if (gone) await deleteMedia(api, [gone.cover, gone.clip], `news: delete media of ${id}`);
  return gone;
}

// ---------- GitHub contents API ----------

/** The contents API for the news folder of CONFIG's repo, with the owner's token. Paths are relative to that folder. */
export function githubApi(token, fetchFn = (...a) => fetch(...a), config = CONFIG) {
  const dir = config.path ? config.path.replace(/^\/+|\/+$/g, '') + '/' : '';
  const url = (path) => `https://api.github.com/repos/${config.owner}/${config.repo}/contents/${dir}${path}`;
  const headers = { Authorization: `Bearer ${token}`, Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28' };
  async function fail(res) {
    let msg = res.statusText;
    try { msg = (await res.json()).message || msg; } catch {}
    const e = new Error(`GitHub: ${res.status} ${msg}`);
    e.status = res.status;
    throw e;
  }
  return {
    async get(path) {
      const res = await fetchFn(`${url(path)}?ref=${encodeURIComponent(config.branch)}&t=${Date.now()}`, { headers, cache: 'no-store' });
      if (res.status === 404) return null;
      if (!res.ok) await fail(res);
      const j = await res.json();
      let content = '';
      if (j.encoding === 'base64' && j.content) {
        const bin = atob(j.content.replace(/\n/g, ''));
        content = new TextDecoder().decode(Uint8Array.from(bin, (c) => c.charCodeAt(0)));
      }
      return { content, sha: j.sha };
    },
    async put(path, base64, sha, message) {
      // Built as one string around the (possibly 20 MB) base64, so it isn't copied again by JSON.stringify.
      const body = `{"message":${JSON.stringify(message)},"branch":${JSON.stringify(config.branch)}${sha ? `,"sha":${JSON.stringify(sha)}` : ''},"content":"${base64}"}`;
      const res = await fetchFn(url(path), { method: 'PUT', headers, body });
      if (!res.ok) await fail(res);
    },
    async del(path, sha, message) {
      const res = await fetchFn(url(path), { method: 'DELETE', headers, body: JSON.stringify({ message, sha, branch: config.branch }) });
      if (!res.ok) await fail(res);
    },
  };
}

/**
 * Where the token is kept: for this visit only (sessionStorage) unless the person ticks
 * "remember on this phone" (localStorage).
 */
export function tokenStore(session, local) {
  return {
    get: () => session.getItem(TOKEN_KEY) || local.getItem(TOKEN_KEY) || '',
    remembered: () => !!local.getItem(TOKEN_KEY),
    set(token, remember) {
      session.removeItem(TOKEN_KEY); local.removeItem(TOKEN_KEY);
      (remember ? local : session).setItem(TOKEN_KEY, token);
    },
    forget() { session.removeItem(TOKEN_KEY); local.removeItem(TOKEN_KEY); },
  };
}

// ---------- browser helpers ----------

/** A file's bytes as base64, read in pieces so a big clip doesn't need one huge string conversion. */
export async function fileToBase64(blob) {
  const CHUNK = 3 * 1024 * 1024; // a multiple of 3, so the pieces join without padding in the middle
  const parts = [];
  for (let off = 0; off < blob.size; off += CHUNK) {
    const bytes = new Uint8Array(await blob.slice(off, off + CHUNK).arrayBuffer());
    let bin = '';
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
    parts.push(btoa(bin));
  }
  return parts.join('');
}

/** The picked cover as a JPEG no bigger than [max] px on its long side. */
export async function shrinkCover(file, max = 1080) {
  const bmp = await createImageBitmap(file);
  const scale = Math.min(1, max / Math.max(bmp.width, bmp.height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(bmp.width * scale);
  canvas.height = Math.round(bmp.height * scale);
  canvas.getContext('2d').drawImage(bmp, 0, 0, canvas.width, canvas.height);
  const blob = await new Promise((ok) => canvas.toBlob(ok, 'image/jpeg', 0.85));
  return { blob, base64: await fileToBase64(blob), size: blob.size, url: URL.createObjectURL(blob) };
}

// ---------- the page ----------

export function initAdmin({ api: makeApi = githubApi, liveFeed = LIVE_FEED, mediaBase = CONFIG.site } = {}) {
  const $ = (id) => document.getElementById(id);
  const state = { items: [], editing: null, cover: null, clip: null, lang: 'th' };
  const tokens = tokenStore(sessionStorage, localStorage);
  const token = () => tokens.get();
  const api = () => makeApi(token());
  const say = (text, kind = '') => { const s = $('status'); s.textContent = text; s.className = 'status ' + kind; };

  function showToken() {
    const has = !!token();
    $('token-box').hidden = has;
    $('token-saved').hidden = !has;
    $('token-where').textContent = tokens.remembered() ? 'จำไว้ในมือถือนี้ · remembered on this phone' : 'ใช้ได้จนปิดแท็บนี้ · until this tab closes';
    $('editor').hidden = !has;
    if (has) loadPosts();
  }
  $('token-save').onclick = () => {
    const t = $('token').value.trim();
    if (!t) return;
    tokens.set(t, $('token-remember').checked);
    $('token').value = '';
    showToken();
  };
  $('token-forget').onclick = () => { tokens.forget(); state.items = []; renderPosts(); showToken(); };

  async function loadPosts() {
    try {
      const f = await api().get('feed.json');
      state.items = f ? (JSON.parse(f.content).items || []) : [];
      renderPosts();
    } catch (e) {
      say(e.status === 401 ? 'The token was refused. Forget it and paste a new one.' : 'Could not read the posts: ' + e.message, 'bad');
    }
  }

  const pick = (map) => (map && (map[state.lang] || map.en || map.th)) || '';
  const media = (p) => (p ? (/^https?:/.test(p) ? p : mediaBase + p) : '');

  function renderPosts() {
    const list = $('posts');
    list.textContent = '';
    if (!state.items.length) { list.innerHTML = '<p class="muted">ยังไม่มีข่าว · No posts yet</p>'; return; }
    for (const it of state.items) {
      const row = document.createElement('div');
      row.className = 'post';
      row.dataset.id = it.id;
      const img = document.createElement('div');
      img.className = 'thumb';
      if (it.cover) img.style.backgroundImage = `url("${media(it.cover)}")`;
      const text = document.createElement('div');
      text.className = 'post-text';
      const t = document.createElement('b'); t.textContent = pick(it.title);
      const d = document.createElement('small'); d.textContent = (it.published || '').slice(0, 10) + (it.notify === false ? ' · ไม่แจ้งเตือน' : '') + (it.clip ? ' · คลิป' : '');
      text.append(t, d);
      const edit = document.createElement('button'); edit.className = 'small'; edit.textContent = 'แก้ไข'; edit.onclick = () => startEdit(it);
      const del = document.createElement('button'); del.className = 'small danger'; del.textContent = 'ลบ';
      del.onclick = async () => {
        if (!confirm(`ลบ “${pick(it.title)}”? · Delete this post?`)) return;
        try { say('กำลังลบ… · Deleting…'); await remove(api(), it.id); say('ลบแล้ว · Deleted', 'good'); loadPosts(); } catch (e) { say('Delete failed: ' + e.message, 'bad'); }
      };
      row.append(img, text, edit, del);
      list.append(row);
    }
  }

  const fields = ['title-en', 'title-th', 'body-en', 'body-th', 'link-url', 'label-en', 'label-th'];
  function startEdit(it) {
    state.editing = it;
    $('title-en').value = (it.title || {}).en || ''; $('title-th').value = (it.title || {}).th || '';
    $('body-en').value = (it.body || {}).en || ''; $('body-th').value = (it.body || {}).th || '';
    $('link-url').value = (it.link || {}).url || '';
    $('label-en').value = ((it.link || {}).label || {}).en || ''; $('label-th').value = ((it.link || {}).label || {}).th || '';
    $('notify').checked = it.notify !== false;
    state.cover = null; state.clip = null; $('cover').value = ''; $('clip').value = '';
    $('form-title').textContent = 'แก้ไขข่าว · Edit post';
    $('cancel-edit').hidden = false;
    preview();
    $('editor-form').scrollIntoView({ behavior: 'smooth' });
  }
  function resetForm() {
    state.editing = null; state.cover = null; state.clip = null;
    for (const f of fields) $(f).value = '';
    $('cover').value = ''; $('clip').value = ''; $('notify').checked = true;
    $('form-title').textContent = 'ข่าวใหม่ · New post';
    $('cancel-edit').hidden = true;
    preview();
  }
  $('cancel-edit').onclick = resetForm;

  $('cover').onchange = async () => {
    const f = $('cover').files[0];
    state.cover = null;
    if (f) { say('กำลังย่อรูป… · Shrinking the picture…'); state.cover = await shrinkCover(f); say(`รูปปก ${(state.cover.size / 1024).toFixed(0)} KB · Cover ready`); }
    preview();
  };
  $('clip').onchange = () => {
    const f = $('clip').files[0];
    state.clip = null;
    if (!f) return preview();
    if (f.size > MAX_CLIP) { say(`คลิปใหญ่เกิน 15 MB (${(f.size / 1048576).toFixed(1)} MB) · The clip is over 15 MB`, 'bad'); $('clip').value = ''; return preview(); }
    state.clip = { file: f, size: f.size, url: URL.createObjectURL(f) };
    say(`คลิป ${(f.size / 1048576).toFixed(1)} MB`);
    preview();
  };
  for (const f of fields) $(f).oninput = preview;
  $('notify').onchange = preview;
  for (const b of document.querySelectorAll('[data-lang]')) b.onclick = () => { state.lang = b.dataset.lang; preview(); };

  function formItem() {
    const e = state.editing || {};
    return {
      ...(e.id ? { id: e.id, published: e.published } : {}),
      title: { en: $('title-en').value, th: $('title-th').value },
      body: { en: $('body-en').value, th: $('body-th').value },
      ...(e.cover ? { cover: e.cover } : {}),
      ...(e.clip ? { clip: e.clip } : {}),
      link: { url: $('link-url').value, label: { en: $('label-en').value, th: $('label-th').value } },
      notify: $('notify').checked,
    };
  }

  function preview() {
    const it = formItem();
    for (const b of document.querySelectorAll('[data-lang]')) b.classList.toggle('on', b.dataset.lang === state.lang);
    const title = pick(it.title) || 'หัวข้อข่าว';
    const body = pick(it.body);
    const cover = state.cover ? state.cover.url : media(it.cover);
    $('pv-n-title').textContent = title;
    $('pv-n-text').textContent = body.split('\n')[0];
    $('pv-n-pic').hidden = !cover;
    if (cover) $('pv-n-pic').style.backgroundImage = `url("${cover}")`;
    $('pv-notif').classList.toggle('muted-box', !it.notify);
    $('pv-notif-off').hidden = it.notify;
    const hasClip = !!(state.clip || it.clip);
    $('pv-media').hidden = !(hasClip || cover);
    $('pv-media').style.backgroundImage = cover ? `url("${cover}")` : '';
    $('pv-play').hidden = !hasClip;
    $('pv-title').textContent = title;
    $('pv-date').textContent = new Date(it.published || Date.now()).toLocaleDateString(state.lang === 'th' ? 'th-TH-u-ca-gregory' : 'en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
    $('pv-body').textContent = body;
    const url = it.link.url.trim();
    $('pv-link').hidden = !url;
    $('pv-link').textContent = pick(it.link.label) || (state.lang === 'th' ? 'เปิดลิงก์' : 'Open link');
  }

  async function waitLive(id) {
    for (let i = 0; i < 30; i++) {
      await new Promise((ok) => setTimeout(ok, i === 0 ? 20000 : 10000));
      try {
        const res = await fetch(`${liveFeed}?t=${Date.now()}`, { cache: 'no-store' });
        const feed = await res.json();
        if ((feed.items || []).some((x) => x.id === id)) { say('ขึ้นเว็บแล้ว ✓ แอปจะเห็นภายในไม่กี่ชั่วโมง · Live now ✓', 'good'); return; }
      } catch {}
    }
    say('บันทึกแล้ว แต่เว็บยังไม่อัปเดต ลองดูอีกครั้งภายหลัง · Saved; the site has not updated yet', 'bad');
  }

  $('publish').onclick = async () => {
    const btn = $('publish');
    btn.disabled = true;
    try {
      const files = {};
      if (state.cover) files.cover = { base64: state.cover.base64, size: state.cover.size };
      if (state.clip) { say('กำลังอ่านคลิป… · Reading the clip…'); files.clip = { base64: await fileToBase64(state.clip.file), size: state.clip.size }; }
      const steps = { cover: 'กำลังอัปโหลดรูปปก… · Uploading the cover…', clip: 'กำลังอัปโหลดคลิป… (อาจนานหน่อย) · Uploading the clip…', feed: 'กำลังบันทึกข่าว… · Saving the post…' };
      const saved = await publish(api(), formItem(), files, { onStep: (s) => say(steps[s]) });
      say('เผยแพร่แล้ว ขึ้นเว็บในอีกประมาณ 1 นาที · Published. Live in about a minute', 'good');
      resetForm();
      loadPosts();
      waitLive(saved.id);
    } catch (e) {
      say((e.status === 401 ? 'The token was refused. ' : '') + e.message, 'bad');
    } finally {
      btn.disabled = false;
    }
  };

  showToken();
  preview();
}
