#!/usr/bin/env python3

import os
import sys
import unittest
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parents[3]
TEST_DIR = ROOT_DIR / "framey-infrastructure" / "tests"

def main() -> int:
    os.chdir(ROOT_DIR)

    if not TEST_DIR.is_dir():
        print(
            "인프라 테스트 디렉터리가 없습니다.",
            file=sys.stderr,
        )
        return 1

    suite = unittest.defaultTestLoader.discover(
        str(TEST_DIR),
        pattern="test_*.py",
    )

    test_count = suite.countTestCases()

    if test_count == 0:
        print(
            "실행할 인프라 테스트가 없습니다.",
            file=sys.stderr,
        )
        return 1

    print(
        f"인프라 테스트 {test_count}개 실행",
        flush=True,
    )

    result = unittest.TextTestRunner(
        verbosity=2,
    ).run(suite)

    if not result.wasSuccessful():
        print(
            "인프라 회귀 테스트 실패",
            file=sys.stderr,
        )
        return 1

    print("✅ 인프라 회귀 테스트 완료")
    return 0

if __name__ == "__main__":
    sys.exit(main())
