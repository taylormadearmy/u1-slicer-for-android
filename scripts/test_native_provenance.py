import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import native_provenance as provenance


class ProvenanceTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.fork = self.root / provenance.SUB
        (self.fork / "src/common_func").mkdir(parents=True)
        self.settings = 'set(Snapmaker_VERSION "2.4.3")\nset(SLIC3R_VERSION "01.10.01.50")'
        self.common = '#define Snapmaker_VERSION "2.4.3"\n#define SLIC3R_VERSION "01.10.01.50"'
        self.catalog = '    const val ORCA_PROFILE_TAG = "v2.2.4"'
        (self.fork / "version.inc").write_text(self.settings)
        (self.fork / "src/common_func/common_func.hpp").write_text(self.common)
        catalog = self.root / provenance.CATALOG
        catalog.parent.mkdir(parents=True)
        catalog.write_text(self.catalog)

    def test_conflicting_or_missing_version_fails(self):
        for common in ("", self.common.replace("2.4.3", "2.4.2"), self.common + "\n" + self.common):
            with self.assertRaises(ValueError):
                provenance.versions(self.settings, common, self.catalog)

    def test_mainline_requires_pinned_ancestor_and_uses_its_own_version(self):
        engine = self.root / "mainline"
        engine.mkdir()
        settings = 'set(SoftFever_VERSION "2.5.4")\nset(SLIC3R_VERSION "02.08.01.55")'
        (engine / "version.inc").write_text(settings)
        with patch.object(provenance, "git", side_effect=[
                str(engine), "", "a"*40, "b"*40, "c"*40, "", ""]) as git:
            record = provenance.identity(self.root, engine)
        git.assert_any_call(engine, "merge-base", "--is-ancestor", provenance.MAINLINE_BASE, "HEAD")
        self.assertEqual(provenance.MAINLINE_BASE, record["mainline_base"])
        self.assertNotIn("Snapmaker_VERSION", record)
        self.assertEqual("Mainline Orca 2.5.4 (Android ARM64, cccccccccccc/aaaaaaaaaaaa)",
                         record["runtime"])
        self.assertEqual("v2.2.4", record["catalogue"])
        self.assertEqual("02.08.01.55", record["SLIC3R_VERSION"])

    def test_mainline_rejects_other_versions_and_snapmaker_checkouts(self):
        with patch.object(provenance, "git", return_value=str(self.fork)):
            for settings in (self.settings, self.settings.replace("Snapmaker", "SoftFever")):
                (self.fork / "version.inc").write_text(settings)
                with self.assertRaises(ValueError):
                    provenance.identity(self.root, self.fork)

    def test_candidate_header_and_manifest_agree(self):
        output = self.root / "report.json"
        header = self.root / "engine.h"
        (self.root / "CMakeCache.txt").write_text("CMAKE_BUILD_TYPE:STRING=Release\n")
        (self.root / "build.ninja").write_text("build\n  FLAGS = -O3 -DNDEBUG\n")
        compiler = self.root / "CMakeFiles/3.22/CMakeCXXCompiler.cmake"
        compiler.parent.mkdir(parents=True)
        compiler.write_text('set(CMAKE_CXX_COMPILER_ID "Clang")\nset(CMAKE_CXX_COMPILER_VERSION "17.0.2")')
        args = ["script", "--root", str(self.root), "--output", str(output),
                "--header", str(header), "--build", str(self.root)]
        with patch("sys.argv", args), patch.object(provenance, "git", side_effect=[
                str(self.fork), "a"*40, "b"*40, "c"*40, " M foo", ""]):
            provenance.main()
        report = json.loads(output.read_text())
        self.assertEqual("b"*40, report["gitlink"])
        self.assertEqual("c"*40, report["fork"])
        self.assertEqual("v2.2.4", report["catalogue"])
        self.assertEqual("01.10.01.50", report["SLIC3R_VERSION"])
        self.assertEqual("Release", report["flags"]["CMAKE_BUILD_TYPE"])
        self.assertEqual(["-O3 -DNDEBUG"], report["compile_flags"])
        self.assertEqual({"ID": "Clang", "VERSION": "17.0.2"}, report["compiler"])
        self.assertEqual("Snapmaker Orca 2.4.3 (Android ARM64, cccccccccccc/aaaaaaaaaaaa, dirty)",
                         report["runtime"])
        self.assertIn(json.dumps(report["runtime"]), header.read_text())

    def test_build_manifest_rejects_mismatched_mainline_checkout(self):
        (self.root / "CMakeCache.txt").write_text(f"ORCA_MAINLINE_DIR:PATH={self.fork}\n")
        (self.root / "build.ninja").write_text("")
        compiler = self.root / "CMakeFiles/3.22/CMakeCXXCompiler.cmake"
        compiler.parent.mkdir(parents=True)
        compiler.write_text("")
        args = ["script", "--build", str(self.root), "--output", str(self.root / "output.json")]
        with patch.object(provenance, "identity", return_value={}):
            for extra in ([], ["--mainline", str(self.root / "other")]):
                with patch("sys.argv", args + extra), self.assertRaisesRegex(ValueError, "ORCA_MAINLINE_DIR"):
                    provenance.main()

    def test_missing_submodule_cannot_resolve_to_superproject(self):
        with patch.object(provenance, "git", return_value=str(self.root)), self.assertRaises(ValueError):
            provenance.identity(self.root)

    def test_apk_measures_embedded_bytes_and_requires_arm64(self):
        apk = self.root / "test.apk"
        with zipfile.ZipFile(apk, "w") as archive:
            archive.writestr("other.so", b"other")
        with self.assertRaises(ValueError):
            provenance.artifact(apk)
        with zipfile.ZipFile(apk, "a") as archive:
            archive.writestr(provenance.LIB, b"jni")
        self.assertEqual(hashlib.sha256(b"jni").hexdigest(), provenance.artifact(apk)["jni_sha256"])

    def test_dependency_digest_covers_paths_and_bytes(self):
        file = self.root / "boost/include/a"
        file.parent.mkdir(parents=True)
        file.write_bytes(b"one")
        first = provenance.dependencies(self.root)
        self.assertEqual(1, first["boost"]["files"])
        file.write_bytes(b"two")
        second = provenance.dependencies(self.root)
        self.assertNotEqual(first, second)
        file.rename(file.with_name("b"))
        self.assertNotEqual(second, provenance.dependencies(self.root))


if __name__ == "__main__":
    unittest.main()
