#!/usr/bin/env python3

import json
import os
import re
import subprocess
import sys
import time

START = "<!-- compound-engineering-badge:start -->"
END = "<!-- compound-engineering-badge:end -->"

BADGE = (
    "![Built with Compound Engineering]"
    "(https://img.shields.io/badge/"
    "Built_with-Compound_Engineering-5B21B6)"
)

BADGE_BLOCK = f"{START}\n{BADGE}\n{END}"

CR_MARKER = re.compile(
    r"^<!-- This is an auto-generated comment: "
    r"release notes by coderabbit\.ai -->"
)

CR_HEADING = re.compile(
    r"^#{1,6}\s+.*coderabbit",
    re.IGNORECASE,
)

REPO_PATTERN = re.compile(
    r"^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$"
)

SHA_PATTERN = re.compile(r"^[0-9a-f]{40}$")

MAX_ATTEMPTS = 3
RETRY_DELAY = 2

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def error(message: str) -> None:
    print(f"🔴 {message}", file=sys.stderr, flush=True)

def required_env(name: str) -> str:
    value = os.environ.get(name, "").strip()

    if not value:
        raise ValueError(f"필수 환경변수 누락: {name}")

    return value

def fetch_pr(repo: str, number: int) -> dict:
    output = subprocess.check_output(
        [
            "gh",
            "api",
            f"repos/{repo}/pulls/{number}",
        ],
        text=True,
        encoding="utf-8",
    )

    return json.loads(output)

def strip_badges(body: str) -> str:
    lines = body.splitlines(keepends=True)

    result = []
    inside = False
    skip_blank = False

    for line in lines:
        content = line.rstrip("\r\n")

        if content == START:
            if inside:
                raise ValueError("중첩된 Badge 시작 Marker")

            inside = True
            continue

        if content == END:
            if not inside:
                raise ValueError("시작 Marker 없는 Badge 종료 Marker")

            inside = False
            skip_blank = True
            continue

        if inside:
            continue

        if skip_blank:
            skip_blank = False

            if not content:
                continue

        result.append(line)

    if inside:
        raise ValueError("Badge 종료 Marker 누락")

    return "".join(result)

def find_anchor(lines: list[str]) -> int | None:
    first_heading = None
    previous_heading = None

    for index, line in enumerate(lines):
        content = line.rstrip("\r\n")

        if CR_MARKER.match(content):
            if previous_heading is not None:
                return previous_heading

            return index

        if CR_HEADING.match(content):
            if first_heading is None:
                first_heading = index

            previous_heading = index
            continue

        if content.strip():
            previous_heading = None

    return first_heading

def insert_badge(body: str) -> str:
    if not body:
        return BADGE_BLOCK

    newline = "\r\n" if "\r\n" in body else "\n"

    block = BADGE_BLOCK.replace("\n", newline)

    lines = body.splitlines(keepends=True)

    anchor = find_anchor(lines)

    if anchor is None:
        separator = newline * 2

        if body.endswith(newline * 2):
            separator = ""

        elif body.endswith(newline):
            separator = newline

        return body + separator + block

    lines.insert(
        anchor,
        block + newline * 2,
        )

    return "".join(lines)

def update_body(repo: str, number: int, body: str) -> None:
    subprocess.run(
        [
            "gh",
            "api",
            "--method",
            "PATCH",
            f"repos/{repo}/pulls/{number}",
            "--input",
            "-",
        ],
        input=json.dumps(
            {"body": body},
            ensure_ascii=False,
        ),
        text=True,
        encoding="utf-8",
        stdout=subprocess.DEVNULL,
        check=True,
    )

def apply_badge(
    repo: str,
    number: int,
    head: str,
    base: str,
    result: str,
) -> None:
    for attempt in range(1, MAX_ATTEMPTS + 1):
        print(f"배지 갱신 시도: {attempt}/{MAX_ATTEMPTS}")
        current = fetch_pr(repo, number)

        if current["state"] != "open":
            warn("종료된 PR — 배지 갱신 생략")
            return

        if current["head"]["sha"] != head:
            warn("PR HEAD 변경 감지 — 배지 갱신 생략")
            return

        if current["base"]["sha"] != base:
            warn("PR BASE 변경 감지 — 배지 갱신 생략")
            return

        body = current.get("body") or ""

        stripped = strip_badges(body)

        updated = (
            insert_badge(stripped)
            if result == "pass"
            else stripped
        )

        if updated == body:
            print("이미 최신 배지 상태입니다.")
            return

        latest = fetch_pr(repo, number)

        if (
            latest["state"] != "open"
            or latest["head"]["sha"] != head
            or latest["base"]["sha"] != base
        ):
            warn("PR 상태 변경 감지 — 배지 갱신 생략")
            return

        if (latest.get("body") or "") != body:
            warn("PR 본문 변경 감지")

            if attempt < MAX_ATTEMPTS:
                print(f"{RETRY_DELAY}초 후 재시도")
                time.sleep(RETRY_DELAY)

            continue

        update_body(repo, number, updated)

        if result == "pass":
            print("✅ Compound Engineering 배지 적용 완료")
        else:
            print("✅ Compound Engineering 배지 제거 완료")
        return

    raise RuntimeError(
        "PR 본문이 반복적으로 변경되어 배지 갱신을 중단합니다."
    )

def main() -> int:
    try:
        required_env("GH_TOKEN")

        repo = required_env("REPO")
        number = required_env("PR_NUMBER")
        head = required_env("HEAD_SHA")
        base = required_env("BASE_SHA")
        result = required_env("RESULT")

        if not REPO_PATTERN.fullmatch(repo):
            raise ValueError("유효하지 않은 저장소 이름입니다.")

        if not re.fullmatch(r"[1-9][0-9]*", number):
            raise ValueError("유효하지 않은 PR 번호입니다.")

        if not SHA_PATTERN.fullmatch(head):
            raise ValueError("유효하지 않은 HEAD SHA입니다.")

        if not SHA_PATTERN.fullmatch(base):
            raise ValueError("유효하지 않은 BASE SHA입니다.")

        if result not in {"pass", "fail", "not-applicable"}:
            raise ValueError(f"유효하지 않은 검증 결과: {result}")

        print(f"PR: #{number}")
        print(f"검증 결과: {result}")

        apply_badge(
            repo,
            int(number),
            head,
            base,
            result,
        )

    except (
            OSError,
            ValueError,
            KeyError,
            TypeError,
            RuntimeError,
            subprocess.SubprocessError,
    ) as exc:
        error(f"Compound Engineering 배지 갱신 실패: {exc}")
        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
