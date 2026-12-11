# Aqualis Client APK (for a GitHub Release)

- File: `aqualis.apk` — Aqualis 2.4.0, versionCode 68, arm64-v8a, Android 12+
- Signed by: CN=Xenion Launcher, O=XenoORIGIN (APK Signature Scheme v2)
- SHA-256: `c9ee1d43172b089f772be28f21cab100cdf23f530be32d060376b648782938a7`

This folder is only a hand-off spot. Publish the file as a GitHub Release in this repo:

- tag `aqualis-build-68` (the in-app updater only looks for `aqualis-build-<versionCode>`)
- prerelease = false (the in-app updater skips prereleases)
- **make_latest = false** (Xenion's links use releases/latest)
- asset name `aqualis.apk`

Do not move it into `release/` (publish.yml would ship it as a Xenion release).
