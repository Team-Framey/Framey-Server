#!/usr/bin/env python3

import argparse
import hashlib
import json
import os
import re
import stat
import subprocess
import sys
from pathlib import Path, PurePosixPath

SHA_PATTERN = re.compile(r"^[0-9a-f]{40}$")
HASH_PATTERN = re.compile(r"^[0-9a-f]{64}$")

ALLOWED_PATH = re.compile(
    r"^(?:"
    r"docs/claude-review-docs/plans/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\.md"
    r"|docs/claude-review-docs/solutions/"
    r"(?:architecture|domain|api|persistence|event|test|infrastructure|security)"
    r"/[A-Za-z0-9_-]+\.md"
    r"|CLAUDE\.md"
    r"|\.claude/skills/[A-Za-z0-9_-]+/SKILL\.md"
    r"|\.claude/commands/[A-Za-z0-9_-]+\.md"
    r")$"
)

MAX_FILES = 100
MAX_FILE_SIZE = 1024 * 1024
MAX_TOTAL_SIZE = 10 * 1024 * 1024
MAX_SUMMARY_SIZE = 6000

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def error(message: str) -> None:
    print(f"🔴 {message}", file=sys.stderr, flush=True)

def git(root: Path, *arguments: str) -> bytes:
    return subprocess.check_output(
        ["git", "-C", str(root), *arguments]
    )

def git_text(root: Path, *arguments: str) -> str:
    return git(root, *arguments).decode("utf-8").strip()

def validate_head(root: Path, head: str) -> None:
    if not SHA_PATTERN.fullmatch(head):
        raise ValueError("유효하지 않은 HEAD SHA")

    actual = git_text(root, "rev-parse", "HEAD")

    if actual != head:
        raise ValueError(
            f"HEAD SHA 불일치: {head} != {actual}"
        )

    print(f"HEAD SHA 확인: {actual}")

def validate_path(path: str) -> None:
    if not isinstance(path, str) or not path:
        raise ValueError("빈 파일 경로")

    if any(ord(character) < 32 for character in path):
        raise ValueError(f"제어 문자가 포함된 경로: {path!r}")

    parsed = PurePosixPath(path)

    if parsed.is_absolute():
        raise ValueError(f"절대 경로 금지: {path}")

    if ".." in parsed.parts:
        raise ValueError(f"상위 디렉터리 접근 금지: {path}")

    if parsed.as_posix() != path:
        raise ValueError(f"정규화되지 않은 경로: {path}")

    if not ALLOWED_PATH.fullmatch(path):
        raise ValueError(f"허용되지 않은 파일 경로: {path}")

def safe_path(root: Path, relative: str) -> Path:
    current = root

    for part in PurePosixPath(relative).parts:
        current = current / part

        if current.is_symlink():
            raise ValueError(
                f"심볼릭 링크 경로 금지: {current}"
            )

        if current.exists() and current != root / relative:
            if not current.is_dir():
                raise ValueError(
                    f"유효하지 않은 상위 디렉터리: {current}"
                )

    if not current.resolve().is_relative_to(root.resolve()):
        raise ValueError(
            f"작업 디렉터리 외부 접근 금지: {relative}"
        )

    return current

def read_regular_file(path: Path, limit: int) -> bytes:
    metadata = path.lstat()

    if not stat.S_ISREG(metadata.st_mode):
        raise ValueError(f"일반 파일이 아닙니다: {path}")

    if metadata.st_size > limit:
        raise ValueError(f"파일 크기 제한 초과: {path}")

    with path.open("rb") as source:
        content = source.read(limit + 1)

    if len(content) > limit:
        raise ValueError(f"파일 크기 제한 초과: {path}")

    return content

def validate_content(path: str, content: bytes) -> None:
    try:
        text = content.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise ValueError(
            f"UTF-8 Markdown 파일이 아닙니다: {path}"
        ) from exc

    if not text.strip():
        raise ValueError(f"빈 Markdown 파일: {path}")

    if "\0" in text:
        raise ValueError(f"NULL 문자가 포함된 파일: {path}")

def digest(content: bytes) -> str:
    return hashlib.sha256(content).hexdigest()

def parse_paths(output: bytes) -> set[str]:
    return {
        os.fsdecode(path)
        for path in output.split(b"\0")
        if path
    }

def changed_paths(root: Path, head: str) -> set[str]:
    tracked = parse_paths(
        git(
            root,
            "diff",
            "--no-renames",
            "--name-only",
            "-z",
            head,
            "--",
        )
    )

    staged = parse_paths(
        git(
            root,
            "diff",
            "--cached",
            "--no-renames",
            "--name-only",
            "-z",
            head,
            "--",
        )
    )

    untracked = parse_paths(
        git(
            root,
            "ls-files",
            "--others",
            "--exclude-standard",
            "-z",
        )
    )

    return tracked | staged | untracked

def validate_limits(files: list[dict]) -> None:
    if len(files) > MAX_FILES:
        raise ValueError("최대 변경 파일 개수 초과")

    total_size = sum(file["size"] for file in files)

    if total_size > MAX_TOTAL_SIZE:
        raise ValueError("전체 아티팩트 크기 제한 초과")

def collect(root: Path, head: str, artifact: Path) -> None:
    print("Claude 생성 파일 검증", flush=True)

    validate_head(root, head)

    paths = changed_paths(root, head)

    if len(paths) > MAX_FILES:
        raise ValueError("최대 변경 파일 개수 초과")

    files = []
    contents = {}

    for path in sorted(paths):
        validate_path(path)

        source = safe_path(root, path)

        if not source.exists():
            raise ValueError(f"기존 파일 삭제 금지: {path}")

        content = read_regular_file(source, MAX_FILE_SIZE)

        validate_content(path, content)

        files.append(
            {
                "path": path,
                "size": len(content),
                "sha256": digest(content),
            }
        )

        contents[path] = content

        print(f"수집 대상: {path}")

    validate_limits(files)

    artifact.mkdir(parents=True, exist_ok=False)

    files_dir = artifact / "files"
    files_dir.mkdir()

    for path, content in contents.items():
        destination = safe_path(files_dir, path)

        destination.parent.mkdir(
            parents=True,
            exist_ok=True,
        )

        destination.write_bytes(content)

    manifest = {
        "version": 1,
        "head": head,
        "files": files,
    }

    (artifact / "manifest.json").write_text(
        json.dumps(
            manifest,
            ensure_ascii=False,
            indent=2,
        ) + "\n",
        encoding="utf-8",
        )

    summary = safe_path(
        root,
        ".compound-context/summary.md",
    )

    if summary.exists():
        content = read_regular_file(
            summary,
            MAX_FILE_SIZE,
        )

        text = content[:MAX_SUMMARY_SIZE].decode(
            "utf-8",
            errors="ignore",
        )

        (artifact / "summary.md").write_text(
            text,
            encoding="utf-8",
        )

    print(
        f"변경 파일 {len(files)}개 수집 완료",
        flush=True,
    )

def load_manifest(artifact: Path, head: str) -> list[dict]:
    manifest_path = safe_path(
        artifact,
        "manifest.json",
    )

    manifest = json.loads(
        read_regular_file(
            manifest_path,
            MAX_FILE_SIZE,
        ).decode("utf-8")
    )

    if not isinstance(manifest, dict):
        raise ValueError("유효하지 않은 Manifest")

    if manifest.get("version") != 1:
        raise ValueError("지원하지 않는 Manifest 버전")

    if manifest.get("head") != head:
        raise ValueError("Manifest HEAD SHA 불일치")

    files = manifest.get("files")

    if not isinstance(files, list):
        raise ValueError("유효하지 않은 파일 목록")

    if len(files) > MAX_FILES:
        raise ValueError("최대 변경 파일 개수 초과")

    seen = set()

    for file in files:
        if not isinstance(file, dict):
            raise ValueError("유효하지 않은 파일 정보")

        path = file.get("path")
        size = file.get("size")
        checksum = file.get("sha256")

        validate_path(path)

        if path in seen:
            raise ValueError(f"중복 파일 경로: {path}")

        seen.add(path)

        if type(size) is not int:
            raise ValueError(f"유효하지 않은 파일 크기: {path}")

        if size <= 0 or size > MAX_FILE_SIZE:
            raise ValueError(f"파일 크기 제한 위반: {path}")

        if not isinstance(checksum, str):
            raise ValueError(f"유효하지 않은 SHA-256: {path}")

        if not HASH_PATTERN.fullmatch(checksum):
            raise ValueError(f"유효하지 않은 SHA-256: {path}")

    validate_limits(files)

    return files

def validate_clean_checkout(root: Path) -> None:
    status = git(
        root,
        "status",
        "--porcelain",
        "-z",
        "--untracked-files=all",
    )

    if status:
        raise ValueError(
            "Publish 작업 디렉터리에 기존 변경 사항이 있습니다."
        )

def apply(root: Path, head: str, artifact: Path) -> None:
    print("Compound 아티팩트 검증", flush=True)

    validate_head(root, head)
    validate_clean_checkout(root)

    files = load_manifest(artifact, head)

    files_dir = safe_path(artifact, "files")

    contents = {}
    destinations = {}

    for file in files:
        path = file["path"]

        source = safe_path(files_dir, path)
        destination = safe_path(root, path)

        content = read_regular_file(
            source,
            MAX_FILE_SIZE,
        )

        if len(content) != file["size"]:
            raise ValueError(f"파일 크기 불일치: {path}")

        if digest(content) != file["sha256"]:
            raise ValueError(f"파일 SHA-256 불일치: {path}")

        validate_content(path, content)

        if destination.exists():
            if not destination.is_file():
                raise ValueError(
                    f"일반 파일이 아닌 반영 대상: {path}"
                )

        contents[path] = content
        destinations[path] = destination

    print("✅ 아티팩트 검증 완료", flush=True)
    if not contents:
        warn("반영할 변경 파일이 없습니다.")
        return

    for path, content in contents.items():
        destination = destinations[path]

        destination.parent.mkdir(
            parents=True,
            exist_ok=True,
        )

        destination.write_bytes(content)

        print(f"변경 파일 반영: {path}")

    git(
        root,
        "--literal-pathspecs",
        "add",
        "--",
        *sorted(contents),
    )

    staged = parse_paths(
        git(
            root,
            "diff",
            "--cached",
            "--name-only",
            "-z",
            "--",
        )
    )

    if not staged.issubset(contents):
        raise ValueError(
            "허용되지 않은 파일이 staging 영역에 존재합니다."
        )

    print(
        f"변경 파일 {len(staged)}개 반영 완료",
        flush=True,
    )

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Collect and apply Compound artifacts."
    )

    parser.add_argument(
        "command",
        choices=["collect", "apply"],
    )

    parser.add_argument(
        "--root",
        type=Path,
        required=True,
    )

    parser.add_argument(
        "--head",
        required=True,
    )

    parser.add_argument(
        "--artifact",
        type=Path,
        required=True,
    )

    args = parser.parse_args()

    try:
        root = args.root.resolve()
        artifact = args.artifact.absolute()

        if artifact.is_symlink():
            raise ValueError("아티팩트 심볼릭 링크 금지")

        if args.command == "collect":
            collect(
                root,
                args.head,
                artifact,
            )

        else:
            apply(
                root,
                args.head,
                artifact,
            )

    except (
            OSError,
            ValueError,
            KeyError,
            TypeError,
            subprocess.SubprocessError,
    ) as exc:
        error(f"Compound 아티팩트 처리 실패: {exc}")
        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
