"""Record checked-out source separately from observed JNI artifacts."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MAINLINE_BASE = "74449c731fb5ebcbb13dd950aa2016feef83a76c"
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
    vendor = "SoftFever_VERSION" if common is None else "Snapmaker_VERSION"
    for name in (vendor, "SLIC3R_VERSION"):
        version = one(r'^set\(' + name + r'\s+"([0-9]+(?:\.[0-9]+)+)"\)', settings)
        if common is not None and version != one(r'^#define\s+' + name + r'\s+"([\d.]+)"', common):
            raise ValueError(f"version.inc and common_func.hpp disagree on {name}")
        result[name] = version
    result["catalogue"] = one(r'^\s*const val ORCA_PROFILE_TAG\s*=\s*"(v[\d.]+)"', catalog)
    return result


def identity(root, mainline=None):
    fork = mainline or root / SUB
    if Path(git(fork, "rev-parse", "--show-toplevel")).resolve() != fork.resolve():
        if mainline:
            raise ValueError("--mainline must point to the root of the OrcaSlicer checkout")
        raise ValueError("initialize the Orca submodule first")
    info = versions(
        (fork / "version.inc").read_text(encoding="utf8"),
        None if mainline else (fork / "src/common_func/common_func.hpp").read_text(encoding="utf8"),
        (root / CATALOG).read_text(encoding="utf8"))
    if mainline:
        if info["SoftFever_VERSION"] != "2.5.4":
            raise ValueError("expected mainline OrcaSlicer 2.5.4")
        git(fork, "merge-base", "--is-ancestor", MAINLINE_BASE, "HEAD")
        info["mainline_base"] = MAINLINE_BASE
        engine = f"Mainline Orca {info['SoftFever_VERSION']}"
    else:
        engine = f"Snapmaker Orca {info['Snapmaker_VERSION']}"
    info["android"] = git(root, "rev-parse", "HEAD")
    info["gitlink"] = git(root, "rev-parse", "HEAD:" + SUB)
    info["fork"] = git(fork, "rev-parse", "HEAD")
    info["fork_dirty"] = bool(git(fork, "status", "--porcelain"))
    info["android_dirty"] = bool(git(root, "status", "--porcelain", "--ignore-submodules=all"))
    info["runtime"] = (
        f"{engine} (Android ARM64, "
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
    parser.add_argument("--mainline", type=Path, help="isolated OrcaSlicer 2.5.4 checkout")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--deps", type=Path)
    parser.add_argument("--build", type=Path)
    parser.add_argument("--header", type=Path)
    parser.add_argument("--artifact", action="append", type=Path, default=[])
    args = parser.parse_args()
    record = identity(args.root.resolve(), args.mainline)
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
            r"CMAKE_CXX_FLAGS_RELEASE|SLICER_BACKEND|ORCA_MAINLINE_DIR|ORCA_MAINLINE_CGAL_INCLUDE):[^=]+=(.*)$",
            cache.read_text("utf8"), re.M))
        configured = record["flags"].get("ORCA_MAINLINE_DIR")
        if (Path(configured).resolve() if configured else None) != (
                args.mainline.resolve() if args.mainline else None):
            raise ValueError("--mainline must match ORCA_MAINLINE_DIR in the build cache")
        if not configured:
            record["flags"].pop("ORCA_MAINLINE_DIR", None)
            record["flags"].pop("ORCA_MAINLINE_CGAL_INCLUDE", None)
    args.output.write_text(json.dumps(record, indent=2, sort_keys=True) + "\n", encoding="utf8")
    if args.header:
        header = '#pragma once\n#define ANDROID_ORCA_VERSION ' + json.dumps(record["runtime"]) + '\n'
        if not args.header.exists() or args.header.read_text("utf8") != header:
            args.header.write_text(header, encoding="utf8")


if __name__ == "__main__":
    main()
