#!/usr/bin/env python3

import json
import os
import re
import subprocess
import sys
from pathlib import Path

import yaml

SCRIPT_DIR = Path(__file__).resolve().parent

CLAUDE_LABEL = "claude-review"

PLAN_DIR = "docs/claude-review-docs/plans/"
SOLUTION_DIR = "docs/claude-review-docs/solutions/"

ALLOWED_CATEGORIES = {
    "architecture",
    "domain",
    "api",
    "persistence",
    "event",
    "test",
    "infrastructure",
    "security",
}

SHA_PATTERN = re.compile(r"^[0-9a-f]{40}$")

REPO_PATTERN = re.compile(
    r"^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$"
)

ISSUE_PATTERN = re.compile(r"^#?([1-9][0-9]*)$")

CLOSING_PATTERN = re.compile(
    r"\b(?:close[sd]?|fix(?:e[sd])?|resolve[sd]?)"
    r":?\s+#([1-9][0-9]*)\b",
    re.IGNORECASE,
)

APPLIED_PATTERN = re.compile(
    r"^(?:CLAUDE\.md|"
    r"\.claude/skills/[A-Za-z0-9_-]+/SKILL\.md)$"
)

class UniqueKeyLoader(yaml.SafeLoader):
    pass

def construct_mapping(loader, node, deep=False):
    loader.flatten_mapping(node)

    mapping = {}

    for key_node, value_node in node.value:
        key = loader.construct_object(key_node, deep=deep)

        if not isinstance(key, str):
            raise ValueError("YAML 키는 문자열이어야 합니다.")

        if key in mapping:
            raise ValueError(f"중복 YAML 키: {key}")

        mapping[key] = loader.construct_object(
            value_node,
            deep=deep,
        )

    return mapping

UniqueKeyLoader.add_constructor(
    yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG,
    construct_mapping,
)

def phase(message: str) -> None:
    print(f"\n========== {message} ==========", flush=True)

def info(message: str) -> None:
    print(f"{message}", flush=True)

def warn(message: str) -> None:
    print(f"🟠 {message}", file=sys.stderr, flush=True)

def error(message: str) -> None:
    print(f"🔴 {message}", file=sys.stderr, flush=True)

def required_env(name: str) -> str:
    value = os.environ.get(name, "").strip()

    if not value:
        raise ValueError(f"필수 환경변수 누락: {name}")

    return value

def run(*command: str) -> str:
    return subprocess.check_output(
        command,
        text=True,
        encoding="utf-8",
    )

def gh_json(*arguments: str):
    return json.loads(run("gh", "api", *arguments))

def git(*arguments: str) -> str:
    return run("git", *arguments)

def issue_number(value) -> int | None:
    if isinstance(value, bool):
        return None

    if not isinstance(value, (int, str)):
        return None

    match = ISSUE_PATTERN.fullmatch(str(value))

    return int(match.group(1)) if match else None

def valid_string(value) -> bool:
    return isinstance(value, str) and bool(value.strip())

def valid_string_list(value) -> bool:
    return (
        isinstance(value, list)
        and bool(value)
        and all(valid_string(item) for item in value)
    )

def collect_closing_issues(repo: str, pr_number: int) -> set[int]:
    phase("Closing Issue 확인")

    owner, name = repo.split("/", 1)

    query = """
        query(
            $owner: String!,
            $name: String!,
            $number: Int!,
            $endCursor: String
        ) {
            repository(owner: $owner, name: $name) {
                pullRequest(number: $number) {
                    closingIssuesReferences(
                        first: 50,
                        after: $endCursor
                    ) {
                        nodes {
                            number
                            repository {
                                nameWithOwner
                            }
                        }
                        pageInfo {
                            hasNextPage
                            endCursor
                        }
                    }
                }
            }
        }
    """

    pages = gh_json(
        "graphql",
        "--paginate",
        "--slurp",
        "-f", f"query={query}",
        "-f", f"owner={owner}",
        "-f", f"name={name}",
        "-F", f"number={pr_number}",
    )

    candidates = set()

    for page in pages:
        if page.get("errors"):
            raise ValueError("GitHub GraphQL 조회 실패")

        pull_request = page["data"]["repository"]["pullRequest"]

        if pull_request is None:
            raise ValueError("PR을 찾을 수 없습니다.")

        references = pull_request["closingIssuesReferences"]

        for issue in references["nodes"]:
            if issue["repository"]["nameWithOwner"].lower() == repo.lower():
                candidates.add(issue["number"])

    pull_request = gh_json(f"repos/{repo}/pulls/{pr_number}")

    body = pull_request.get("body") or ""

    candidates.update(
        int(match.group(1))
        for match in CLOSING_PATTERN.finditer(body)
    )

    targets = set()

    for number in sorted(candidates):
        issue = gh_json(f"repos/{repo}/issues/{number}")

        if "pull_request" in issue:
            continue

        labels = {
            label["name"]
            for label in issue["labels"]
        }

        if CLAUDE_LABEL in labels:
            targets.add(number)
            info(f"Claude Review Issue 확인: #{number}")

    return targets

def collect_changed_files(base: str, head: str) -> set[str]:
    phase("변경 파일 확인")

    output = run(
        sys.executable,
        "-I",
        str(SCRIPT_DIR / "compound-changes.py"),
        "--base",
        base,
        "--head",
        head,
    )

    return set(output.splitlines())

def read_regular_file(ref: str, path: str) -> str | None:
    entry = git(
        "--literal-pathspecs",
        "ls-tree",
        "-z",
        ref,
        "--",
        path,
    )

    if not entry:
        return None

    entries = entry.rstrip("\0").split("\0")

    if len(entries) != 1:
        return None

    metadata, actual_path = entries[0].split("\t", 1)

    mode, object_type, object_id = metadata.split()

    if actual_path != path:
        return None

    if object_type != "blob":
        return None

    if mode not in {"100644", "100755"}:
        return None

    return git("cat-file", "blob", object_id)

def read_frontmatter(content: str) -> tuple[dict, str]:
    lines = content.splitlines()

    if not lines or lines[0] != "---":
        raise ValueError("YAML frontmatter 시작 구분자가 없습니다.")

    try:
        end = lines.index("---", 1)
    except ValueError:
        raise ValueError("YAML frontmatter 종료 구분자가 없습니다.")

    frontmatter = "\n".join(lines[1:end])
    body = "\n".join(lines[end + 1:])

    metadata = yaml.load(
        frontmatter,
        Loader=UniqueKeyLoader,
    )

    if not isinstance(metadata, dict):
        raise ValueError("YAML frontmatter는 객체여야 합니다.")

    return metadata, body

def verify_plan(
    head: str,
    changed: set[str],
    reasons: list[str],
) -> None:
    phase("Plan 문서 검증")

    for path in sorted(changed):
        if not path.startswith(PLAN_DIR):
            continue

        if not path.endswith(".md"):
            continue

        if Path(path).name == "README.md":
            continue

        content = read_regular_file(head, path)

        if content is None or not content.strip():
            continue

        info(f"Plan 문서 확인: {path}")
        return

    reasons.append("신규 또는 수정된 Plan 기록이 없습니다.")

def verify_solution(
    path: str,
    head: str,
    targets: set[int],
    changed: set[str],
    pr_number: int,
    reasons: list[str],
) -> int | None:
    content = read_regular_file(head, path)

    if content is None:
        reasons.append(f"{path}: 유효한 일반 파일이 아닙니다.")
        return None

    try:
        metadata, body = read_frontmatter(content)
    except (ValueError, yaml.YAMLError) as exc:
        reasons.append(f"{path}: {exc}")
        return None

    issue = issue_number(metadata.get("issue"))

    if issue is None:
        reasons.append(f"{path}: 유효한 issue 번호가 없습니다.")
        return None

    if issue not in targets:
        info(f"관련 없는 Solution 제외: {path} (#{issue})")
        return None

    info(f"Solution 검증: {path}")

    failures = []

    pr = issue_number(metadata.get("pr"))

    if pr is None or pr != pr_number:
        failures.append("pr이 현재 PR 번호와 일치하지 않습니다.")

    if not valid_string(metadata.get("title")):
        failures.append("title 누락")

    if not valid_string_list(metadata.get("tags")):
        failures.append("tags는 비어 있지 않은 문자열 배열이어야 합니다.")

    if not body.strip():
        failures.append("Solution 본문이 비어 있습니다.")

    category = metadata.get("category")

    relative = path.removeprefix(SOLUTION_DIR)
    parts = relative.split("/")

    if not isinstance(category, str) or category not in ALLOWED_CATEGORIES:
        failures.append("허용되지 않은 category")

    elif len(parts) != 2 or parts[0] != category:
        failures.append("category와 문서 경로 불일치")

    applied = metadata.get("applied_to")

    if not valid_string_list(applied):
        failures.append("applied_to는 비어 있지 않은 문자열 배열이어야 합니다.")

    else:
        for target in applied:
            if not APPLIED_PATTERN.fullmatch(target):
                failures.append(f"허용되지 않은 applied_to 경로: {target}")
                continue

            if target not in changed:
                failures.append(f"PR에서 갱신되지 않은 규칙: {target}")
                continue

            rule = read_regular_file(head, target)

            if rule is None or not rule.strip():
                failures.append(f"유효하지 않은 규칙 파일: {target}")
                continue

            info(f"규칙 반영 확인: {target}")

    if failures:
        reasons.extend(
            f"{path}: {failure}"
            for failure in failures
        )

        return None

        print(f"✅ Issue #{issue} Solution 검증 완료")
    return issue

def verify_solutions(
    head: str,
    targets: set[int],
    changed: set[str],
    pr_number: int,
    reasons: list[str],
) -> None:
    phase("Solution 문서 검증")

    verified = set()

    for path in sorted(changed):
        if not path.startswith(SOLUTION_DIR):
            continue

        if not path.endswith(".md"):
            continue

        if Path(path).name == "README.md":
            continue

        issue = verify_solution(
            path,
            head,
            targets,
            changed,
            pr_number,
            reasons,
        )

        if issue is not None:
            verified.add(issue)

    for issue in sorted(targets - verified):
        reasons.append(
            f"Issue #{issue}에 대한 유효한 Solution 기록이 없습니다."
        )

def append_output(name: str, value: str) -> None:
    path = os.environ.get("GITHUB_OUTPUT")

    if path:
        with open(path, "a", encoding="utf-8") as output:
            output.write(f"{name}={value}\n")

def finish(
    result: str,
    pr_number: int,
    targets: set[int],
    reasons: list[str],
) -> int:
    phase("Compound Engineering 검증 결과")

    append_output("result", result)

    summary = [
        f"## Compound Engineering 검증 결과: {result}",
        "",
        f"- PR: #{pr_number}",
        "- 대상 Issue: "
        + (", ".join(f"#{number}" for number in sorted(targets)) or "없음"),
        ]

    if reasons:
        summary.extend(["", "### 미충족 항목"])

        for reason in reasons:
            summary.append(f"- {reason}")
            error(reason)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")

    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as output:
            output.write("\n".join(summary) + "\n")

    if result == "pass":
        print("✅ Compound Engineering 검증 통과")
    elif result == "not-applicable":
        warn("Compound Engineering 검증 대상 없음")

    else:
        error("Compound Engineering 검증 실패")

    return 0

def main() -> int:
    try:
        phase("검증 환경 확인")

        required_env("GH_TOKEN")

        repo = required_env("REPO")
        base = required_env("BASE_SHA")
        head = required_env("HEAD_SHA")

        pr_number = issue_number(required_env("PR_NUMBER"))

        if not REPO_PATTERN.fullmatch(repo):
            raise ValueError("유효하지 않은 저장소 이름입니다.")

        if pr_number is None:
            raise ValueError("유효하지 않은 PR 번호입니다.")

        if not SHA_PATTERN.fullmatch(base):
            raise ValueError("유효하지 않은 BASE SHA입니다.")

        if not SHA_PATTERN.fullmatch(head):
            raise ValueError("유효하지 않은 HEAD SHA입니다.")

        git("cat-file", "-e", f"{base}^{{commit}}")
        git("cat-file", "-e", f"{head}^{{commit}}")

        info(f"저장소: {repo}")
        info(f"PR: #{pr_number}")
        info(f"BASE SHA: {base}")
        info(f"HEAD SHA: {head}")

        targets = collect_closing_issues(repo, pr_number)

        if not targets:
            return finish(
                "not-applicable",
                pr_number,
                targets,
                [],
            )

        changed = collect_changed_files(base, head)

        reasons = []

        verify_plan(head, changed, reasons)

        verify_solutions(
            head,
            targets,
            changed,
            pr_number,
            reasons,
        )

        result = "fail" if reasons else "pass"

        return finish(
            result,
            pr_number,
            targets,
            reasons,
        )

    except (
            OSError,
            ValueError,
            KeyError,
            TypeError,
            subprocess.SubprocessError,
    ) as exc:
        error(f"Compound 검증 실행 실패: {exc}")
        return 1

if __name__ == "__main__":
    sys.exit(main())
