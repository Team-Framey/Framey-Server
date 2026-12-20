#!/usr/bin/env python3

import argparse
import json
import re
import subprocess
import sys

from pathlib import Path, PurePosixPath

WINDOW = 2

MAX_TITLE_LENGTH = 60
MAX_DEDUP_KEY_LENGTH = 200
MAX_BODY_LENGTH = 50_000
MAX_ISSUES = 100
MAX_FILE_BYTES = 2_000_000
MAX_JSON_BYTES = 10_000_000

SHA_PATTERN = re.compile(r"^[0-9a-f]{40}$")
DEDUP_PATTERN = re.compile(r"^[a-zA-Z0-9_./:-]+$")

SEVERITIES = {
    "critical",
    "major",
    "minor",
}

CATEGORIES = {
    "architecture",
    "domain",
    "api",
    "persistence",
    "event",
    "test",
    "security",
    "infrastructure",
}

CATEGORY_ALIASES = {
    "infra": "infrastructure",
}

RESERVED_MARKERS = (
    "<!-- claude-dedup:",
    "<!-- claude-occurrence:",
)

def info(message: str) -> None:
    print(f"[INFO] {message}", flush=True)

def reject_duplicate_keys(pairs: list[tuple]) -> dict:
    document = {}

    for key, value in pairs:
        if key in document:
            raise ValueError(f"Duplicate JSON key: {key}")

        document[key] = value

    return document

def normalize(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()

def valid_path(path) -> bool:
    if not isinstance(path, str) or not path:
        return False

    if any(ord(char) < 32 for char in path):
        return False

    if "`" in path:
        return False

    parsed = PurePosixPath(path)

    return (
        not parsed.is_absolute()
        and ".." not in parsed.parts
        and parsed.as_posix() == path
        and path != "."
    )

def git(*args: str) -> bytes:
    return subprocess.check_output(
        ["git", "--literal-pathspecs", *args],
        stderr=subprocess.PIPE,
    )

def validate_ref(ref: str) -> None:
    if not SHA_PATTERN.fullmatch(ref):
        raise ValueError("Invalid analysis SHA")

    git("cat-file", "-e", f"{ref}^{{commit}}")

def read_file(ref: str, path: str) -> str | None:
    if not valid_path(path):
        return None

    raw = git("ls-tree", "-z", ref, "--", path)

    entries = [
        entry for entry in raw.split(b"\0")
        if entry
    ]

    if len(entries) != 1:
        return None

    metadata, actual_path = entries[0].split(b"\t", 1)
    mode, kind, object_id = metadata.split()

    if actual_path.decode("utf-8") != path:
        return None

    if mode not in (b"100644", b"100755") or kind != b"blob":
        return None

    object_id = object_id.decode("ascii")

    size = int(git("cat-file", "-s", object_id))

    if size > MAX_FILE_BYTES:
        return None

    content = git("cat-file", "blob", object_id)

    if b"\0" in content:
        return None

    try:
        return content.decode("utf-8")

    except UnicodeDecodeError:
        return None

def cached_file(ref: str, path: str, cache: dict) -> str | None:
    if path not in cache:
        cache[path] = read_file(ref, path)

    return cache[path]

def validate_schema(issue: dict, pr: int) -> list[str]:
    reasons = []

    title = issue.get("title")
    severity = issue.get("severity")
    category = issue.get("category")
    dedup_key = issue.get("dedup_key")
    files = issue.get("files")
    body = issue.get("body")
    issue_pr = issue.get("pr")

    if (
        not isinstance(title, str)
        or not title.strip()
        or len(title) > MAX_TITLE_LENGTH
        or any(ord(char) < 32 for char in title)
        or title.strip().upper().startswith("[CLAUDE-REVIEW]")
    ):
        reasons.append("Invalid title")

    if not isinstance(severity, str) or severity not in SEVERITIES:
        reasons.append("Invalid severity")

    if isinstance(category, str):
        category = CATEGORY_ALIASES.get(category, category)
        issue["category"] = category

    if not isinstance(category, str) or category not in CATEGORIES:
        reasons.append("Invalid category")

    if (
        not isinstance(dedup_key, str)
        or len(dedup_key) > MAX_DEDUP_KEY_LENGTH
        or not DEDUP_PATTERN.fullmatch(dedup_key)
    ):
        reasons.append("Invalid dedup_key")

    if (
        not isinstance(files, list)
        or not files
        or not all(valid_path(path) for path in files)
    ):
        reasons.append("Invalid files")
    elif len(files) != len(set(files)):
        reasons.append("Duplicate file paths")

    if (
        not isinstance(body, str)
        or not body.strip()
        or len(body) > MAX_BODY_LENGTH
        or "\0" in body
    ):
        reasons.append("Invalid body")
    elif any(marker in body.lower() for marker in RESERVED_MARKERS):
        reasons.append("Reserved marker in body")

    if type(issue_pr) is not int or issue_pr != pr:
        reasons.append("Invalid PR number")

    evidence = issue.get("evidence", [])

    if not isinstance(evidence, list):
        reasons.append("Invalid evidence")
    elif severity in ("critical", "major") and not evidence:
        reasons.append("Evidence is required for critical and major issues")

    return reasons

def check_evidence(
    ref: str,
    evidence: list,
    files: list[str],
    cache: dict,
) -> list[str]:
    reasons = []

    for index, item in enumerate(evidence):
        where = f"evidence[{index}]"

        if not isinstance(item, dict):
            reasons.append(f"{where}: invalid object")
            continue

        path = item.get("path")
        line = item.get("line")
        snippet = item.get("snippet")

        if not valid_path(path):
            reasons.append(f"{where}: invalid path")
            continue

        if path not in files:
            reasons.append(f"{where}: path is not included in files")
            continue

        if type(line) is not int or line < 1:
            reasons.append(f"{where}: invalid line")
            continue

        if not isinstance(snippet, str) or not normalize(snippet):
            reasons.append(f"{where}: invalid snippet")
            continue

        content = cached_file(ref, path, cache)

        if content is None:
            reasons.append(f"{where}: file is missing or invalid")
            continue

        lines = content.split("\n")

        if lines and lines[-1] == "":
            lines.pop()

        if line > len(lines):
            reasons.append(f"{where}: line exceeds file length")
            continue

        start = max(0, line - 1 - WINDOW)
        end = min(len(lines), line + WINDOW)

        window = normalize(" ".join(lines[start:end]))

        if normalize(snippet) not in window:
            reasons.append(f"{where}: snippet does not match source")

    return reasons

def validate(
    issues: list,
    ref: str,
    pr: int,
) -> tuple[list, list]:
    accepted = []
    rejected = []
    cache = {}
    keys = set()

    for index, issue in enumerate(issues):
        reasons = validate_schema(issue, pr)

        if reasons:
            raise ValueError(
                f"Issue[{index}] schema violation: {'; '.join(reasons)}"
            )

        key = issue["dedup_key"]

        if key in keys:
            raise ValueError(f"Duplicate dedup_key: {key}")

        keys.add(key)

    for issue in issues:
        reasons = []

        for path in issue["files"]:
            if cached_file(ref, path, cache) is None:
                reasons.append(f"Missing or invalid file: {path}")

        reasons.extend(
            check_evidence(
                ref,
                issue.get("evidence", []),
                issue["files"],
                cache,
            )
        )

        if reasons:
            rejected.append({
                "dedup_key": issue["dedup_key"],
                "title": issue["title"],
                "reasons": reasons,
            })
        else:
            accepted.append(issue)

    return accepted, rejected

def load_issues(path: Path) -> list:
    if path.is_symlink() or not path.is_file():
        raise ValueError("issues.json must be a regular file")

    if path.stat().st_size > MAX_JSON_BYTES:
        raise ValueError("issues.json exceeds size limit")

    issues = json.loads(
        path.read_text(encoding="utf-8"),
        object_pairs_hook=reject_duplicate_keys,
    )

    if not isinstance(issues, list):
        raise ValueError("issues.json must be an array")

    if len(issues) > MAX_ISSUES:
        raise ValueError("Issue count exceeds limit")

    if any(not isinstance(issue, dict) for issue in issues):
        raise ValueError("Every issue must be an object")

    return issues

def write_json(path: Path, document: list) -> None:
    if path.is_symlink():
        raise ValueError("Symbolic links are not allowed")

    path.write_text(
        json.dumps(document, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
        )

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Validate Claude review issues.",
    )

    parser.add_argument("--issues", required=True, type=Path)
    parser.add_argument("--ref", required=True)
    parser.add_argument("--pr", required=True, type=int)
    parser.add_argument("--rejected", type=Path)
    parser.add_argument("--check-only", action="store_true")

    args = parser.parse_args()

    try:
        if args.pr < 1:
            raise ValueError("PR number must be positive")

        if not args.check_only and args.rejected is None:
            raise ValueError("--rejected is required")

        if args.rejected is not None:
            if args.issues.resolve() == args.rejected.resolve():
                raise ValueError("Output paths must be different")

        validate_ref(args.ref)

        issues = load_issues(args.issues)

        accepted, rejected = validate(
            issues,
            args.ref,
            args.pr,
        )

        if args.check_only:
            if rejected:
                raise ValueError("Issue evidence verification failed")
        else:
            write_json(args.issues, accepted)
            write_json(args.rejected, rejected)

        for item in rejected:
            print(
                f"::warning::근거 검증 실패로 Issue 제외: "
                f"{item['dedup_key']}"
            )

        info(f"Accepted: {len(accepted)}")
        info(f"Rejected: {len(rejected)}")

    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print(
            f"[ERROR] Issue validation failed: {exc}",
            file=sys.stderr,
        )

        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
