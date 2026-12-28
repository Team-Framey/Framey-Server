#!/usr/bin/env python3

import argparse
import fnmatch
import json
import re
import subprocess
import sys

from pathlib import Path

SHA_PATTERN = re.compile(r"^[0-9a-f]{40}$")

DIFF_EXCLUDE_PATTERNS = (
    ".claude/reports/*",
    ".analysis/*",
    "gradle/wrapper/*.jar",
    "*.lock",
    "*-lock.json",
    "*.min.js",
    "*.map",
    "*/build/*",
    "build/*",
    "*.png",
    "*.jpg",
    "*.jpeg",
    "*.gif",
    "*.webp",
    "*.ico",
    "*.svg",
    "*.pdf",
    "*.jar",
    "*.zip",
    "*.gz",
    "*.ttf",
    "*.woff",
    "*.woff2",
)

DOC_ONLY_PATTERNS = (
    "docs/*",
    "*.md",
    ".claude/reports/*",
    "*.png",
    "*.jpg",
    "*.jpeg",
    "*.gif",
    "*.webp",
    "*.svg",
)

REVIEW_REQUIRED_PATTERNS = (
    "CLAUDE.md",
    "COMPOUND_ENGINEERING.md",
    ".claude/skills/*",
    ".claude/commands/*",
    ".github/*",
    ".githooks/*",
    "framey-infrastructure/*",
)

ALWAYS_SECTIONS = (
    "Project Summary",
    "Architecture",
    "Testing",
    "Language Conventions",
)

INFRA_SECTIONS = ("CI/CD",)

INFRA_PATH_RE = re.compile(
    r"^(?:\.github/|framey-infrastructure/|\.githooks/)"
    r"|^(?:\.dockerignore|.*Dockerfile|.*docker-compose.*\.ya?ml)$"
)

SKILL_PATH_HINTS = {
    "api-design": re.compile(
        r"(controller|/dto/|/exception/|framey-web|framey-exception|\.http$)",
        re.I,
    ),
    "domain-design": re.compile(r"/domain/", re.I),
    "persistence": re.compile(
        r"(persistence|repository|db/migration|framey-jpa)",
        re.I,
    ),
    "inter-service-communication": re.compile(
        r"(/event/|messaging|/client/|rabbit|amqp)",
        re.I,
    ),
    "compound-knowledge": re.compile(
        r"(claude-review-docs|COMPOUND_ENGINEERING|\.claude/)",
        re.I,
    ),
}

DEFAULT_MAX_BYTES = 200_000
DEFAULT_MAX_FILE_BYTES = 40_000
DEFAULT_MAX_FILES = 150

TRUNCATED_MARKER = "\n[TRUNCATED: Read the source file directly]\n"

def info(message: str) -> None:
    print(f"[INFO] {message}", file=sys.stderr, flush=True)

def git(*args: str) -> bytes:
    return subprocess.check_output(
        ["git", "--literal-pathspecs", *args],
        stderr=subprocess.PIPE,
    )

def git_text(*args: str) -> str:
    return git(*args).decode("utf-8", errors="replace")

def validate_ref(ref: str) -> None:
    if not SHA_PATTERN.fullmatch(ref):
        raise ValueError("Invalid commit SHA")

    git("cat-file", "-e", f"{ref}^{{commit}}")

def matches(path: str, patterns: tuple[str, ...]) -> bool:
    return any(
        fnmatch.fnmatchcase(path, pattern)
        for pattern in patterns
    )

def write_json(path: Path, document) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)

    path.write_text(
        json.dumps(document, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
        )

def changed_files(base: str, head: str) -> list[dict]:
    validate_ref(base)
    validate_ref(head)

    raw = git(
        "diff",
        "--name-status",
        "--no-renames",
        "-z",
        base,
        head,
    )

    entries = raw.split(b"\0")

    if entries[-1] == b"":
        entries.pop()

    if len(entries) % 2:
        raise ValueError("Invalid Git diff output")

    files = []

    for index in range(0, len(entries), 2):
        status = entries[index].decode("ascii")
        path = entries[index + 1].decode("utf-8")

        files.append({
            "filename": path,
            "status": {
                "A": "added",
                "M": "modified",
                "D": "removed",
                "T": "changed",
            }.get(status, status),
        })

    return files

def load_paths(source: str) -> list[str]:
    files = json.loads(
        Path(source).read_text(encoding="utf-8")
    )

    if not isinstance(files, list):
        raise ValueError("Changed files must be an array")

    paths = []

    for entry in files:
        if not isinstance(entry, dict):
            raise ValueError("Invalid changed file entry")

        path = entry.get("filename")

        if not isinstance(path, str) or not path:
            raise ValueError("Invalid changed file path")

        paths.append(path)

    return paths

def priority(path: str) -> int:
    if "/src/main/" in path:
        return 0

    if INFRA_PATH_RE.match(path):
        return 1

    if path.endswith((".gradle", ".gradle.kts", ".yaml", ".yml", ".sql")):
        return 1

    if "/src/test/" in path:
        return 2

    return 3

def cut_to_lines(text: str, limit: int) -> tuple[str, bool]:
    data = text.encode("utf-8")

    if len(data) <= limit:
        return text, False

    marker = TRUNCATED_MARKER.encode("utf-8")

    if limit <= len(marker):
        return data[:limit].decode("utf-8", errors="ignore"), True

    budget = limit - len(marker)

    cut = data[:budget].decode("utf-8", errors="ignore")

    if "\n" in cut:
        cut = cut[:cut.rfind("\n") + 1]

    return cut + TRUNCATED_MARKER, True

def command_files(args) -> int:
    files = changed_files(args.base, args.head)

    write_json(Path(args.out), files)

    info(f"Changed files: {len(files)}")

    return 0

def command_diff(args) -> int:
    if min(args.max_bytes, args.max_file_bytes, args.max_files) < 1:
        raise ValueError("Diff limits must be positive integers")

    if args.max_file_bytes > args.max_bytes:
        raise ValueError("File limit exceeds total diff limit")

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    paths = [
        entry["filename"]
        for entry in changed_files(args.base, args.head)
    ]

    excluded = []
    candidates = []

    for path in paths:
        if matches(path, DIFF_EXCLUDE_PATTERNS):
            excluded.append({
                "path": path,
                "reason": "excluded-pattern",
            })
        else:
            candidates.append(path)

    candidates.sort(key=lambda path: (priority(path), path))

    included = []
    truncated = []
    omitted = []

    chunks = []
    used = 0

    for path in candidates:
        if len(included) >= args.max_files or used >= args.max_bytes:
            omitted.append(path)
            continue

        text = git_text(
            "diff",
            "--no-ext-diff",
            "--no-textconv",
            "--no-renames",
            "--no-color",
            args.base,
            args.head,
            "--",
            path,
        )

        if not text:
            continue

        budget = min(
            args.max_file_bytes,
            args.max_bytes - used,
            )

        text, was_cut = cut_to_lines(text, budget)

        if was_cut:
            truncated.append(path)

        chunks.append(text)
        included.append(path)

        used += len(text.encode("utf-8"))

    (out / "pr-diff.diff").write_text(
        "".join(chunks),
        encoding="utf-8",
    )

    meta = {
        "baseSha": args.base,
        "headSha": args.head,
        "totalChangedFiles": len(paths),
        "maxBytes": args.max_bytes,
        "maxFileBytes": args.max_file_bytes,
        "maxFiles": args.max_files,
        "diffBytes": used,
        "included": included,
        "excluded": excluded,
        "truncatedFiles": truncated,
        "omittedByLimit": omitted,
        "complete": not truncated and not omitted,
    }

    write_json(out / "diff-meta.json", meta)

    info(
        f"Diff: included={len(included)} "
        f"excluded={len(excluded)} "
        f"truncated={len(truncated)} "
        f"omitted={len(omitted)} "
        f"bytes={used}"
    )

    return 0

def split_sections(markdown: str) -> list[tuple[str, str]]:
    sections = []
    title = ""
    buffer = []
    fence = None

    for line in markdown.splitlines(keepends=True):
        stripped = line.lstrip()

        if stripped.startswith(("```", "~~~")):
            marker = stripped[:3]

            if fence is None:
                fence = marker
            elif fence == marker:
                fence = None

        if fence is None and line.startswith("## "):
            sections.append((title, "".join(buffer)))

            title = line[3:].strip()
            buffer = [line]
        else:
            buffer.append(line)

    sections.append((title, "".join(buffer)))

    return sections

def read_ref(ref: str, path: str) -> str | None:
    raw = git("ls-tree", "-z", ref, "--", path)

    entries = [
        entry for entry in raw.split(b"\0")
        if entry
    ]

    if not entries:
        return None

    if len(entries) != 1:
        raise ValueError(f"Invalid guideline path: {path}")

    metadata, actual_path = entries[0].split(b"\t", 1)
    mode, kind, object_id = metadata.split()

    if actual_path.decode("utf-8") != path:
        raise ValueError(f"Unexpected guideline path: {path}")

    if mode not in (b"100644", b"100755") or kind != b"blob":
        raise ValueError(f"Guideline is not a regular file: {path}")

    return git(
        "cat-file",
        "blob",
        object_id.decode("ascii"),
    ).decode("utf-8")

def command_guidelines(args) -> int:
    validate_ref(args.base)

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    changed = load_paths(args.files)

    infra_changed = any(
        INFRA_PATH_RE.match(path)
        for path in changed
    )

    guidelines_changed = any(
        path == "CLAUDE.md" or path.startswith(".claude/")
        for path in changed
    )

    included = []
    skipped = []
    original_bytes = 0

    def write(relative: str, content: str) -> None:
        target = out / relative

        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")

        included.append({
            "path": relative,
            "bytes": len(content.encode("utf-8")),
        })

    prompt = read_ref(
        args.base,
        ".claude/commands/pr-verify.md",
    )

    if prompt is None or not prompt.strip():
        raise ValueError("Trusted pr-verify.md is missing or empty")

    write("pr-verify.md", prompt)

    claude = read_ref(args.base, "CLAUDE.md")

    if claude is not None:
        original_bytes += len(claude.encode("utf-8"))

        kept = []

        for title, body in split_sections(claude):
            wanted = (
                guidelines_changed
                or title == ""
                or title.startswith(ALWAYS_SECTIONS)
                or (
                    infra_changed
                    and title.startswith(INFRA_SECTIONS)
                )
            )

            if wanted:
                kept.append(body)
            else:
                skipped.append({
                    "path": f"CLAUDE.md#{title}",
                    "reason": "not-relevant",
                    "bytes": len(body.encode("utf-8")),
                })

        write("CLAUDE.md", "".join(kept))

    raw = git(
        "ls-tree",
        "-r",
        "--name-only",
        "-z",
        args.base,
        "--",
        ".claude/skills",
    )

    skill_paths = [
        path.decode("utf-8")
        for path in raw.split(b"\0")
        if path.endswith(b"/SKILL.md")
    ]

    for skill_path in sorted(skill_paths):
        content = read_ref(args.base, skill_path)

        if content is None:
            continue

        original_bytes += len(content.encode("utf-8"))

        relative = Path(skill_path).relative_to(".claude/skills")
        name = relative.parent.name

        hint = SKILL_PATH_HINTS.get(name)

        wanted = (
            guidelines_changed
            or hint is None
            or any(hint.search(path) for path in changed)
        )

        if wanted:
            write(f"skills/{relative.as_posix()}", content)
        else:
            skipped.append({
                "path": skill_path,
                "reason": "no-related-change",
                "bytes": len(content.encode("utf-8")),
            })

    manifest = {
        "guidelineRef": args.base,
        "infraChanged": infra_changed,
        "guidelinesChanged": guidelines_changed,
        "included": included,
        "skipped": skipped,
        "includedBytes": sum(
            item["bytes"]
            for item in included
            if item["path"] != "pr-verify.md"
        ),
        "originalBytes": original_bytes,
    }

    write_json(out / "manifest.json", manifest)

    info(
        f"Guidelines: ref={args.base[:12]} "
        f"included={len(included)} "
        f"skipped={len(skipped)} "
        f"bytes={manifest['includedBytes']}/{original_bytes}"
    )

    return 0

def command_docs_only(args) -> int:
    paths = load_paths(args.files)

    docs_only = bool(paths) and all(
        matches(path, DOC_ONLY_PATTERNS)
        and not matches(path, REVIEW_REQUIRED_PATTERNS)
        for path in paths
    )

    print("true" if docs_only else "false")

    return 0

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Prepare Claude review inputs.",
    )

    sub = parser.add_subparsers(
        dest="command",
        required=True,
    )

    files = sub.add_parser("files")
    files.add_argument("--base", required=True)
    files.add_argument("--head", required=True)
    files.add_argument("--out", required=True)
    files.set_defaults(func=command_files)

    diff = sub.add_parser("diff")
    diff.add_argument("--base", required=True)
    diff.add_argument("--head", required=True)
    diff.add_argument("--out", required=True)
    diff.add_argument("--max-bytes", type=int, default=DEFAULT_MAX_BYTES)
    diff.add_argument("--max-file-bytes", type=int, default=DEFAULT_MAX_FILE_BYTES)
    diff.add_argument("--max-files", type=int, default=DEFAULT_MAX_FILES)
    diff.set_defaults(func=command_diff)

    guidelines = sub.add_parser("guidelines")
    guidelines.add_argument("--base", required=True)
    guidelines.add_argument("--files", required=True)
    guidelines.add_argument("--out", required=True)
    guidelines.set_defaults(func=command_guidelines)

    docs_only = sub.add_parser("docs-only")
    docs_only.add_argument("--files", required=True)
    docs_only.set_defaults(func=command_docs_only)

    args = parser.parse_args()

    try:
        return args.func(args)

    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print(
            f"[ERROR] Analysis preparation failed: {exc}",
            file=sys.stderr,
        )

        return 1

if __name__ == "__main__":
    sys.exit(main())
