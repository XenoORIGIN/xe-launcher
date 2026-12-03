# Xenion News

The app reads `feed.json` from https://xenoorigin.github.io/xe-launcher/news/feed.json (a few times a day) and
shows a notification for each new post with `"notify": true`. Media paths are relative to this folder.

## Posting from the phone

Open https://xenoorigin.github.io/xe-launcher/news/admin.html (not linked anywhere, `noindex`). The first time,
paste a fine-grained GitHub token limited to `XenoORIGIN/xe-launcher` with **Contents: Read and write**. It is
kept only in that browser's storage ("Forget" removes it) and never goes into the repo. The page uploads the
cover and clip first, then writes `feed.json` through the GitHub contents API on `main`, and says when the
site has the post (about a minute).

## Posting as Claude

1. On `main`, put media in `website/news/media/` named `<id>-cover.jpg` (JPEG ≤ 1080 px, well under 2 MB)
   and `<id>-clip.mp4` (≤ 50 MB).
2. Add the item at the top of `items` in `feed.json` (newest first, at most 30):

```json
{
  "id": "2026-12-20-full-release",
  "published": "2026-12-20T10:00:00Z",
  "title": { "en": "Xenion 1.0 Full Release", "th": "Xenion 1.0 Full Release มาแล้ว" },
  "body": { "en": "…", "th": "…" },
  "cover": "media/2026-12-20-full-release-cover.jpg",
  "clip": "media/2026-12-20-full-release-clip.mp4",
  "link": { "url": "https://…", "label": { "en": "Get it", "th": "ดาวน์โหลด" } },
  "notify": true
}
```

3. Check it with `python3 -m json.tool website/news/feed.json`, commit only `website/news/`, push to `main`.
   The Website workflow deploys it.

Rules the app follows: `v` must be 1; an `id` is never reused (a new id = a new notification); items without
`id` or `title` are skipped; `th` falls back to `en` and back; `notify: false` lists the post without a
notification; posts dated more than 3 days before a phone first checked stay quiet on that phone.

Tests for the admin page logic: `node website/news/admin.test.mjs`.
