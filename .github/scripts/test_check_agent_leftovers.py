# Copyright 2026 Google LLC
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

"""Unit tests for `.github/scripts/check_agent_leftovers.py`.

Covers unauthorized JDK/Gradle toolchain detection in diffs and added files,
safe allowed versions (Java 17 bytecode, CI JDK 21), ignore-marker opt-outs,
and end-to-end execution against a temporary git repository.
"""

from __future__ import annotations

import contextlib
import io
import os
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

# Ensure `.github/scripts` is importable regardless of the working directory.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_agent_leftovers as leftovers  # noqa: E402


def _init_temp_git_repo(root: str) -> str:
    """Initializes a minimal git repo and returns the base commit SHA."""
    subprocess.run(["git", "init", "-q"], cwd=root, check=True)
    subprocess.run(["git", "config", "user.name", "Test"], cwd=root, check=True)
    subprocess.run(["git", "config", "user.email", "test@example.com"], cwd=root, check=True)

    build_file = os.path.join(root, "build.gradle.kts")
    with open(build_file, "w", encoding="utf-8") as f:
        f.write("sourceCompatibility = JavaVersion.VERSION_17\n")

    subprocess.run(["git", "add", "."], cwd=root, check=True)
    subprocess.run(["git", "commit", "-q", "-m", "chore: init"], cwd=root, check=True)
    return subprocess.run(
        ["git", "rev-parse", "HEAD"], cwd=root, check=True, capture_output=True, text=True
    ).stdout.strip()


class ScanTextJdkPatternsTest(unittest.TestCase):
    """Tests unauthorized JDK/toolchain patterns in scan_text."""

    def test_flags_unauthorized_jdk_and_toolchain_additions_in_diff(self) -> None:
        cases = [
            ("sourceCompatibility = JavaVersion.VERSION_18", "unauthorized JavaVersion bump (>17)"),
            ("targetCompatibility = JavaVersion.VERSION_21", "unauthorized JavaVersion bump (>17)"),
            ("targetCompatibility = JavaVersion.VERSION_25", "unauthorized JavaVersion bump (>17)"),
            ("jvmTarget.set(JvmTarget.JVM_18)", "unauthorized JvmTarget bump (>17)"),
            ("jvmTarget.set(JvmTarget.JVM_21)", "unauthorized JvmTarget bump (>17)"),
            ("jvmToolchain(21)", "unauthorized jvmToolchain configuration"),
            ("jvmToolchain { languageVersion.set(JavaLanguageVersion.of(21)) }", "unauthorized jvmToolchain configuration"),
            ('id("org.gradle.toolchains.foojay-resolver-convention")', "unauthorized Foojay toolchain resolver"),
            ("org.gradle.java.home=/opt/jdk-21", "local org.gradle.java.home override"),
            ("java-version: 22", "unauthorized CI java-version bump (>21)"),
            ("java-version: '25'", "unauthorized CI java-version bump (>21)"),
            ('java-version: "27"', "unauthorized CI java-version bump (>21)"),
        ]
        for line, expected_prefix in cases:
            with self.subTest(line=line):
                findings = list(leftovers.scan_text(line, include_diff_only=True))
                self.assertTrue(
                    any(f.startswith(expected_prefix) for f in findings),
                    f"Expected finding starting with {expected_prefix!r} for {line!r}, got {findings!r}",
                )

    def test_allows_standard_java_17_and_ci_java_21(self) -> None:
        safe_lines = [
            "sourceCompatibility = JavaVersion.VERSION_17",
            "targetCompatibility = JavaVersion.VERSION_11",
            "sourceCompatibility = JavaVersion.VERSION_1_8",
            "jvmTarget.set(JvmTarget.JVM_17)",
            "jvmTarget.set(JvmTarget.JVM_11)",
            "java-version: 17",
            "java-version: '21'",
            'java-version: "21"',
        ]
        for line in safe_lines:
            with self.subTest(line=line):
                self.assertEqual(list(leftovers.scan_text(line, include_diff_only=True)), [])

    def test_diff_only_patterns_are_ignored_in_commit_messages_and_pr_metadata(self) -> None:
        pr_body = (
            "Blocks unauthorized JavaVersion.VERSION_21, JvmTarget.JVM_21, "
            "jvmToolchain(21), foojay-resolver, org.gradle.java.home, and java-version: 25."
        )
        self.assertEqual(list(leftovers.scan_text(pr_body, include_diff_only=False)), [])

    def test_ignore_marker_opts_out_diff_only_patterns(self) -> None:
        line = "sourceCompatibility = JavaVersion.VERSION_21 // agent-leftovers: ignore"
        self.assertEqual(list(leftovers.scan_text(line, include_diff_only=True)), [])


class FilePatternsTest(unittest.TestCase):
    """Tests added-file path checks including gradle-daemon-jvm.properties."""

    def test_flags_gradle_daemon_jvm_properties_and_existing_leftovers(self) -> None:
        flagged = [
            "gradle/gradle-daemon-jvm.properties",
            "gradle-daemon-jvm.properties",
            "subproject/gradle/gradle-daemon-jvm.properties",
            ".claude/settings.local.json",
            "__pycache__/foo.cpython-312.pyc",
        ]
        for path in flagged:
            with self.subTest(path=path):
                self.assertTrue(
                    any(p.search(path) for _, p in leftovers.FILE_PATTERNS),
                    f"Expected {path!r} to match FILE_PATTERNS",
                )

    def test_allows_standard_gradle_properties(self) -> None:
        allowed = [
            "gradle.properties",
            "gradle/wrapper/gradle-wrapper.properties",
            "gradle/libs.versions.toml",
        ]
        for path in allowed:
            with self.subTest(path=path):
                self.assertFalse(any(p.search(path) for _, p in leftovers.FILE_PATTERNS))


class MainEndToEndTest(unittest.TestCase):
    """End-to-end tests running main() against a temporary git repository."""

    def _run_main(self, repo: str, base_sha: str, pr_title: str = "", pr_body: str = "") -> tuple[int, str]:
        env = {
            "BASE_SHA": base_sha,
            "HEAD_SHA": "HEAD",
            "PR_TITLE": pr_title,
            "PR_BODY": pr_body,
        }
        buf = io.StringIO()
        prev_cwd = os.getcwd()
        try:
            os.chdir(repo)
            with mock.patch.dict(os.environ, env, clear=False), contextlib.redirect_stdout(buf):
                rc = leftovers.main()
        finally:
            os.chdir(prev_cwd)
        return rc, buf.getvalue()

    def test_fails_when_diff_adds_foojay_and_daemon_jvm_properties(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base_sha = _init_temp_git_repo(tmp)

            settings_path = os.path.join(tmp, "settings.gradle.kts")
            with open(settings_path, "w", encoding="utf-8") as f:
                f.write('plugins { id("org.gradle.toolchains.foojay-resolver-convention") }\n')

            daemon_props = os.path.join(tmp, "gradle/gradle-daemon-jvm.properties")
            os.makedirs(os.path.dirname(daemon_props), exist_ok=True)
            with open(daemon_props, "w", encoding="utf-8") as f:
                f.write("toolchainVersion=21\n")

            subprocess.run(["git", "add", "."], cwd=tmp, check=True)
            subprocess.run(["git", "commit", "-q", "-m", "chore: add toolchain"], cwd=tmp, check=True)

            rc, out = self._run_main(tmp, base_sha)
            self.assertEqual(rc, 1)
            self.assertIn("unauthorized Foojay toolchain resolver", out)
            self.assertIn("Gradle daemon JVM properties", out)

    def test_passes_when_pr_metadata_mentions_blocked_terms_but_diff_is_clean(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base_sha = _init_temp_git_repo(tmp)

            with open(os.path.join(tmp, "build.gradle.kts"), "a", encoding="utf-8") as f:
                f.write("targetCompatibility = JavaVersion.VERSION_17\n")

            subprocess.run(["git", "add", "."], cwd=tmp, check=True)
            subprocess.run(
                ["git", "commit", "-q", "-m", "ci: block foojay-resolver and JavaVersion.VERSION_21"],
                cwd=tmp,
                check=True,
            )

            rc, out = self._run_main(
                tmp,
                base_sha,
                pr_title="ci: block foojay-resolver and jvmToolchain(21)",
                pr_body="Prevents bumping JavaVersion.VERSION_21 or java-version: 25.",
            )
            self.assertEqual(rc, 0, out)
            self.assertIn("No agent leftovers found.", out)


if __name__ == "__main__":
    unittest.main()
