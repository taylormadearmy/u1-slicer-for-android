"""Record checked-out source separately from observed JNI artifacts."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SUB = "app/src/main/cpp/orcaslicer"
CATALOG = "app/src/main/java/com/u1/slicer/machine/VendorCatalogClient.kt"
LIB = "lib/arm64-v8a/libprusaslicer-jni.so"


def git(root, *args):
    return subprocess.check_output(["git", *args], cwd=root, encoding="utf8").strip()


def versions(settings, common, catalog):
    def one(pattern, source):
        matches = re.findall(pattern, source, re.M)
        if len(matches) != 1:
            raise ValueError(f"expected one version matching {pattern}")
        return matches[0]

    result = {}
    for name in ("Snapmaker_VERSION", "SLIC3R_VERSION"):
        version = one(r'^set\(' + name + r'\s+"([0-9]+(?:\.[0-9]+)+)"\)', settings)
        if version != one(r'^#define\s+' + name + r'\s+"([\d.]+)"', common):
            raise ValueError(f"version.inc and common_func.hpp disagree on {name}")
        result[name] = version
    result["catalogue"] = one(r'^\s*const val ORCA_PROFILE_TAG\s*=\s*"(v[\d.]+)"', catalog)
    return result


def identity(root):
    fork = root / SUB
    if Path(git(fork, "rev-parse", "--show-toplevel")).resolve() != fork.resolve():
        raise ValueError("initialize the Orca submodule first")
    info = versions(*(p.read_text(encoding="utf8") for p in (
        fork / "version.inc", fork / "src/common_func/common_func.hpp", root / CATALOG)))
    info["android"] = git(root, "rev-parse", "HEAD")
    info["gitlink"] = git(root, "rev-parse", "HEAD:" + SUB)
    info["fork"] = git(fork, "rev-parse", "HEAD")
    info["fork_dirty"] = bool(git(fork, "status", "--porcelain"))
    info["android_dirty"] = bool(git(root, "status", "--porcelain", "--ignore-submodules=all"))
    info["runtime"] = (
        f"Snapmaker Orca {info['Snapmaker_VERSION']} (Android ARM64, "
        f"{info['fork'][:12]}/{info['android'][:12]}"
        + (", dirty" if info["android_dirty"] or info["fork_dirty"] else "") + ")")
    return info


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def artifact(path):
    record = {"name": path.name, "bytes": path.stat().st_size, "sha256": sha(path)}
    if path.suffix == ".apk":
        with zipfile.ZipFile(path) as archive:
            if archive.namelist().count(LIB) != 1:
                raise ValueError(f"expected exactly one {LIB}")
            record["jni_sha256"] = hashlib.sha256(archive.read(LIB)).hexdigest()
    return record


def dependencies(root):
    result = {}
    for dep in sorted(root.iterdir()):
        digest = hashlib.sha256()
        count = 0
        for sub in ("include", "lib"):
            for file in sorted((dep / sub).rglob("*")):
                if file.is_file():
                    digest.update(file.relative_to(dep).as_posix().encode() + b"\0")
                    digest.update(bytes.fromhex(sha(file)))
                    count += 1
        if count:
            result[dep.name] = {"files": count, "sha256": digest.hexdigest()}
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--deps", type=Path)
    parser.add_argument("--build", type=Path)
    parser.add_argument("--header", type=Path)
    parser.add_argument("--artifact", action="append", type=Path, default=[])
    args = parser.parse_args()
    record = identity(args.root.resolve())
    if args.artifact:
        record["observed_artifacts"] = [artifact(p) for p in args.artifact]
    if args.deps:
        record["dependencies"] = dependencies(args.deps)
    if args.build:
        cache = args.build / "CMakeCache.txt"
        record["cache_sha256"] = sha(cache)
        ninja = args.build / "build.ninja"
        record["ninja_sha256"] = sha(ninja)
        # Android's toolchain can leave the Release cache entry empty while
        # adding optimization flags directly to the generated compile rules.
        record["compile_flags"] = sorted(set(re.findall(
            r"^  FLAGS = (.+)$", ninja.read_text("utf8"), re.M)))
        compiler_files = list((args.build / "CMakeFiles").glob("*/CMakeCXXCompiler.cmake"))
        if len(compiler_files) != 1:
            raise ValueError("expected a single compiler configuration in a clean build directory")
        record["compiler"] = dict(re.findall(
            r'^set\(CMAKE_CXX_COMPILER_(ID|VERSION) "([^"]+)"\)',
            compiler_files[0].read_text("utf8"), re.M))
        record["flags"] = dict(re.findall(
            r"^(ANDROID_ABI|ANDROID_PLATFORM|ANDROID_STL|CMAKE_BUILD_TYPE|CMAKE_TOOLCHAIN_FILE|"
            r"CMAKE_CXX_FLAGS_RELEASE|SLICER_BACKEND):[^=]+=(.*)$", cache.read_text("utf8"), re.M))
    args.output.write_text(json.dumps(record, indent=2, sort_keys=True) + "\n", encoding="utf8")
    if args.header:
        header = '#pragma once\n#define ANDROID_ORCA_VERSION ' + json.dumps(record["runtime"]) + '\n'
        if not args.header.exists() or args.header.read_text("utf8") != header:
            args.header.write_text(header, encoding="utf8")


if __name__ == "__main__":
    main()
