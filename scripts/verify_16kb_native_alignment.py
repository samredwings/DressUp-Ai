#!/usr/bin/env python3
"""Verify APK ZIP alignment and ELF PT_LOAD alignment for every packaged .so."""
from __future__ import annotations

import argparse
import glob
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

PAGE_SIZE = 16 * 1024


def find_zipalign() -> str:
    candidate = shutil.which("zipalign")
    if candidate:
        return candidate
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk:
        matches = glob.glob(os.path.join(sdk, "build-tools", "*", "zipalign"))
        if matches:
            return sorted(matches)[-1]
    raise RuntimeError("zipalign was not found on PATH or under ANDROID_HOME/build-tools")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", help="APK to inspect")
    args = parser.parse_args()
    readelf = shutil.which("readelf")
    if not readelf:
        raise RuntimeError("readelf is required to inspect ELF PT_LOAD alignment")

    zipalign = find_zipalign()
    zip_result = subprocess.run(
        [zipalign, "-c", "-P", "16", "4", args.apk],
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    if zip_result.returncode:
        print(zip_result.stdout, file=sys.stderr)
        raise RuntimeError("APK native-library ZIP alignment check failed")

    checked = 0
    failures: list[str] = []
    with zipfile.ZipFile(args.apk) as archive, tempfile.TemporaryDirectory() as temp_dir:
        libraries = [name for name in archive.namelist() if name.endswith(".so")]
        if not libraries:
            raise RuntimeError("APK contains no native shared libraries; expected MediaPipe JNI library")
        for index, name in enumerate(libraries):
            path = os.path.join(temp_dir, f"native-{index}.so")
            with open(path, "wb") as output:
                output.write(archive.read(name))
            result = subprocess.run(
                [readelf, "-lW", path],
                check=True,
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
            )
            alignments = [
                int(line.split()[-1], 0)
                for line in result.stdout.splitlines()
                if line.split() and line.split()[0] == "LOAD"
            ]
            checked += 1
            if not alignments or any(value < PAGE_SIZE for value in alignments):
                failures.append(f"{name}: LOAD alignments {[hex(x) for x in alignments]}")
            else:
                print(f"OK {name}: {', '.join(hex(x) for x in alignments)}")

    if failures:
        print("16 KB ELF alignment failures:", file=sys.stderr)
        print("\n".join(failures), file=sys.stderr)
        return 1
    print(f"Verified ZIP alignment and {checked} native libraries: all ELF LOAD segments are >= 16 KB.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, RuntimeError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        raise SystemExit(2)
