// Tests for the news admin page's publishing logic, against a fake GitHub contents API.
// Run: node website/news/admin.test.mjs   (no dependencies)
import assert from 'node:assert/strict';
import { publish, remove, makeId, MAX_CLIP, CONFIG, githubApi, tokenStore } from './admin.js';

const tests = [];
const test = (name, fn) => tests.push({ name, fn });

const b64 = (text) => Buffer.from(text, 'utf8').toString('base64');
const unb64 = (data) => Buffer.from(data, 'base64').toString('utf8');

/** A fake of the GitHub contents API: every write needs the file's current sha, like the real one. */
function fakeApi(initialFeed = { v: 1, items: [] }) {
  const files = new Map();
  let n = 0;
  const log = [];
  files.set('feed.json', { content: b64(JSON.stringify(initialFeed)), sha: 'sha' + n++ });
  return {
    files, log,
    async get(path) {
      log.push(['get', path]);
      const f = files.get(path);
      return f ? { content: unb64(f.content), sha: f.sha } : null;
    },
    async put(path, base64, sha, message) {
      log.push(['put', path, sha]);
      const f = files.get(path);
      if (f && f.sha !== sha) { const e = new Error('conflict'); e.status = 409; throw e; }
      if (!f && sha) { const e = new Error('not found'); e.status = 404; throw e; }
      files.set(path, { content: base64, sha: 'sha' + n++ });
      assert.ok(message && message.length > 0);
    },
    async del(path, sha, message) {
      log.push(['del', path, sha]);
      const f = files.get(path);
      if (!f || f.sha !== sha) { const e = new Error('conflict'); e.status = 409; throw e; }
      files.delete(path);
      assert.ok(message && message.length > 0);
    },
  };
}
const feedOf = (api) => JSON.parse(unb64(api.files.get('feed.json').content));
const post = (en, extra = {}) => ({ title: { en, th: en + ' (th)' }, body: { en: 'Body', th: 'เนื้อหา' }, notify: true, ...extra });
const now = new Date('2026-12-20T10:00:00Z');

test('publish puts media first, then the feed with the sha it read', async () => {
  const api = fakeApi();
  const feedSha = api.files.get('feed.json').sha;
  const cover = { base64: b64('jpeg'), size: 4, type: 'image/jpeg' };
  const clip = { base64: b64('mp4'), size: 3, type: 'video/mp4' };
  const item = await publish(api, post('Xenion 1.0 Full Release'), { cover, clip }, { now });
  assert.equal(item.id, '2026-12-20-xenion-1-0-full-release');
  const puts = api.log.filter((l) => l[0] === 'put');
  const stamp = now.getTime().toString(36);
  assert.deepEqual(puts.map((p) => p[1]), [
    `media/2026-12-20-xenion-1-0-full-release-cover-${stamp}.jpg`,
    `media/2026-12-20-xenion-1-0-full-release-clip-${stamp}.mp4`,
    'feed.json',
  ]);
  assert.equal(puts[2][2], feedSha);
  const feed = feedOf(api);
  assert.equal(feed.v, 1);
  assert.equal(feed.items.length, 1);
  const saved = feed.items[0];
  assert.equal(saved.published, '2026-12-20T10:00:00.000Z');
  assert.equal(saved.cover, `media/2026-12-20-xenion-1-0-full-release-cover-${stamp}.jpg`);
  assert.equal(saved.clip, `media/2026-12-20-xenion-1-0-full-release-clip-${stamp}.mp4`);
  assert.equal(saved.notify, true);
  assert.equal(unb64(api.files.get(saved.cover).content), 'jpeg');
});

test('two publishes in a row: second uses the new sha; both items present', async () => {
  const api = fakeApi();
  await publish(api, post('First'), {}, { now });
  await publish(api, post('Second'), {}, { now: new Date('2026-12-21T10:00:00Z') });
  const feed = feedOf(api);
  assert.deepEqual(feed.items.map((i) => i.id), ['2026-12-21-second', '2026-12-20-first']);
});

test('a publish racing another device retries with the newer feed', async () => {
  const api = fakeApi();
  // Someone else writes the feed between our read and our write, once.
  const realGet = api.get;
  let raced = false;
  api.get = async (path) => {
    const r = await realGet(path);
    if (path === 'feed.json' && !raced) {
      raced = true;
      const other = { v: 1, items: [{ id: 'other', published: '2026-12-19T00:00:00Z', title: { en: 'Other' } }] };
      await api.put('feed.json', b64(JSON.stringify(other)), api.files.get('feed.json').sha, 'other device');
    }
    return r;
  };
  await publish(api, post('Mine'), {}, { now });
  assert.deepEqual(feedOf(api).items.map((i) => i.id), ['2026-12-20-mine', 'other']);
});

test('a clip over 15 MB is refused before any upload', async () => {
  const api = fakeApi();
  await assert.rejects(
    publish(api, post('Big'), { clip: { base64: '', size: MAX_CLIP + 1, type: 'video/mp4' } }, { now }),
    /15 MB/,
  );
  assert.equal(api.log.filter((l) => l[0] === 'put').length, 0);
  assert.equal(MAX_CLIP, 15 * 1024 * 1024);
});

test('a post without an English or Thai title is refused', async () => {
  const api = fakeApi();
  await assert.rejects(publish(api, { title: { en: ' ', th: '' }, body: {} }, {}, { now }), /title/i);
  assert.equal(api.log.filter((l) => l[0] === 'put').length, 0);
});

test('editing keeps the id and date; a new cover gets a new URL and the old file goes', async () => {
  const api = fakeApi();
  const first = await publish(api, post('Hello'), { cover: { base64: b64('a'), size: 1, type: 'image/jpeg' } }, { now });
  await publish(api, { ...first, title: { en: 'Hello again', th: '' } }, { cover: { base64: b64('b'), size: 1, type: 'image/jpeg' } }, { now: new Date('2026-12-25T00:00:00Z') });
  const feed = feedOf(api);
  assert.equal(feed.items.length, 1);
  assert.equal(feed.items[0].id, first.id);
  assert.equal(feed.items[0].published, first.published);
  assert.equal(feed.items[0].title.en, 'Hello again');
  // Phones cache covers by URL: an edited cover must have a new one.
  assert.notEqual(feed.items[0].cover, first.cover);
  assert.equal(unb64(api.files.get(feed.items[0].cover).content), 'b');
  assert.equal(api.files.has(first.cover), false);
});

test('the feed keeps the 30 newest posts; the media of a dropped post is deleted', async () => {
  const items = Array.from({ length: 30 }, (_, i) => ({ id: 'p' + i, published: new Date(Date.UTC(2026, 10, 1 + i)).toISOString(), title: { en: 'P' + i } }));
  items[0].cover = 'media/p0-cover-x.jpg'; items[0].clip = 'media/p0-clip-x.mp4';
  items[1].cover = 'media/p1-cover-x.jpg';
  const api = fakeApi({ v: 1, items });
  for (const p of ['media/p0-cover-x.jpg', 'media/p0-clip-x.mp4', 'media/p1-cover-x.jpg']) api.files.set(p, { content: b64('m'), sha: 'm-' + p });
  await publish(api, post('Newest'), {}, { now });
  const feed = feedOf(api);
  assert.equal(feed.items.length, 30);
  assert.equal(feed.items[0].id, '2026-12-20-newest');
  assert.ok(!feed.items.some((i) => i.id === 'p0'));
  assert.equal(api.files.has('media/p0-cover-x.jpg'), false);
  assert.equal(api.files.has('media/p0-clip-x.mp4'), false);
  assert.equal(api.files.has('media/p1-cover-x.jpg'), true);
});

test('the repo, branch and folder come from one config; feed at the repo root by default', async () => {
  assert.deepEqual({ owner: CONFIG.owner, repo: CONFIG.repo, branch: CONFIG.branch, path: CONFIG.path }, { owner: 'XenoORIGIN', repo: 'xenion-news', branch: 'main', path: '' });
  assert.equal(CONFIG.site, 'https://xenoorigin.github.io/xenion-news/');
  const calls = [];
  const fakeFetch = async (url, init = {}) => {
    calls.push({ url, init });
    return { ok: true, status: 200, json: async () => ({ sha: 's1', encoding: 'base64', content: b64('{"v":1,"items":[]}') }) };
  };
  const api = githubApi('tok', fakeFetch);
  const f = await api.get('feed.json');
  assert.equal(f.sha, 's1');
  assert.ok(calls[0].url.startsWith('https://api.github.com/repos/XenoORIGIN/xenion-news/contents/feed.json?ref=main'), calls[0].url);
  assert.equal(calls[0].init.headers.Authorization, 'Bearer tok');
  await api.put('media/a.jpg', 'QUJD', null, 'msg "quoted"');
  assert.equal(calls[1].url, 'https://api.github.com/repos/XenoORIGIN/xenion-news/contents/media/a.jpg');
  assert.deepEqual(JSON.parse(calls[1].init.body), { message: 'msg "quoted"', branch: 'main', content: 'QUJD' });
  await api.put('feed.json', 'QUJD', 's1', 'm');
  assert.equal(JSON.parse(calls[2].init.body).sha, 's1');
  const sub = githubApi('tok', fakeFetch, { ...CONFIG, path: 'news' });
  await sub.get('feed.json');
  assert.ok(calls[3].url.startsWith('https://api.github.com/repos/XenoORIGIN/xenion-news/contents/news/feed.json?'), calls[3].url);
});

test('the token stays for this visit only, unless "remember on this phone" is ticked', () => {
  const mem = () => { const m = new Map(); return { getItem: (k) => (m.has(k) ? m.get(k) : null), setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k), m }; };
  const session = mem(), local = mem();
  const t = tokenStore(session, local);
  t.set('a', false);
  assert.equal(t.get(), 'a'); assert.equal(local.m.size, 0); assert.equal(t.remembered(), false);
  t.set('b', true);
  assert.equal(t.get(), 'b'); assert.equal(session.m.size, 0); assert.equal(t.remembered(), true);
  t.forget();
  assert.equal(t.get(), ''); assert.equal(session.m.size + local.m.size, 0);
});

test('remove deletes the item and its media', async () => {
  const api = fakeApi();
  const item = await publish(api, post('Gone soon'), {
    cover: { base64: b64('c'), size: 1, type: 'image/jpeg' }, clip: { base64: b64('v'), size: 1, type: 'video/mp4' },
  }, { now });
  await publish(api, post('Stays'), {}, { now });
  await remove(api, item.id);
  assert.deepEqual(feedOf(api).items.map((i) => i.id), ['2026-12-20-stays']);
  assert.equal(api.files.has(item.cover), false);
  assert.equal(api.files.has(item.clip), false);
  // The feed changes before the media goes, so the app never points at a missing file.
  const order = api.log.filter((l) => l[0] !== 'get').slice(-3).map((l) => l[0] + ' ' + l[1]);
  assert.equal(order[0], 'put feed.json');
});

test('item ids are unique (date + slug, suffix -2 on clash)', () => {
  assert.equal(makeId(now, 'Xenion 1.0 — Full Release!', []), '2026-12-20-xenion-1-0-full-release');
  assert.equal(makeId(now, 'Hi', ['2026-12-20-hi']), '2026-12-20-hi-2');
  assert.equal(makeId(now, 'Hi', ['2026-12-20-hi', '2026-12-20-hi-2']), '2026-12-20-hi-3');
  assert.equal(makeId(now, 'ข่าวใหม่', []), '2026-12-20-post');
  assert.ok(makeId(now, 'x'.repeat(200), []).length <= 11 + 40);
});

let failed = 0;
for (const t of tests) {
  try { await t.fn(); console.log('PASS ' + t.name); } catch (e) { failed++; console.log('FAIL ' + t.name + '\n  ' + (e && e.stack || e)); }
}
console.log(`${tests.length - failed}/${tests.length} passed`);
process.exit(failed ? 1 : 0);
