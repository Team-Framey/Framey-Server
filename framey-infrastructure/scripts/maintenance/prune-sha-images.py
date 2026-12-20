#!/usr/bin/env python3

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(
    0,
    str(Path(__file__).resolve().parents[1] / "lib"),
)

from deployment_lock import LOCK_FILENAME, deployment_lock

LOCK_TIMEOUT = 1200

SHA_PATTERN = re.compile(r"[0-9a-f]{40}")
IMAGE_ID_PATTERN = re.compile(r"[0-9a-f]{64}")

SHA_IMAGE = re.compile(
    r"framey-(?:member|collage|archive|swagger):"
    r"([0-9a-f]{40})"
)

SNAPSHOT_ID = re.compile(
    r"(?:\.pruning-)?[0-9a-f]{40}-[0-9]{8}T[0-9]{6}-[0-9]+"
)

def phase(message: str) -> None:
    print(f"\n========== {message} ==========", flush=True)

def info(message: str) -> None:
    print(f"{message}", flush=True)

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def error(message: str) -> None:
    print(f"🔴 {message}", file=sys.stderr, flush=True)

def output(*args: str) -> str:
    return subprocess.check_output(
        ["docker", *args],
        text=True,
        encoding="utf-8",
        stderr=subprocess.PIPE,
    )

def normalize_image_id(image_id: str) -> str:
    if not isinstance(image_id, str):
        raise ValueError("Invalid Docker image ID type")

    value = image_id.removeprefix("sha256:")

    if not IMAGE_ID_PATTERN.fullmatch(value):
        raise ValueError("Invalid Docker image ID")

    return f"sha256:{value}"

def collect_container_images() -> set[str]:
    phase("Collect Container Images")

    containers = output("ps", "-aq").split()

    protected: set[str] = set()

    for index in range(0, len(containers), 100):
        batch = containers[index:index + 100]

        images = output(
            "container",
            "inspect",
            "--format",
            "{{.Image}}",
            *batch,
        )

        protected.update(
            normalize_image_id(image_id)
            for image_id in images.split()
        )

    info(f"Protected container images: {len(protected)}")

    return protected

def collect_snapshot_images(root: Path) -> set[str]:
    phase("Collect Rollback Snapshot Images")

    protected: set[str] = set()

    if not root.exists():
        info("No rollback snapshots found")
        return protected

    if not root.is_dir():
        raise ValueError("Invalid rollback snapshot root")

    for snapshot in sorted(root.iterdir()):
        if not SNAPSHOT_ID.fullmatch(snapshot.name):
            continue

        if snapshot.is_symlink() or not snapshot.is_dir():
            raise ValueError("Invalid rollback snapshot directory")

        manifest_path = snapshot / "manifest.json"

        if manifest_path.is_symlink():
            raise ValueError("Manifest must not be a symbolic link")

        if not manifest_path.is_file():
            raise ValueError(
                f"Rollback manifest missing: {snapshot.name}"
            )

        manifest = json.loads(
            manifest_path.read_text(encoding="utf-8")
        )

        if not isinstance(manifest, dict):
            raise ValueError("Invalid rollback manifest")

        images = manifest.get("images")

        if not isinstance(images, dict) or not images:
            raise ValueError("Invalid rollback manifest images")

        for image in images.values():
            if not isinstance(image, dict):
                raise ValueError("Invalid rollback image entry")

            protected.add(
                normalize_image_id(image["image_id"])
            )

        print(f"Protected snapshot: {snapshot.name}")

    info(f"Protected rollback images: {len(protected)}")

    return protected

def candidates(
    images: str,
    protected_ids: set[str],
    target: str,
) -> list[str]:
    result: set[str] = set()

    for line in images.splitlines():
        if not line.strip():
            continue

        fields = line.split()

        if len(fields) != 2:
            raise ValueError("Invalid Docker image listing")

        reference, image_id = fields

        match = SHA_IMAGE.fullmatch(reference)

        if not match:
            continue

        if match.group(1) == target:
            continue

        if normalize_image_id(image_id) in protected_ids:
            continue

        result.add(reference)

    return sorted(result)

def prune(
    root: Path,
    target: str,
    dry_run: bool,
) -> int:
    protected = collect_container_images()
    protected |= collect_snapshot_images(root)

    phase("Find Obsolete SHA Images")

    images = output(
        "image",
        "ls",
        "--no-trunc",
        "--format",
        "{{.Repository}}:{{.Tag}} {{.ID}}",
    )

    obsolete = candidates(
        images,
        protected,
        target,
    )

    print(f"Deployment target: {target}")
    print(f"Protected image IDs: {len(protected)}")
    print(f"Removal candidates: {len(obsolete)}")

    phase("Remove Obsolete SHA Images")

    removed = 0
    failed = 0

    for reference in obsolete:
        if dry_run:
            info(f"[DRY-RUN] Image tag: {reference}")
            continue

        info(f"Removing obsolete SHA tag: {reference}")

        result = subprocess.run(
            ["docker", "image", "rm", reference],
            capture_output=True,
            text=True,
            encoding="utf-8",
            check=False,
        )

        if result.returncode != 0:
            if "no such image" in result.stderr.lower():
                info(f"Image already removed: {reference}")
                continue

            warn(f"Image removal failed: {reference}")
            failed += 1
            continue

        removed += 1

    phase("SHA Image Cleanup Result")

    if dry_run:
        print("Dry run: 실제 이미지는 삭제하지 않습니다.")
    else:
        info(f"Removed SHA image tags: {removed}")

    if failed:
        warn(f"Failed image removals: {failed}")
        return 1

    print("✅ SHA 이미지 정리가 완료되었습니다.", flush=True)
    return 0

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Prune obsolete DEV SHA image tags.",
    )

    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--target", required=True)
    parser.add_argument("--dry-run", action="store_true")

    args = parser.parse_args()

    if not SHA_PATTERN.fullmatch(args.target):
        parser.error("Invalid target SHA")

    try:
        if args.root.is_symlink():
            raise ValueError("Snapshot root must not be a symbolic link")

        root = args.root.resolve()

        if (
            root.name != "framey-dev-rollbacks"
            or root.parent.name != ".git"
        ):
            raise ValueError("Invalid rollback snapshot root")

        phase("Acquire Deployment Lock")

        with deployment_lock(
            root.parent / LOCK_FILENAME,
            LOCK_TIMEOUT,
            info,
        ):
            return prune(
                root,
                args.target,
                args.dry_run,
            )

    except (
            OSError,
            ValueError,
            KeyError,
            TypeError,
            RuntimeError,
            TimeoutError,
            subprocess.SubprocessError,
    ) as exc:
        error(f"SHA image cleanup stopped: {type(exc).__name__}")
        return 1

if __name__ == "__main__":
    sys.exit(main())
