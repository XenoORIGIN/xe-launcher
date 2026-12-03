# Xenion News

Content of the news repo (planned: `XenoORIGIN/xenion-news`, served by GitHub Pages from `main`, repo root).
It lives in its own repo so a token that can post news can't touch the app's code or releases.

The app reads `feed.json` from https://xenoorigin.github.io/xenion-news/feed.json (when Home is shown, at most
hourly, and every 6 hours in the background) and shows a notification for a new post with `"notify": true`
published in the last 3 days. Media paths are relative to the feed.

Moving it elsewhere: change `CONFIG` at the top of `admin.js` and `NewsFeed.BASE` in the app
(`app/src/main/java/com/xenoorigin/xelauncher/news/NewsFeed.kt`).

## Posting from the phone

Open https://xenoorigin.github.io/xenion-news/admin.html (not linked anywhere, `noindex`). Paste a
**fine-grained** GitHub token limited to `XenoORIGIN/xenion-news` only, **Contents: Read and write**, with an
expiry. By default it is kept only until the tab closes (sessionStorage); tick "Remember on this phone" to keep
it in localStorage. "Forget" removes it. The page uploads the cover and clip first, then writes `feed.json`
through the GitHub contents API (with the file's sha), and says when the site has the post.

## Posting as Claude

1. Put media in `media/`, each upload under a new name (phones cache by URL):
   `<id>-cover-<stamp>.jpg` (JPEG ≤ 1080 px, well under 2 MB) and `<id>-clip-<stamp>.mp4` (≤ 15 MB).
2. Add the item to `items` in `feed.json` (newest first, at most 30; delete the media of posts that fall out):

```json
{
  "id": "2026-12-20-full-release",
  "published": "2026-12-20T10:00:00Z",
  "title": { "en": "Xenion 1.0 Full Release", "th": "Xenion 1.0 Full Release มาแล้ว" },
  "body": { "en": "…", "th": "…" },
  "cover": "media/2026-12-20-full-release-cover-mj1x.jpg",
  "clip": "media/2026-12-20-full-release-clip-mj1x.mp4",
  "link": { "url": "https://…", "label": { "en": "Get it", "th": "ดาวน์โหลด" } },
  "notify": true
}
```

3. Check it with `python3 -m json.tool feed.json`, commit, push to `main`. Pages deploys it in about a minute.

Rules the app follows: `v` must be 1; an `id` is never reused (a new id = a new notification); items without
`id` or `title` are skipped; `th` falls back to `en` and back; `notify: false` lists the post without a
notification; only posts published within the last 3 days are announced (older ones are listed quietly).

Tests for the admin page logic: `node admin.test.mjs`.
