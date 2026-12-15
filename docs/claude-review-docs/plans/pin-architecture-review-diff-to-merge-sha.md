# Plan: Claude 아키텍처 분석 입력을 병합 커밋 SHA로 고정

- Issue: #10 (`claude-review`, 발견 PR #8, 심각도 major)
- PR: #11
- 참고한 기존 기록: 없음 (`docs/claude-review-docs/solutions/`에 같은 category 기록이 아직 없다)

## 문제

`.github/workflows/claude-architecture-review.yaml`은 `merge_commit_sha`(`MERGE_SHA`)를 체크아웃하지만,
분석 입력인 diff와 변경 파일 목록은 `gh pr diff "$PR_NUMBER"`와 `gh api repos/$REPO/pulls/$PR_NUMBER/files`로 가져왔다.
두 API는 호출 시점의 PR head 기준이므로, 체크아웃 이후 새 push가 도착하면 소스는 H0(병합 커밋), diff는 H1을 설명하게 된다.

## 선택한 해결 방향

Issue의 두 가지 방법을 함께 적용해 입력 전체를 같은 SHA 범위로 고정한다.

1. 체크아웃된 `HEAD`가 `MERGE_SHA`와 같은지 먼저 검사하고, 다르면 실패시킨다.
2. 비교 기준을 이벤트의 `BASE_SHA`가 아니라 `MERGE_SHA^1`(`ANALYSIS_BASE_SHA`)로 잡는다.
3. diff는 `git diff "$ANALYSIS_BASE_SHA" "$MERGE_SHA"`로 만든다.
4. 변경 파일 목록은 `repos/$REPO/compare/${ANALYSIS_BASE_SHA}...${MERGE_SHA}`의 `.files`로 가져오고, JSON 배열인지 검증한다.

## 변경 범위

- `.github/workflows/claude-architecture-review.yaml`의 `PR Changes` 단계
- 재발 방지 규칙을 `CLAUDE.md`의 "Claude Architecture Review" 섹션에 반영

## 확인 필요

- 병합 후 실제 워크플로 실행에서 "분석 대상 SHA"와 diff 범위가 일치하는지는 아직 확인하지 않았다.
- `MERGE_SHA^1`은 merge commit 또는 squash 병합을 전제로 한다. rebase 병합을 쓰면 `merge_commit_sha`가 마지막 커밋이라 diff 범위가 달라질 수 있다.
