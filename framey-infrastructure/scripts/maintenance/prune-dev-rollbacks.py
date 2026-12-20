#!/usr/bin/env python3

import argparse
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys

sys.path.insert(
    0,
    str(pathlib.Path(__file__).resolve().parents[1] / "lib"),
)

from deployment_lock import LOCK_FILENAME, deployment_lock

TAG_PREFIX = "framey-rollback/"
TOMBSTONE_PREFIX = ".pruning-"

DEFAULT_KEEP = 3
MINIMUM_KEEP = 2
LOCK_TIMEOUT = 1200

PENDING_FILENAME = "framey-dev-rollback-pending"

SNAPSHOT_ID = re.compile(
    r"[0-9a-f]{40}-[0-9]{8}T[0-9]{6}-[0-9]+"
)

ROLLBACK_TAG = re.compile(
    r"framey-rollback/"
    r"(?:member-dev|collage-dev|archive-dev|swagger-dev|nginx):"
    r"([0-9a-f]{40}-[0-9]{8}T[0-9]{6}-[0-9]+)"
)

def phase(message: str) -> None:
    print(f"\n========== {message} ==========", flush=True)

def info(message: str) -> None:
    print(f"{message}", flush=True)

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def error(message: str) -> None:
    print(f"🔴 {message}", file=sys.stderr, flush=True)

def docker(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["docker", *args],
        capture_output=True,
        text=True,
        encoding="utf-8",
        check=False,
    )

def snapshot_id_of(path: pathlib.Path) -> str:
    return path.name.removeprefix(TOMBSTONE_PREFIX)

def list_rollback_tags() -> dict[str, list[str]]:
    result = docker(
        "image",
        "ls",
        "--format",
        "{{.Repository}}:{{.Tag}}",
    )

    if result.returncode != 0:
        raise RuntimeError("Failed to list rollback images")

    grouped: dict[str, list[str]] = {}

    for line in result.stdout.splitlines():
        tag = line.strip()

        if not tag.startswith(TAG_PREFIX):
            continue

        match = ROLLBACK_TAG.fullmatch(tag)

        if not match:
            warn(f"Unknown rollback image skipped: {tag}")
            continue

        snapshot_id = match.group(1)

        grouped.setdefault(snapshot_id, []).append(tag)

    return grouped

def manifest_tags(snapshot: pathlib.Path) -> list[str]:
    manifest_path = snapshot / "manifest.json"

    if manifest_path.is_symlink():
        warn(f"Symbolic link manifest skipped: {snapshot.name}")
        return []

    try:
        manifest = json.loads(
            manifest_path.read_text(encoding="utf-8")
        )

        images = manifest.get("images", {})

        tags = []

        for service, image in images.items():
            expected = (
                f"{TAG_PREFIX}{service}:{snapshot_id_of(snapshot)}"
            )

            tag = image.get("tag")

            if tag == expected and ROLLBACK_TAG.fullmatch(tag):
                tags.append(tag)

        return tags

    except (OSError, ValueError, AttributeError, KeyError, TypeError):
        warn(f"Manifest unavailable: {snapshot.name}")
        return []

def remove_tag(tag: str, dry_run: bool) -> bool:
    if not ROLLBACK_TAG.fullmatch(tag):
        warn(f"Invalid rollback image tag: {tag}")
        return False

    if dry_run:
        info(f"[DRY-RUN] Image tag: {tag}")
        return True

    info(f"Removing image tag: {tag}")

    result = docker("image", "rm", tag)

    if result.returncode == 0:
        return True

    message = result.stderr.lower()

    if "no such image" in message:
        info(f"Image tag already removed: {tag}")
        return True

    warn(f"이미지 태그 삭제 실패: {tag}")

    return False

def remove_tags(
    snapshot_id: str,
    declared: list[str],
    docker_tags: dict[str, list[str]],
    dry_run: bool,
) -> bool:
    tags = sorted({
        *declared,
        *docker_tags.get(snapshot_id, []),
    })

    succeeded = True

    for tag in tags:
        if not remove_tag(tag, dry_run):
            succeeded = False

    return succeeded

def protected_id(
    base: pathlib.Path,
    value: str,
) -> str:
    path = pathlib.Path(value)

    if path.is_symlink():
        raise ValueError("Protected snapshot must not be a symbolic link")

    resolved = path.resolve()

    if resolved.parent != base:
        raise ValueError(f"Invalid protected snapshot: {resolved}")

    snapshot_id = snapshot_id_of(resolved)

    if not SNAPSHOT_ID.fullmatch(snapshot_id):
        raise ValueError(f"Invalid protected snapshot ID: {snapshot_id}")

    return snapshot_id

def collect_protected_ids(
    base: pathlib.Path,
    protect: list[str],
) -> set[str]:
    protected = {
        protected_id(base, value)
        for value in protect
        if value
    }

    pending = base.parent / PENDING_FILENAME

    if pending.is_symlink():
        raise ValueError("Rollback pending file must not be a symbolic link")

    if pending.exists():
        if not pending.is_file():
            raise ValueError("Invalid rollback pending file")

        pending_path = pending.read_text(
            encoding="utf-8"
        ).strip()

        if not pending_path:
            raise ValueError("Rollback pending file is empty")

        snapshot_id = protected_id(base, pending_path)

        protected.add(snapshot_id)

        print(f"롤백 사용 중인 스냅샷 보호: {snapshot_id}")

    return protected

def live_snapshots(base: pathlib.Path) -> list[pathlib.Path]:
    return sorted(
        (
            path
            for path in base.iterdir()
            if not path.is_symlink()
               and path.is_dir()
               and SNAPSHOT_ID.fullmatch(path.name)
        ),
        key=lambda path: (
            path.stat().st_mtime,
            path.name,
        ),
        reverse=True,
    )

def tombstones(base: pathlib.Path) -> list[pathlib.Path]:
    return sorted(
        path
        for path in base.iterdir()
        if not path.is_symlink()
        and path.is_dir()
        and path.name.startswith(TOMBSTONE_PREFIX)
        and SNAPSHOT_ID.fullmatch(snapshot_id_of(path))
    )

def finish_removal(
    tombstone: pathlib.Path,
    docker_tags: dict[str, list[str]],
    dry_run: bool,
) -> bool:
    snapshot_id = snapshot_id_of(tombstone)

    if not remove_tags(
        snapshot_id,
        manifest_tags(tombstone),
        docker_tags,
        dry_run,
    ):
        warn(f"이미지 삭제 실패로 정리 보류: {tombstone.name}")
        return False

    if dry_run:
        return True

    try:
        if tombstone.is_symlink() or not tombstone.is_dir():
            raise ValueError("Invalid tombstone directory")

        shutil.rmtree(tombstone)

    except (OSError, ValueError) as exc:
        warn(f"스냅샷 디렉터리 삭제 실패: {tombstone.name} ({exc})")
        return False

    info(f"Snapshot removed: {snapshot_id}")

    return True

def prune(
    base: pathlib.Path,
    keep: int,
    protect: list[str],
    dry_run: bool,
) -> tuple[list[str], list[str]]:
    removed: list[str] = []
    failed: list[str] = []
    handled: set[str] = set()

    protected = collect_protected_ids(base, protect)
    docker_tags = list_rollback_tags()

    phase("Resume Interrupted Pruning")

    for tombstone in tombstones(base):
        snapshot_id = snapshot_id_of(tombstone)

        if snapshot_id in protected:
            warn(f"Protected tombstone skipped: {snapshot_id}")
            continue

        if (base / snapshot_id).exists():
            warn(f"Conflicting snapshot directories: {snapshot_id}")
            failed.append(snapshot_id)
            continue

        info(f"Resuming: {tombstone.name}")

        handled.add(snapshot_id)

        if finish_removal(tombstone, docker_tags, dry_run):
            removed.append(snapshot_id)
        else:
            failed.append(snapshot_id)

    phase("Prune Old Rollback Snapshots")

    snapshots = live_snapshots(base)
    kept = {snapshot.name for snapshot in snapshots[:keep]}

    print(f"Total snapshots: {len(snapshots)}")
    print(f"최근 {keep}개 스냅샷과 별도 보호 대상을 유지합니다.")

    for snapshot in snapshots:
        if snapshot.name in kept or snapshot.name in protected:
            info(f"Protected snapshot: {snapshot.name}")
            continue

        snapshot_id = snapshot.name

        info(f"Processing snapshot: {snapshot_id}")

        handled.add(snapshot_id)

        if dry_run:
            if remove_tags(
                snapshot_id,
                manifest_tags(snapshot),
                docker_tags,
                True,
            ):
                removed.append(snapshot_id)
            else:
                failed.append(snapshot_id)

            continue

        tombstone = snapshot.with_name(
            TOMBSTONE_PREFIX + snapshot_id
        )

        try:
            if tombstone.exists() or tombstone.is_symlink():
                raise ValueError("Tombstone already exists")

            snapshot.rename(tombstone)

        except (OSError, ValueError) as exc:
            warn(f"스냅샷 정리 준비 실패: {snapshot_id} ({exc})")
            failed.append(snapshot_id)
            continue

        if finish_removal(tombstone, docker_tags, False):
            removed.append(snapshot_id)
        else:
            failed.append(snapshot_id)

    phase("Sweep Orphan Rollback Images")

    known = {
        snapshot.name
        for snapshot in live_snapshots(base)
    }

    known |= protected
    known |= handled

    known |= {
        snapshot_id_of(path)
        for path in tombstones(base)
    }

    for snapshot_id, tags in sorted(docker_tags.items()):
        if snapshot_id in known:
            continue

        warn(f"디렉터리가 없는 고아 롤백 이미지: {snapshot_id}")

        if not remove_tags(snapshot_id, tags, {}, dry_run):
            failed.append(snapshot_id)

    return removed, failed

def main() -> int:
    os.umask(0o077)

    parser = argparse.ArgumentParser(
        description="Prune old DEV rollback snapshots.",
    )

    parser.add_argument("--root", type=pathlib.Path, required=True)
    parser.add_argument("--keep", type=int, default=DEFAULT_KEEP)
    parser.add_argument("--protect", action="append", default=[])
    parser.add_argument("--dry-run", action="store_true")

    args = parser.parse_args()

    if args.keep < MINIMUM_KEEP:
        parser.error(f"--keep must be at least {MINIMUM_KEEP}")

    try:
        if args.root.is_symlink():
            raise ValueError("Snapshot root must not be a symbolic link")

        base = args.root.resolve()

        if (
            base.name != "framey-dev-rollbacks"
            or base.parent.name != ".git"
        ):
            raise ValueError("Invalid rollback snapshot root")

        phase("Acquire Deployment Lock")

        with deployment_lock(
            base.parent / LOCK_FILENAME,
            LOCK_TIMEOUT,
            info,
        ):
            if not base.exists():
                print("정리할 롤백 스냅샷이 없습니다.")
                return 0

            if not base.is_dir():
                raise ValueError("Snapshot root must be a directory")

            removed, failed = prune(
                base,
                args.keep,
                args.protect,
                args.dry_run,
            )

        phase("Snapshot Cleanup Result")

        if args.dry_run:
            info(f"Removal candidates: {', '.join(removed) or 'none'}")
            print("Dry run: 실제 리소스는 삭제하지 않습니다.")
        else:
            info(f"Pruned snapshots: {', '.join(removed) or 'none'}")

        if failed:
            warn(f"Pending cleanup: {', '.join(failed)}")
            return 1

        print("✅ 스냅샷 정리가 완료되었습니다.", flush=True)
        return 0

    except (OSError, ValueError, RuntimeError, TimeoutError) as exc:
        error(f"Snapshot cleanup failed: {exc}")
        return 1

if __name__ == "__main__":
    sys.exit(main())
