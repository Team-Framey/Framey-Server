#!/usr/bin/env python3

import argparse
import json
import pathlib
import sys
from typing import Any

MAX_EXECUTOR_SHUTDOWN_TIMEOUT_MILLIS = 30_000

RELAY_KEYS = {
    "initialDelayMillis",
    "fixedDelayMillis",
    "batchSize",
}

CLEANUP_KEYS = {
    "initialDelayMillis",
    "fixedDelayMillis",
    "batchSize",
    "retentionMillis",
    "maxBatches",
}

def phase(message: str) -> None:
    print(f"\n========== {message} ==========", flush=True)

def info(message: str) -> None:
    print(f"[INFO] {message}", flush=True)

def error(message: str) -> None:
    print(f"[ERROR] {message}", file=sys.stderr, flush=True)

def require_mapping(
        document: dict[str, Any],
        key: str,
) -> dict[str, Any]:
    value = document.get(key)

    if not isinstance(value, dict):
        raise ValueError(f"Missing or invalid object: {key}")

    return value

def require_integer(
        document: dict[str, Any],
        key: str,
        minimum: int = 1,
) -> int:
    value = document.get(key)

    if type(value) is not int or value < minimum:
        raise ValueError(
            f"{key} must be an integer greater than or equal to {minimum}"
        )

    return value

def verify_publisher(messaging: dict[str, Any]) -> None:
    phase("Verify RabbitMQ Publisher Settings")

    confirm_type = messaging.get("publisherConfirmType")

    if (
            not isinstance(confirm_type, str)
            or confirm_type.lower() != "correlated"
    ):
        raise ValueError("Correlated publisher confirms are required")

    if messaging.get("publisherReturns") is not True:
        raise ValueError("Publisher returns must be enabled")

    if messaging.get("mandatory") is not True:
        raise ValueError("Mandatory routing must be enabled")

    confirm_timeout = require_integer(
        messaging,
        "confirmTimeoutMillis",
    )

    publish_lease = require_integer(
        messaging,
        "publishLeaseMillis",
    )

    if confirm_timeout >= publish_lease:
        raise ValueError(
            "Publish lease must exceed publisher confirm timeout"
        )

    info("Publisher confirm type: correlated")
    info("Publisher returns: enabled")
    info("Mandatory routing: enabled")
    info(f"Confirm timeout: {confirm_timeout}ms")
    info(f"Publish lease: {publish_lease}ms")

def verify_executor(messaging: dict[str, Any]) -> None:
    phase("Verify Outbox Executor Settings")

    executor = require_mapping(messaging, "executor")

    core_pool_size = require_integer(executor, "corePoolSize")
    max_pool_size = require_integer(executor, "maxPoolSize")

    queue_capacity = require_integer(
        executor,
        "queueCapacity",
        minimum=0,
    )

    shutdown_timeout = require_integer(
        executor,
        "awaitTerminationMillis",
    )

    if core_pool_size > max_pool_size:
        raise ValueError("Core pool size exceeds maximum pool size")

    if shutdown_timeout > MAX_EXECUTOR_SHUTDOWN_TIMEOUT_MILLIS:
        raise ValueError(
            "Executor shutdown timeout exceeds configured 30s budget"
        )

    info(f"Core pool size: {core_pool_size}")
    info(f"Maximum pool size: {max_pool_size}")
    info(f"Queue capacity: {queue_capacity}")
    info(f"Shutdown timeout: {shutdown_timeout}ms")

def verify_scheduler_group(
        messaging: dict[str, Any],
        group: str,
        required_keys: set[str],
) -> None:
    settings = require_mapping(messaging, group)

    actual_keys = set(settings)
    missing = required_keys - actual_keys
    unexpected = actual_keys - required_keys

    if missing or unexpected:
        raise ValueError(
            f"Invalid {group} settings: "
            f"missing={sorted(missing)}, "
            f"unexpected={sorted(unexpected)}"
        )

    for key in sorted(required_keys):
        minimum = 0 if key == "initialDelayMillis" else 1

        value = require_integer(
            settings,
            key,
            minimum=minimum,
        )

        info(f"{group}.{key}: {value}")

def verify_scheduler(messaging: dict[str, Any]) -> None:
    phase("Verify Outbox Scheduler Settings")

    if messaging.get("schedulingEnabled") is not True:
        raise ValueError("DEV Outbox scheduling must be enabled")

    info("Outbox scheduling: enabled")

    verify_scheduler_group(
        messaging,
        "relay",
        RELAY_KEYS,
    )

    verify_scheduler_group(
        messaging,
        "cleanup",
        CLEANUP_KEYS,
    )

def verify(document: Any) -> None:
    if not isinstance(document, dict):
        raise ValueError("Runtime configuration must be a JSON object")

    messaging = require_mapping(
        document,
        "frameyMessaging",
    )

    verify_publisher(messaging)
    verify_executor(messaging)
    verify_scheduler(messaging)

    phase("Runtime Verification Completed")

    print(
        "메시징 실행 설정 검증이 완료되었습니다.",
        flush=True,
    )

def main() -> int:
    parser = argparse.ArgumentParser(
        description="Verify FRAMEY messaging runtime settings.",
    )

    parser.add_argument(
        "file",
        type=pathlib.Path,
        help="Actuator info JSON response",
    )

    args = parser.parse_args()

    try:
        with args.file.open(encoding="utf-8") as source:
            document = json.load(source)

        verify(document)

    except (OSError, ValueError) as exc:
        error(f"Runtime verification failed: {exc}")
        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
