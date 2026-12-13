# Custom Aniyomi Extensions Repository

This repository builds and hosts **1 APK per source** as an **Aniyomi Extension Repository** (`index.min.json` + `.apk` files + icons) on GitHub Pages, so you can add **one repo link** inside Aniyomi, see the list of your sources, and install/update them directly inside the app.

## Included Sources
- **SB Gallery** (`sources/en/source01`) — threads as entries, thread pages as chapters with images & animated GIFs.

---

## Step 1: Push to GitHub

1. Create a new repository on [GitHub](https://github.com/) (e.g., `custom-extensions`).
2. Push this folder:
   ```powershell
   git init
   git add .
   git commit -m "Add source01 extension and repo builder"
   git branch -M main
   git remote add origin https://github.com/<YOUR_USERNAME>/<YOUR_REPO>.git
   git push -u origin main
   ```

## Step 2: Turn On GitHub Pages (Once)

1. Wait ~2 minutes for the **Actions** workflow (**Build and Host Aniyomi Extensions**) to finish its first run. It creates a `gh-pages` branch automatically.
2. On GitHub, open **Settings → Pages**:
   - **Source:** `Deploy from a branch`
   - **Branch:** `gh-pages` / `(root)`
   - Click **Save**.

## Step 3: Add the Repo in Aniyomi & Download Extensions

1. Open **Aniyomi** on your phone.
2. Go to **More → Settings → Browse** and enable the **18+ / restricted sources** toggle if needed.
3. Go to **More → Settings → Browse → Extension repos → Add**:
   ```text
   https://<YOUR_USERNAME>.github.io/<YOUR_REPO>/index.min.json
   ```
4. Go to **Browse → Extensions** (Manga tab) and pull down to refresh.
5. You will see **SB Gallery** (and every future source you add) in the list — tap **Install**, then **Trust**.
6. Go to **Browse → Sources** and open **SB Gallery** to view images and GIFs.

*(You can also download the built APKs directly from GitHub under **Actions → latest run → aniyomi-extensions-repo**.)*

---

## Optional: Permanent Signing Key (For Smooth In-Place Updates)

Without extra setup, GitHub Actions signs each APK with a temporary debug key, which works fine (though updating an already-installed extension may ask you to uninstall the old version first).

To allow **one-tap updates** directly inside Aniyomi without uninstalling:
1. Create a keystore once on Windows:
   ```powershell
   keytool -genkeypair -v -keystore release.jks -alias extkey -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Convert `release.jks` to Base64 in PowerShell:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard
   ```
3. In your GitHub repo **Settings → Secrets and variables → Actions**, add:
   - `SIGNING_KEYSTORE_BASE64`: paste from clipboard
   - `KEY_ALIAS`: `extkey`
   - `KEYSTORE_PASSWORD`: your keystore password
   - `KEY_PASSWORD`: your key password

---

## Adding More Sources Later

Each source lives in its own folder under `sources/<lang>/<sourcename>/`:
- `build.gradle` (`extName`, `extClass`, `extVersionCode`, `isNsfw`)
- `extension.json` (`sources` metadata for `index.min.json`)
- `src/main/java/...` (source & parser code)
- `src/main/res/mipmap-xxhdpi/ic_launcher.png` (optional custom icon)

`settings.gradle.kts`, `scripts/build_repo.py`, and GitHub Actions automatically discover and publish every folder under `sources/`.
