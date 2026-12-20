#!/usr/bin/env python3

import argparse
import pathlib
import re
import shutil
import stat
import sys
import time

DAY = 86400
RESULT_FILE = "result"
RUNNING_GRACE = DAY

LOG_ID_PATTERN = re.compile(
    r"[0-9]{8}T[0-9]{6}Z?-[0-9a-f]{12}-[0-9]+"
)

def phase(message: str) -> None:
    print(f"\n========== {message} ==========", flush=True)

def info(message: str) -> None:
    print(f"{message}", flush=True)

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def error(message: str) -> None:
    print(f"🔴 {message}", file=sys.stderr, flush=True)

def classify(path: pathlib.Path) -> str:
    result = path / RESULT_FILE

    try:
        if not stat.S_ISREG(result.lstat().st_mode):
            return "unknown"

        if result.stat().st_size > 128:
            return "unknown"

        value = result.read_text(encoding="utf-8").strip()

    except (OSError, UnicodeError):
        return "unknown"

    return value if value in ("success", "failed") else "unknown"

def remove(path: pathlib.Path, reason: str) -> bool:
    try:
        if path.is_symlink() or not path.is_dir():
            raise ValueError("Invalid deployment log directory")

        shutil.rmtree(path)

    except (OSError, ValueError) as exc:
        warn(f"로그 삭제 실패: {path.name} ({exc})")
        return False

    print(f"Removed deployment log ({reason}): {path.name}")

    return True

def prune_group(
    paths: list[tuple[pathlib.Path, float]],
    max_age_days: int,
    max_count: int,
    now: float,
    label: str,
) -> tuple[int, int]:
    removed = 0
    failed = 0

    ordered = sorted(
        paths,
        key=lambda item: (item[1], item[0].name),
        reverse=True,
    )

    for index, (path, modified_at) in enumerate(ordered):
        age = now - modified_at

        if index >= max_count:
            reason = f"{label}: 최대 {max_count}개 초과"
        elif age > max_age_days * DAY:
            reason = f"{label}: {max_age_days}일 초과"
        else:
            continue

        if remove(path, reason):
            removed += 1
        else:
            failed += 1

    return removed, failed

def validate_root(root: pathlib.Path) -> bool:
    if root.is_symlink():
        raise ValueError(f"Log root must not be a symbolic link: {root}")

    if not root.exists():
        return False

    if not root.is_dir():
        raise ValueError(f"Invalid log root: {root}")

    return True

def prune_logs(
    root: pathlib.Path,
    success_days: int,
    failure_days: int,
    max_success: int,
    max_failure: int,
    protect: set[str],
    now: float,
) -> tuple[int, int]:
    if not validate_root(root):
        info("정리할 배포 로그가 없습니다.")
        return 0, 0

    groups: dict[str, list[tuple[pathlib.Path, float]]] = {
        "success": [],
        "failed": [],
    }

    for path in root.iterdir():
        if path.is_symlink() or not path.is_dir():
            continue

        if not LOG_ID_PATTERN.fullmatch(path.name):
            warn(f"Unknown log directory skipped: {path.name}")
            continue

        if path.name in protect:
            print(f"Protected deployment log: {path.name}")
            continue

        modified_at = path.stat().st_mtime
        kind = classify(path)

        if kind == "unknown":
            if now - modified_at < RUNNING_GRACE:
                info(f"Recent unfinished log protected: {path.name}")
                continue

            kind = "failed"

        groups[kind].append((path, modified_at))

    info(f"Successful deployment logs: {len(groups['success'])}")
    info(f"Failed deployment logs: {len(groups['failed'])}")

    success_removed, success_failed = prune_group(
        groups["success"],
        success_days,
        max_success,
        now,
        "success",
    )

    failure_removed, failure_failed = prune_group(
        groups["failed"],
        failure_days,
        max_failure,
        now,
        "failed",
    )

    return (
        success_removed + failure_removed,
        success_failed + failure_failed,
    )

def prune_legacy(
    root: pathlib.Path,
    days: int,
    now: float,
    protect: set[str],
) -> tuple[int, int]:
    if not validate_root(root):
        return 0, 0

    removed = 0
    failed = 0

    for path in root.glob("framey-deploy.*"):
        if path.is_symlink() or not path.is_dir():
            continue

        if path.name in protect:
            continue

        if now - path.stat().st_mtime <= days * DAY:
            continue

        if remove(path, f"legacy: {days}일 초과"):
            removed += 1
        else:
            failed += 1

    return removed, failed

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Prune DEV deployment logs.",
    )

    parser.add_argument("--root", type=pathlib.Path, required=True)
    parser.add_argument("--success-days", type=int, default=7)
    parser.add_argument("--failure-days", type=int, default=30)
    parser.add_argument("--max-success", type=int, default=20)
    parser.add_argument("--max-failure", type=int, default=50)
    parser.add_argument("--protect", action="append", default=[])
    parser.add_argument("--legacy-root", type=pathlib.Path)
    parser.add_argument("--legacy-days", type=int, default=7)

    args = parser.parse_args()

    for name in (
            "success_days",
            "failure_days",
            "max_success",
            "max_failure",
            "legacy_days",
    ):
        if getattr(args, name) < 1:
            parser.error(f"--{name.replace('_', '-')} must be positive")

    now = time.time()

    protect = {
        pathlib.Path(value).name
        for value in args.protect
        if value
    }

    try:
        phase("Prune Deployment Logs")

        print(f"Success retention: {args.success_days} days")
        print(f"Failure retention: {args.failure_days} days")
        print(f"Maximum success logs: {args.max_success}")
        print(f"Maximum failure logs: {args.max_failure}")

        removed, failed = prune_logs(
            args.root,
            args.success_days,
            args.failure_days,
            args.max_success,
            args.max_failure,
            protect,
            now,
        )

        if args.legacy_root:
            phase("Prune Legacy Deployment Logs")

            legacy_removed, legacy_failed = prune_legacy(
                args.legacy_root,
                args.legacy_days,
                now,
                protect,
            )

            removed += legacy_removed
            failed += legacy_failed

        phase("Deployment Log Cleanup Result")

        print(f"Removed deployment logs: {removed}")

        if failed:
            warn(f"Failed to remove deployment logs: {failed}")
            return 1

        print("✅ 배포 로그 정리가 완료되었습니다.", flush=True)
        return 0

    except (OSError, ValueError) as exc:
        error(f"Deployment log cleanup failed: {exc}")
        return 1

if __name__ == "__main__":
    sys.exit(main())
