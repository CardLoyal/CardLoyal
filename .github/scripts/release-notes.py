#!/usr/bin/env python3
"""Группирует коммиты релиза по разделам и ссылается на них."""

from __future__ import annotations

import os
import re
import subprocess
import sys

PREFIX = re.compile(r"^(?P<type>[A-Za-z]+)(?:\([^)]*\))?!?:\s*(?P<subject>.+)$")
STRIP_TYPE = re.compile(
    r"^(?:feat|feature|fix|bugfix|hotfix)(?:\([^)]*\))?!?:\s*",
    re.IGNORECASE,
)
FEATURES = {"feat", "feature"}
FIXES = {"fix", "bugfix", "hotfix"}
# Не показываем в описании релиза служебные изменения.
SKIPPED = {"ci", "chore", "docs", "test", "style", "build", "release", "bump"}

SECTIONS = [
    ("feat", "### Новые возможности"),
    ("fix", "### Исправления"),
    ("other", "### Прочее"),
]


def touches_app_sources(files: list[str]) -> bool:
    """Коммит меняет исходники или ресурсы приложения (не CI/доки)."""
    return any(path.startswith("app/src/") for path in files)


def classify(message: str, files: list[str]) -> str:
    match = PREFIX.match(message)
    if not match:
        return "other"
    kind = match.group("type").lower()
    if kind in FEATURES:
        # feat/fix — только для кода приложения; если коммит затронул лишь
        # workflow/скрипты/документацию, значит префикс поставлен неверно,
        # и в заметках релиза ему места нет.
        if files and not touches_app_sources(files):
            return "skip"
        return "feat"
    if kind in FIXES:
        if files and not touches_app_sources(files):
            return "skip"
        return "fix"
    if kind in SKIPPED:
        return "skip"
    return "other"


def read_commits(range_spec: str) -> list[tuple[str, str, list[str]]]:
    result = subprocess.run(
        [
            "git",
            "log",
            "--no-merges",
            "--name-only",
            "--pretty=format:%x1e%H%x09%s",
            range_spec,
        ],
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    commits: list[tuple[str, str, list[str]]] = []
    for chunk in result.stdout.split("\x1e"):
        lines = chunk.strip("\n").splitlines()
        if not lines or "\t" not in lines[0]:
            continue
        commit_hash, message = lines[0].split("\t", 1)
        files = [line.strip() for line in lines[1:] if line.strip()]
        if commit_hash.strip() and message.strip():
            commits.append((commit_hash.strip(), message.strip(), files))
    return commits


def format_entry(commit_hash: str, message: str, repo: str, strip_type: bool) -> str:
    subject = STRIP_TYPE.sub("", message) if strip_type else message
    if not subject:
        subject = message
    short_hash = commit_hash[:7]
    if repo:
        link = f"https://github.com/{repo}/commit/{commit_hash}"
        return f"- {subject} ([{short_hash}]({link}))"
    return f"- {subject} ({short_hash})"


def main() -> int:
    if len(sys.argv) not in (2, 3):
        print("usage: release-notes.py <git-range> [owner/repo]", file=sys.stderr)
        return 2

    repo = sys.argv[2] if len(sys.argv) == 3 else os.environ.get("GITHUB_REPOSITORY", "")
    groups: dict[str, list[tuple[str, str]]] = {
        "feat": [],
        "fix": [],
        "other": [],
    }
    for commit_hash, message, files in read_commits(sys.argv[1]):
        group = classify(message, files)
        if group != "skip":
            groups[group].append((commit_hash, message))

    lines: list[str] = []
    for key, title in SECTIONS:
        if not groups[key]:
            continue
        lines.append(title)
        lines.append("")
        strip_type = key in ("feat", "fix")
        lines.extend(
            format_entry(commit_hash, message, repo, strip_type)
            for commit_hash, message in groups[key]
        )
        lines.append("")

    if not lines:
        lines.append("Изменения, относящиеся к приложению, отсутствуют.")

    sys.stdout.write("\n".join(lines).rstrip() + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())