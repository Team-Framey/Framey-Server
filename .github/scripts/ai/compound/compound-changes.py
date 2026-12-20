#!/usr/bin/env python3

import argparse
import os
import re
import subprocess
import sys

DOCUMENT_AREAS = (
    "docs/",
    "claude-review-docs/",
    "guide-docs/",
    ".claude/",
)

SHA_PATTERN = re.compile(r"[0-9a-f]{40}")

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def success(message: str) -> None:
    print(f"{message}", file=sys.stderr, flush=True)

def git_output(*command: str) -> str:
    return subprocess.check_output(
        ["git", *command],
        text=True,
        encoding="utf-8",
    ).strip()

def validate_sha(base: str, head: str) -> None:
    if not SHA_PATTERN.fullmatch(base):
        raise ValueError("유효하지 않은 BASE SHA")

    if not SHA_PATTERN.fullmatch(head):
        raise ValueError("유효하지 않은 HEAD SHA")

def validate_checkout(head: str) -> None:
    actual = git_output("rev-parse", "HEAD")

    if actual != head:
        raise ValueError(
            f"PR HEAD SHA 불일치: expected={head}, actual={actual}"
        )

    success(f"Checkout 검증 완료: {actual}")

def is_document_area(path: str) -> bool:
    return path.startswith(DOCUMENT_AREAS)

def validate_path(path: str) -> None:
    if not path:
        raise ValueError("빈 파일 경로는 허용하지 않습니다.")

    if any(ord(char) < 32 or ord(char) == 127 for char in path):
        raise ValueError(f"제어문자가 포함된 파일 경로: {path!r}")

def load_diff_entries(base: str, head: str) -> list[str]:
    ancestor = git_output("merge-base", base, head)

    print(f"Merge Base: {ancestor}", file=sys.stderr, flush=True)

    result = subprocess.check_output(
        [
            "git",
            "diff",
            "--no-ext-diff",
            "--name-status",
            "-z",
            "--find-renames",
            ancestor,
            head,
            "--",
        ]
    )

    if not result:
        return []

    if not result.endswith(b"\0"):
        raise ValueError("유효하지 않은 Git diff 출력")

    return [
        os.fsdecode(entry)
        for entry in result[:-1].split(b"\0")
    ]

def changed_paths(base: str, head: str) -> list[str]:
    entries = load_diff_entries(base, head)

    paths: set[str] = set()
    index = 0

    while index < len(entries):
        if index + 1 >= len(entries):
            raise ValueError("불완전한 Git diff 항목")

        status = entries[index]
        path = entries[index + 1]

        index += 2

        validate_path(path)

        if status.startswith(("R", "C")):
            if index >= len(entries):
                raise ValueError("이동 또는 복사 대상 경로 누락")

            destination = entries[index]
            index += 1

            validate_path(destination)

            if status == "R100" and is_document_area(path):
                print(f"문서 위치 이동 제외: {path} -> {destination}", file=sys.stderr, flush=True)
                continue

            if status == "R100":
                print(f"문서 영역 외부에서 이동: {path} -> {destination}", file=sys.stderr, flush=True)

            path = destination

        elif status == "D":
            continue

        elif status == "T":
            warn(f"파일 유형 변경 제외: {path}")
            continue

        elif status not in ("A", "M"):
            raise ValueError(
                f"지원하지 않는 Git 변경 상태: {status}"
            )

        paths.add(path)

    return sorted(paths)

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Collect changed Compound document paths.",
    )

    parser.add_argument("--base", required=True)
    parser.add_argument("--head", required=True)

    args = parser.parse_args()

    try:
        validate_sha(args.base, args.head)
        validate_checkout(args.head)

        print("Compound 변경 파일 수집 중...", file=sys.stderr, flush=True)

        paths = changed_paths(
            args.base,
            args.head,
        )

        for path in paths:
            print(path)

        success(f"변경 파일 수집 완료: {len(paths)}개")

    except (
            OSError,
            ValueError,
            subprocess.SubprocessError,
    ) as exc:
        print(
            f"Compound 변경 파일 수집 실패: {exc}",
            file=sys.stderr,
            flush=True,
        )

        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
