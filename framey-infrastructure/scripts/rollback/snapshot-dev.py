#!/usr/bin/env python3

import argparse
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
from typing import Any

DIRECTORY_MODE = 0o700
FILE_MODE = 0o600

ROLLBACK_IMAGE_PREFIX = "framey-rollback"
NGINX_CONFIG_PATH = "/etc/nginx/conf.d/default.conf"

SHA_PATTERN = re.compile(r"[0-9a-f]{40}")

IMAGE_ID_PATTERN = re.compile(
    r"sha256:[0-9a-f]{64}"
)

SNAPSHOT_ID_PATTERN = re.compile(
    r"[0-9a-f]{40}-[0-9]{8}T[0-9]{6}-[0-9]+"
)

EXPECTED_SERVICES = {
    "member-dev": "framey-dev-member",
    "collage-dev": "framey-dev-collage",
    "archive-dev": "framey-dev-archive",
    "swagger-dev": "framey-dev-swagger",
    "nginx": "framey-dev-nginx",
}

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

def load_compose_config(compose: str) -> dict[str, Any]:
    result = docker(
        "compose",
        "-f",
        compose,
        "config",
        "--format",
        "json",
    )

    if result.returncode != 0:
        raise RuntimeError("Failed to resolve Compose configuration")

    config = json.loads(result.stdout)

    if not isinstance(config, dict):
        raise ValueError("Invalid Compose configuration")

    services = config.get("services")

    if not isinstance(services, dict):
        raise ValueError("Compose services are missing")

    if set(services) != set(EXPECTED_SERVICES):
        raise ValueError("Unexpected DEV Compose services")

    if config.get("name") != "framey-dev":
        raise ValueError("Invalid Compose project name")

    for name, container in EXPECTED_SERVICES.items():
        if services[name].get("container_name") != container:
            raise ValueError(f"Unexpected container name: {name}")

    return config

def inspect_container(container: str) -> dict[str, Any] | None:
    result = docker(
        "container",
        "inspect",
        container,
    )

    if result.returncode != 0:
        message = result.stderr.lower()

        if (
            "no such container" in message
            or "no such object" in message
        ):
            return None

        raise RuntimeError(f"Failed to inspect container: {container}")

    inspected = json.loads(result.stdout)

    if not isinstance(inspected, list) or len(inspected) != 1:
        raise ValueError("Invalid container inspection result")

    if not isinstance(inspected[0], dict):
        raise ValueError("Invalid container inspection object")

    return inspected[0]

def is_running(inspected: dict[str, Any]) -> bool:
    return inspected.get("State", {}).get("Running") is True

def tag_image(image: str, tag: str) -> None:
    if not IMAGE_ID_PATTERN.fullmatch(image):
        raise ValueError("Invalid Docker image ID")

    existing = docker(
        "image",
        "inspect",
        tag,
    )

    if existing.returncode == 0:
        raise ValueError("Rollback image tag already exists")

    message = existing.stderr.lower()

    if (
        "no such image" not in message
        and "no such object" not in message
    ):
        raise RuntimeError("Failed to verify rollback image tag")

    result = docker(
        "image",
        "tag",
        image,
        tag,
    )

    if result.returncode != 0:
        raise RuntimeError("Failed to create rollback image tag")

    info(f"Rollback image tagged: {tag}")

def extract_environment(
    inspected: dict[str, Any],
) -> dict[str, str]:
    environment = inspected["Config"].get("Env") or []

    if not isinstance(environment, list):
        raise ValueError("Invalid container environment")

    result: dict[str, str] = {}

    for item in environment:
        if not isinstance(item, str) or "=" not in item:
            raise ValueError("Invalid container environment entry")

        key, value = item.split("=", 1)

        result[key] = value

    return result

def backup_nginx_config(
    container: str,
    destination: pathlib.Path,
    service: dict[str, Any],
    staged_conf: pathlib.Path | None,
) -> None:
    previous_conf = destination / "default.conf"

    if staged_conf is not None:
        if staged_conf.is_symlink() or not staged_conf.is_file():
            raise ValueError("Invalid previous Nginx configuration")

        shutil.copyfile(staged_conf, previous_conf)

        info("이전 Nginx 설정 보관")

    else:
        warn("배포 전 확보본이 없어 현재 컨테이너 설정을 복사합니다.")

        result = docker(
            "cp",
            f"{container}:{NGINX_CONFIG_PATH}",
            str(previous_conf),
        )

        if result.returncode != 0:
            raise RuntimeError("Failed to back up Nginx configuration")

    if previous_conf.is_symlink() or not previous_conf.is_file():
        raise ValueError("Invalid Nginx configuration backup")

    if previous_conf.stat().st_size == 0:
        raise ValueError("Empty Nginx configuration backup")

    previous_conf.chmod(FILE_MODE)

    mounts = [
        volume
        for volume in service.get("volumes", [])
        if volume.get("target") == NGINX_CONFIG_PATH
    ]

    if len(mounts) != 1:
        raise ValueError("Invalid Nginx configuration mount")

    mounts[0]["source"] = str(previous_conf)
    mounts[0]["read_only"] = True

    info("Nginx configuration backed up.")

def snapshot_service(
    name: str,
    service: dict[str, Any],
    inspected: dict[str, Any],
    destination: pathlib.Path,
    images: dict[str, Any],
    staged_nginx_conf: pathlib.Path | None,
) -> None:
    image = inspected["Image"]

    tag = (
        f"{ROLLBACK_IMAGE_PREFIX}/{name}:{destination.name}"
    )

    tag_image(image, tag)

    images[name] = {
        "image_id": image,
        "tag": tag,
    }

    service.pop("build", None)
    service.pop("env_file", None)

    service["image"] = tag
    service["pull_policy"] = "never"
    service["environment"] = extract_environment(inspected)

    host_config = inspected.get("HostConfig") or {}

    memory = host_config.get("Memory") or 0
    if memory:
        service["mem_limit"] = memory
    else:
        service.pop("mem_limit", None)

    nano_cpus = host_config.get("NanoCpus") or 0
    if nano_cpus:
        service["cpus"] = nano_cpus / 1e9
    else:
        service.pop("cpus", None)

    if name == "nginx":
        backup_nginx_config(
            service["container_name"],
            destination,
            service,
            staged_nginx_conf,
        )

    print(f"Service snapshot completed: {name}", flush=True)

def remove_missing_dependencies(
    services: dict[str, Any],
) -> None:
    for service in services.values():
        dependencies = service.get("depends_on", {})

        if isinstance(dependencies, dict):
            service["depends_on"] = {
                name: dependency
                for name, dependency in dependencies.items()
                if name in services
            }

        elif isinstance(dependencies, list):
            service["depends_on"] = [
                name
                for name in dependencies
                if name in services
            ]

def escape_compose_variables(value: Any) -> Any:
    if isinstance(value, str):
        return value.replace("$", "$$")

    if isinstance(value, dict):
        return {
            key: escape_compose_variables(item)
            for key, item in value.items()
        }

    if isinstance(value, list):
        return [
            escape_compose_variables(item)
            for item in value
        ]

    return value

def write_json(
    path: pathlib.Path,
    document: dict[str, Any],
) -> None:
    temporary = path.with_name(f".{path.name}.tmp")

    try:
        with temporary.open("x", encoding="utf-8") as output:
            json.dump(
                document,
                output,
                ensure_ascii=False,
                indent=2,
            )

            output.write("\n")
            output.flush()

            os.fsync(output.fileno())

        temporary.chmod(FILE_MODE)

        os.replace(temporary, path)

    finally:
        temporary.unlink(missing_ok=True)

def write_snapshot(
    destination: pathlib.Path,
    config: dict[str, Any],
    target: str,
    missing: list[str],
    images: dict[str, Any],
    compose_source: str,
    previous_nginx_available: bool,
) -> None:
    phase("Write Rollback Snapshot")

    complete = (
        compose_source == "previous"
        and not missing
        and set(images) == set(EXPECTED_SERVICES)
        and set(config["services"]) == set(EXPECTED_SERVICES)
        and previous_nginx_available
    )

    write_json(
        destination / "compose.json",
        escape_compose_variables(config),
        )

    result = docker(
        "compose",
        "-f",
        str(destination / "compose.json"),
        "config",
        "--quiet",
    )

    if result.returncode != 0:
        raise RuntimeError("Generated rollback Compose is invalid")

    write_json(
        destination / "manifest.json",
        {
            "target": target,
            "composeSource": compose_source,
            "complete": complete,
            "missing": missing,
            "images": images,
        },
        )

    info("Rollback configuration and manifest saved.")

    if complete:
        print("✅ 전체 롤백 스냅샷 생성 완료", flush=True)
    else:
        warn("불완전한 스냅샷: 롤백에 사용할 수 없습니다.")

def cleanup_failed_snapshot(
    destination: pathlib.Path,
    images: dict[str, Any],
) -> None:
    phase("Cleanup Failed Snapshot")

    warn("스냅샷 생성 실패: 생성된 리소스를 정리합니다.")

    failed = False

    for image in images.values():
        tag = image["tag"]

        try:
            inspected = docker(
                "image",
                "inspect",
                "--format",
                "{{.Id}}",
                tag,
            )

            if inspected.returncode != 0:
                message = inspected.stderr.lower()

                if (
                    "no such image" in message
                    or "no such object" in message
                ):
                    continue

                warn(f"Failed to inspect image tag: {tag}")
                failed = True
                continue

            if inspected.stdout.strip() != image["image_id"]:
                warn(f"Image ID mismatch; cleanup skipped: {tag}")
                failed = True
                continue

            result = docker(
                "image",
                "rm",
                tag,
            )

            if result.returncode != 0:
                warn(f"Failed to remove image tag: {tag}")
                failed = True

        except OSError:
            warn(f"Failed to remove image tag: {tag}")
            failed = True

    if failed:
        warn(f"수동 정리가 필요한 스냅샷: {destination}")
        return

    try:
        shutil.rmtree(destination)

    except OSError:
        warn(f"Failed to remove snapshot directory: {destination}")

def validate_destination(
    destination: str,
    target: str,
) -> pathlib.Path:
    path = pathlib.Path(destination).absolute()

    if path.is_symlink() or path.parent.is_symlink():
        raise ValueError("Snapshot path must not be a symbolic link")

    path = path.resolve()

    if (
        path.parent.name != "framey-dev-rollbacks"
        or path.parent.parent.name != ".git"
    ):
        raise ValueError("Invalid rollback snapshot directory")

    if not SNAPSHOT_ID_PATTERN.fullmatch(path.name):
        raise ValueError("Invalid rollback snapshot ID")

    if not path.name.startswith(f"{target}-"):
        raise ValueError("Snapshot ID does not match deployment target")

    return path

def snapshot(
    compose: str,
    destination: str,
    target: str,
    nginx_conf: str | None = None,
    compose_source: str = "target",
) -> None:
    phase("Initialize Rollback Snapshot")

    if not SHA_PATTERN.fullmatch(target):
        raise ValueError("Invalid deployment SHA")

    snapshot_dir = validate_destination(
        destination,
        target,
    )

    staged_conf = (
        pathlib.Path(nginx_conf)
        if nginx_conf
        else None
    )

    info(f"Deployment target: {target}")
    info(f"Compose source: {compose_source}")
    info(f"Snapshot directory: {snapshot_dir}")

    if compose_source != "previous":
        warn("배포 대상 Compose를 사용한 스냅샷입니다.")

    phase("Load Docker Compose Configuration")

    config = load_compose_config(compose)

    snapshot_dir.mkdir(
        mode=DIRECTORY_MODE,
        parents=True,
        exist_ok=False,
    )

    saved: dict[str, Any] = {}
    missing: list[str] = []
    images: dict[str, Any] = {}

    try:
        snapshot_dir.chmod(DIRECTORY_MODE)

        phase("Snapshot Existing Containers")

        info("현재 컨테이너의 이미지와 실행 환경을 보관합니다.")

        for name, service in config["services"].items():
            info(f"Inspecting service: {name}")

            inspected = inspect_container(
                service["container_name"]
            )

            if inspected is None:
                missing.append(name)
                warn(f"Container not found: {name}")
                continue

            if not is_running(inspected):
                missing.append(name)
                warn(f"Container is not running: {name}")
                continue

            snapshot_service(
                name,
                service,
                inspected,
                snapshot_dir,
                images,
                staged_conf,
            )

            saved[name] = service

        if not saved:
            raise ValueError("No running services available for snapshot")

        remove_missing_dependencies(saved)

        config["services"] = saved

        write_snapshot(
            snapshot_dir,
            config,
            target,
            missing,
            images,
            compose_source,
            previous_nginx_available=(
                "nginx" in saved
                and staged_conf is not None
            ),
        )

    except Exception:
        cleanup_failed_snapshot(snapshot_dir, images)
        raise

    phase("Snapshot Completed")

    info(f"Saved services: {', '.join(saved)}")
    info(f"Missing services: {', '.join(missing) or 'none'}")
    info(f"Snapshot location: {snapshot_dir}")

def main() -> int:
    os.umask(0o077)

    parser = argparse.ArgumentParser(
        description="Create a DEV rollback snapshot.",
    )

    parser.add_argument("--compose", required=True)
    parser.add_argument("--destination", required=True)
    parser.add_argument("--target", required=True)
    parser.add_argument("--nginx-conf")

    parser.add_argument(
        "--compose-source",
        choices=("previous", "target"),
        default="target",
    )

    args = parser.parse_args()

    try:
        snapshot(
            args.compose,
            args.destination,
            args.target,
            args.nginx_conf,
            args.compose_source,
        )

    except (
            OSError,
            ValueError,
            KeyError,
            TypeError,
            AttributeError,
            RuntimeError,
            subprocess.SubprocessError,
    ) as exc:
        error(f"Snapshot creation failed: {type(exc).__name__}")
        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
