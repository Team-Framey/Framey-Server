#!/usr/bin/env python3

import fcntl
import os
import pathlib
import sys
import time

from collections.abc import Iterator
from contextlib import contextmanager

LOCK_FD = 9
LOCK_FILENAME = "framey-dev.lock"
DEFAULT_TIMEOUT = 1200

def is_inherited_lock_held(
    lock_path: pathlib.Path,
    fd: int = LOCK_FD,
) -> bool:
    try:
        inherited = os.fstat(fd)
        expected = lock_path.stat()
    except OSError:
        return False

    if (
            inherited.st_dev,
            inherited.st_ino,
    ) != (
            expected.st_dev,
            expected.st_ino,
    ):
        return False

    try:
        probe = os.open(lock_path, os.O_RDWR)
    except OSError:
        return False

    try:
        try:
            fcntl.flock(probe, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            return True

        fcntl.flock(probe, fcntl.LOCK_UN)
        return False
    finally:
        os.close(probe)

@contextmanager
def deployment_lock(
    lock_path: pathlib.Path,
    timeout: int = DEFAULT_TIMEOUT,
    log=print,
) -> Iterator[None]:
    if timeout < 0:
        raise ValueError("Lock timeout must not be negative")

    if is_inherited_lock_held(lock_path):
        log("상위 프로세스의 배포 Lock 재사용")

        yield

        return

    deadline = time.monotonic() + timeout

    with lock_path.open("a", encoding="utf-8") as lock:
        log(f"배포 Lock 대기 (최대 {timeout}s)")

        while True:
            try:
                fcntl.flock(
                    lock.fileno(),
                    fcntl.LOCK_EX | fcntl.LOCK_NB,
                    )

                break

            except BlockingIOError:
                remaining = deadline - time.monotonic()

                if remaining <= 0:
                    raise TimeoutError("배포 Lock 획득 시간 초과")

                time.sleep(min(1, remaining))

        log("배포 Lock 획득 완료")

        try:
            yield

        finally:
            fcntl.flock(
                lock.fileno(),
                fcntl.LOCK_UN,
            )

            log("배포 Lock 해제")

def main(argv: list[str]) -> int:
    if len(argv) != 3 or argv[1] != "check":
        print(
            "Usage: deployment_lock.py check <lock-file>",
            file=sys.stderr,
        )

        return 2

    lock_path = pathlib.Path(argv[2])

    return 0 if is_inherited_lock_held(lock_path) else 1

if __name__ == "__main__":
    sys.exit(main(sys.argv))
