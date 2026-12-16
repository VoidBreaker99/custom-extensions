# Custom Aniyomi Extensions Repository

This repository builds and hosts **1 APK per source** for both **Manga (image/GIF)** and **Anime (video)** extensions on GitHub Pages (`gh-pages` branch).

## Included Sources
- **Manga / Image (`sources/en/source01`):** `SB Gallery`
- **Anime / Video (`anime-sources/en/video01`):** `FSV Video`

---

## Add the Repos in Aniyomi

1. Open **Aniyomi** on your phone.
2. Go to **More → Settings → Browse** and enable the **18+ / restricted sources** toggle if needed.
3. Add the **Manga** repo under **More → Settings → Browse → Manga extension repos**:
   ```text
   https://raw.githubusercontent.com/<YOUR_USERNAME>/<YOUR_REPO>/gh-pages/index.min.json
   ```
4. Add the **Anime (Video)** repo under **More → Settings → Browse → Anime extension repos**:
   ```text
   https://raw.githubusercontent.com/<YOUR_USERNAME>/<YOUR_REPO>/gh-pages/anime/index.min.json
   ```
5. Open **Browse → Extensions** (Manga or Anime tab), pull down to refresh, tap **Install**, then **Trust**.

*(If you enable **Settings → Pages → Branch: `gh-pages` / `(root)`**, you can also use `https://<YOUR_USERNAME>.github.io/<YOUR_REPO>/index.min.json` and `.../anime/index.min.json`.)*

---

## Optional: Permanent Signing Key (For Smooth In-Place Updates)

1. Create a keystore once on Windows:
   ```powershell
   keytool -genkeypair -v -keystore release.jks -alias extkey -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Convert `release.jks` to Base64 in PowerShell:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard
   ```
3. In your GitHub repo **Settings → Secrets and variables → Actions**, add:
   - `SIGNING_KEYSTORE_BASE64`, `KEY_ALIAS` (`extkey`), `KEYSTORE_PASSWORD`, `KEY_PASSWORD`
