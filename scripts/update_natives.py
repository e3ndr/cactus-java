#!/usr/bin/env python3
"""Fetch the cactus_runtime (HuggingFace) native libraries + reference header
into src/main/resources/natives/<platform>/ and scripts/cactus.h, and the
bundled .cact test models (from the separate Cactus-Compute/<model> repos)
into src/test/resources/models/.

Exits non-zero if any fetch fails, so a partial update is never silent.
"""

import pathlib
import sys
import tempfile
import urllib.error
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
SCRIPTS_DIR = pathlib.Path(__file__).resolve().parent
NATIVES_DIR = ROOT / "src" / "main" / "resources" / "natives"
TEST_MODELS_DIR = ROOT / "src" / "test" / "resources" / "models"

RUNTIME_VERSION = "4.2.2"
RUNTIME_RELEASE_BASE = f"https://huggingface.co/Cactus-Compute/cactus/resolve/main/releases/{RUNTIME_VERSION}"
RUNTIME_BASE = f"{RUNTIME_RELEASE_BASE}/python"
RUNTIME_HEADER_URL = f"{RUNTIME_RELEASE_BASE}/windows-x86_64/cactus.h"

MODELS = {
    "needle3.cact": "https://huggingface.co/Cactus-Compute/needle3/resolve/d6c7d6a2e9655505e0f8e23339356dd1705900eb/needle3.cact",
    "whistle.cact": "https://huggingface.co/Cactus-Compute/whistle/resolve/88cb00eeb8928ddbcd410b491584f938ba030b07/whistle.cact",
    "mirage.cact": "https://huggingface.co/Cactus-Compute/mirage/resolve/76c1e9e53381aca8fc3843c636216c96ff220122/mirage.cact",
}

RUNTIME_TAGS = {
    "macosx_11_0_arm64": "macos-aarch64",
    "macosx_11_0_x86_64": "macos-x86_64",
    "manylinux2014_aarch64": "linux-aarch64",
    "manylinux2014_x86_64": "linux-x86_64",
    "musllinux_1_2_aarch64": "linux-musl-aarch64",
    "musllinux_1_2_x86_64": "linux-musl-x86_64",
    "win_amd64": "windows-x86_64",
    "win_arm64": "windows-aarch64",
}

LIB_EXTS = (".so", ".dll", ".dylib")


def extract_libs(whl_path: pathlib.Path, out_dir: pathlib.Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(whl_path) as zf:
        for name in zf.namelist():
            if not any(name.endswith(ext) for ext in LIB_EXTS):
                continue
            filename = pathlib.Path(name).name
            dest = out_dir / filename
            dest.write_bytes(zf.read(name))
            print(f"  -> {dest.relative_to(ROOT)} ({dest.stat().st_size:,} bytes)")


def fetch_cactus_runtime(tmp: pathlib.Path) -> list[str]:
    print(f"Fetching cactus_runtime {RUNTIME_VERSION} wheels from HuggingFace...")
    failures: list[str] = []
    for tag, plat_dir in RUNTIME_TAGS.items():
        fname = f"cactus_runtime-{RUNTIME_VERSION}-py3-none-{tag}.whl"
        url = f"{RUNTIME_BASE}/{fname}"
        whl = tmp / fname
        try:
            print(f"  downloading {fname}")
            urllib.request.urlretrieve(url, whl)
            extract_libs(whl, NATIVES_DIR / plat_dir)
        except urllib.error.HTTPError as exc:
            msg = f"failed ({exc.code}): {fname}"
            failures.append(msg)
            print(f"  {msg}")
    return failures


def fetch_cactus_header() -> None:
    dest = SCRIPTS_DIR / "cactus.h"
    print(f"Fetching reference cactus.h ({RUNTIME_VERSION})...")
    urllib.request.urlretrieve(RUNTIME_HEADER_URL, dest)
    print(f"  -> {dest.relative_to(ROOT)} ({dest.stat().st_size:,} bytes)")


def fetch_test_models() -> list[str]:
    TEST_MODELS_DIR.mkdir(parents=True, exist_ok=True)
    print("Fetching .cact models into src/test/resources/models/...")
    failures: list[str] = []
    for fname, url in MODELS.items():
        dest = TEST_MODELS_DIR / fname
        try:
            print(f"  downloading {fname}")
            urllib.request.urlretrieve(url, dest)
            print(f"  -> {dest.relative_to(ROOT)} ({dest.stat().st_size:,} bytes)")
        except urllib.error.HTTPError as exc:
            msg = f"failed ({exc.code}): {fname}"
            failures.append(msg)
            print(f"  {msg}")
    return failures


def main() -> None:
    fetch_cactus_header()
    failures: list[str] = []
    with tempfile.TemporaryDirectory(prefix="cactus-wheels-") as tmp_str:
        tmp = pathlib.Path(tmp_str)
        failures += fetch_cactus_runtime(tmp)
    failures += fetch_test_models()
    if failures:
        print(f"\n{len(failures)} fetch(es) failed - the tree is INCOMPLETE:")
        for failure in failures:
            print(f"  {failure}")
        sys.exit(1)
    print("Done.")


if __name__ == "__main__":
    main()