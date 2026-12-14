#!/usr/bin/env python3
"""Обновляет в README таблицу скачивания последнего релиза."""

from __future__ import annotations

import pathlib
import sys

START = "<!-- latest-release:start -->"
END = "<!-- latest-release:end -->"


def main() -> int:
    if len(sys.argv) != 4:
        print("usage: update-readme.py VERSION TAG REPOSITORY", file=sys.stderr)
        return 2

    version, tag, repo = sys.argv[1:4]
    path = pathlib.Path("README.md")
    text = path.read_text(encoding="utf-8")
    start = text.find(START)
    end = text.find(END)
    if start < 0 or end < 0 or end < start:
        print(f"{path}: не найдены маркеры {START} / {END}", file=sys.stderr)
        return 1

    release_url = f"https://github.com/{repo}/releases/tag/{tag}"
    assets = [
        ("Универсальная", "любое устройство", "universal"),
        ("ARM64", "большинство современных телефонов", "arm64-v8a"),
        ("ARMv7", "старые 32-битные телефоны", "armeabi-v7a"),
        ("x86_64", "эмуляторы и планшеты x86_64", "x86_64"),
        ("x86", "старые эмуляторы x86", "x86"),
    ]

    lines = [
        f"**Последняя версия: [{version}]({release_url})**",
        "",
        "| Сборка | Для чего | APK |",
        "|---|---|---|",
    ]
    for title, purpose, arch in assets:
        file_name = f"CardLoyal-{version}-{arch}.apk"
        url = f"https://github.com/{repo}/releases/download/{tag}/{file_name}"
        lines.append(f"| {title} | {purpose} | [{file_name}]({url}) |")
    lines += [
        "",
        f"[Все файлы релиза, включая SHA256SUMS.txt]({release_url})",
    ]

    replacement = START + "\n" + "\n".join(lines) + "\n" + END
    path.write_text(
        text[:start] + replacement + text[end + len(END):],
        encoding="utf-8",
        newline="\n",
    )
    print(f"{path}: обновлена таблица для {tag}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())