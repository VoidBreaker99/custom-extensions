#!/usr/bin/env python3
"""Builds Aniyomi/Mihon extension repositories under ./repo (manga) and ./repo/anime (anime)."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPO_DIR = ROOT / "repo"
WEBSITE_URL = "https://github.com/VoidBreaker99/custom-extensions"


@dataclass(frozen=True)
class StoreConfig:
    sources_dir: Path
    core_icon: Path
    output_dir: Path
    pkg_prefix: str
    apk_prefix: str
    label_prefix: str
    lib_version_prefix: str
    store_name: str
    store_short_name: str
    include_index_v2_null: bool


MANGA_STORE = StoreConfig(
    sources_dir=ROOT / "sources",
    core_icon=ROOT / "core" / "src" / "main" / "res" / "mipmap-xxhdpi" / "ic_launcher.png",
    output_dir=REPO_DIR,
    pkg_prefix="eu.kanade.tachiyomi.extension",
    apk_prefix="tachiyomi",
    label_prefix="Tachiyomi",
    lib_version_prefix="1.4",
    store_name="Custom Extensions",
    store_short_name="Custom",
    include_index_v2_null=False,
)

ANIME_STORE = StoreConfig(
    sources_dir=ROOT / "anime-sources",
    core_icon=ROOT / "anime-core" / "src" / "main" / "res" / "mipmap-xxhdpi" / "ic_launcher.png",
    output_dir=REPO_DIR / "anime",
    pkg_prefix="eu.kanade.tachiyomi.animeextension",
    apk_prefix="aniyomi",
    label_prefix="Aniyomi",
    lib_version_prefix="14",
    store_name="Custom Video Extensions",
    store_short_name="Custom Video",
    include_index_v2_null=True,
)


def generate_source_id(name: str, lang: str, version_id: int = 1) -> int:
    """Matches HttpSource.generateId / AnimeHttpSource.generateId."""
    key = f"{name.lower()}/{lang}/{version_id}"
    digest = hashlib.md5(key.encode("utf-8")).digest()
    return int.from_bytes(digest[:8], "big") & 0x7FFFFFFFFFFFFFFF


def extract_apk_sha256_fingerprint(apk_path: Path) -> str:
    """Extracts the lowercase 64-char SHA-256 digest of the APK signing certificate."""
    android_home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    apksigner_candidates: list[Path] = []
    if android_home:
        build_tools = Path(android_home) / "build-tools"
        if build_tools.is_dir():
            for bt_dir in sorted(build_tools.iterdir(), reverse=True):
                apksigner_candidates.append(bt_dir / "apksigner")
                apksigner_candidates.append(bt_dir / "apksigner.bat")

    for apksigner in apksigner_candidates:
        if apksigner.is_file():
            proc = subprocess.run(
                [str(apksigner), "verify", "--print-certs", str(apk_path)],
                capture_output=True,
                text=True,
                check=False,
            )
            combined = f"{proc.stdout}\n{proc.stderr}"
            match = re.search(r"SHA-256 digest:\s*([0-9a-fA-F]{64})", combined)
            if match:
                return match.group(1).lower()

    proc = subprocess.run(
        ["keytool", "-printcert", "-jarfile", str(apk_path)],
        capture_output=True,
        text=True,
        check=False,
    )
    combined = f"{proc.stdout}\n{proc.stderr}"
    match = re.search(r"SHA256:\s*([0-9A-Fa-f:]+)", combined)
    if match:
        return match.group(1).replace(":", "").lower()

    raise RuntimeError(f"Could not extract SHA-256 signing fingerprint from {apk_path}: {combined}")


def parse_build_gradle(gradle_file: Path) -> tuple[str, int, int]:
    text = gradle_file.read_text(encoding="utf-8")
    name_match = re.search(r"""extName\s*=\s*['"]([^'"]+)['"]""", text)
    ver_match = re.search(r"""extVersionCode\s*=\s*(\d+)""", text)
    nsfw_match = re.search(r"""isNsfw\s*=\s*(true|false)""", text)

    if not name_match or not ver_match:
        raise ValueError(f"Missing extName or extVersionCode in {gradle_file}")

    ext_name = name_match.group(1)
    version_code = int(ver_match.group(1))
    nsfw = 1 if (nsfw_match and nsfw_match.group(1) == "true") else 0
    return ext_name, version_code, nsfw


def find_icon(ext_dir: Path, fallback_icon: Path) -> Path:
    candidates = [
        ext_dir / "icon.png",
        ext_dir / "src" / "main" / "res" / "mipmap-xxhdpi" / "ic_launcher.png",
        fallback_icon,
    ]
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    raise FileNotFoundError(f"No PNG icon found for {ext_dir}")


def find_release_apk(ext_dir: Path) -> Path:
    apk_dir = ext_dir / "build" / "outputs" / "apk" / "release"
    apks = sorted(apk_dir.glob("*.apk"))
    if not apks:
        raise FileNotFoundError(f"No release APK found in {apk_dir}")
    return apks[0]


def build_store(cfg: StoreConfig, require_apks: bool) -> list[dict]:
    apk_out_dir = cfg.output_dir / "apk"
    icon_out_dir = cfg.output_dir / "icon"
    apk_out_dir.mkdir(parents=True, exist_ok=True)
    icon_out_dir.mkdir(parents=True, exist_ok=True)

    entries: list[dict] = []
    signing_fingerprint = "0" * 64

    if cfg.sources_dir.is_dir():
        for lang_dir in sorted(p for p in cfg.sources_dir.iterdir() if p.is_dir()):
            lang = lang_dir.name
            for ext_dir in sorted(p for p in lang_dir.iterdir() if p.is_dir()):
                gradle_file = ext_dir / "build.gradle"
                meta_file = ext_dir / "extension.json"
                if not gradle_file.is_file() or not meta_file.is_file():
                    continue

                ext_name, version_code, nsfw = parse_build_gradle(gradle_file)
                meta = json.loads(meta_file.read_text(encoding="utf-8"))

                pkg = f"{cfg.pkg_prefix}.{lang}.{ext_dir.name}"
                version_name = f"{cfg.lib_version_prefix}.{version_code}"
                apk_filename = f"{cfg.apk_prefix}-{lang}.{ext_dir.name}-v{version_name}.apk"

                if require_apks:
                    built_apk = find_release_apk(ext_dir)
                    target_apk = apk_out_dir / apk_filename
                    shutil.copy2(built_apk, target_apk)
                    if signing_fingerprint == "0" * 64:
                        signing_fingerprint = extract_apk_sha256_fingerprint(target_apk)

                icon_src = find_icon(ext_dir, cfg.core_icon)
                shutil.copy2(icon_src, icon_out_dir / f"{pkg}.png")

                sources_json = []
                for src in meta.get("sources", []):
                    src_name = src["name"]
                    src_lang = src.get("lang", lang)
                    version_id = int(src.get("versionId", 1))
                    sources_json.append(
                        {
                            "name": src_name,
                            "lang": src_lang,
                            "id": generate_source_id(src_name, src_lang, version_id),
                            "baseUrl": src["baseUrl"].rstrip("/"),
                        }
                    )

                entries.append(
                    {
                        "name": f"{cfg.label_prefix}: {ext_name}",
                        "pkg": pkg,
                        "apk": apk_filename,
                        "lang": lang,
                        "code": version_code,
                        "version": version_name,
                        "nsfw": nsfw,
                        "sources": sources_json,
                    }
                )

    entries.sort(key=lambda e: (e["lang"], e["name"].lower()))

    (cfg.output_dir / "index.min.json").write_text(
        json.dumps(entries, separators=(",", ":"), ensure_ascii=False),
        encoding="utf-8",
    )
    (cfg.output_dir / "index.json").write_text(
        json.dumps(entries, indent=2, ensure_ascii=False),
        encoding="utf-8",
    )

    repo_meta: dict = {
        "meta": {
            "name": cfg.store_name,
            "shortName": cfg.store_short_name,
            "website": WEBSITE_URL,
            "signingKeyFingerprint": signing_fingerprint,
        }
    }
    if cfg.include_index_v2_null:
        repo_meta["index_v2"] = None

    (cfg.output_dir / "repo.json").write_text(
        json.dumps(repo_meta, indent=2, ensure_ascii=False),
        encoding="utf-8",
    )

    items_html = "\n".join(
        f"<li><strong>{e['name'].removeprefix(cfg.label_prefix + ': ')}</strong> "
        f"(v{e['version']}) — <a href=\"apk/{e['apk']}\">Download APK</a></li>"
        for e in entries
    )
    (cfg.output_dir / "index.html").write_text(
        f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>{cfg.store_name}</title>
  <style>
    body {{ font-family: system-ui, sans-serif; max-width: 720px; margin: 2rem auto; padding: 0 1rem; line-height: 1.5; }}
    code {{ background: #f2f2f2; padding: 0.2rem 0.4rem; border-radius: 4px; word-break: break-all; }}
  </style>
</head>
<body>
  <h1>{cfg.store_name}</h1>
  <p>Add this URL in Aniyomi under <strong>More → Settings → Browse → Extension repos</strong>:</p>
  <p><code id="repo-url">index.min.json</code></p>
  <h2>Available Extensions ({len(entries)})</h2>
  <ul>
    {items_html}
  </ul>
  <script>
    const base = window.location.href.replace(/index\\.html$/, '').replace(/\\/$/, '');
    document.getElementById('repo-url').textContent = base + '/index.min.json';
  </script>
</body>
</html>
""",
        encoding="utf-8",
    )
    return entries


def build_all(require_apks: bool = True) -> None:
    if REPO_DIR.exists():
        shutil.rmtree(REPO_DIR)

    manga_entries = build_store(MANGA_STORE, require_apks=require_apks)
    anime_entries = build_store(ANIME_STORE, require_apks=require_apks)
    print(
        f"Generated repositories at {REPO_DIR}: "
        f"{len(manga_entries)} manga extension(s), {len(anime_entries)} anime extension(s)."
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--no-apks",
        action="store_true",
        help="Generate index.min.json, repo.json, and icons without requiring built APKs.",
    )
    args = parser.parse_args()
    build_all(require_apks=not args.no_apks)
