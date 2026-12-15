---
title: Claude 아키텍처 분석 입력을 병합 커밋 SHA로 고정
category: infrastructure
tags: [github-actions, claude-review, sha, diff]
issue: 10
pr: 11
applied_to:
  - CLAUDE.md
---

# Claude 아키텍처 분석 입력을 병합 커밋 SHA로 고정

## 증상

Claude 아키텍처 분석에서 체크아웃된 소스와 분석에 쓴 diff가 서로 다른 시점을 가리킬 수 있었다.
체크아웃은 병합 커밋 H0인데 diff는 그 뒤에 도착한 push H1을 설명하는 식이다.
보고서의 "분석 대상 SHA"와 실제 diff 범위가 어긋날 수 있다. 프로덕션에는 영향이 없고 CI 분석 메타데이터만 영향을 받는다.

## 원인

`.github/workflows/claude-architecture-review.yaml`의 `PR Changes` 단계가 입력을 두 가지 방식으로 가져왔다.

- 소스: `actions/checkout`의 `ref: ${{ env.MERGE_SHA }}`로 병합 커밋에 고정
- diff와 변경 파일: `gh pr diff "$PR_NUMBER"`, `gh api "repos/$REPO/pulls/$PR_NUMBER/files"`

PR 번호만으로 조회하는 두 API는 호출 시점의 PR head를 기준으로 결과를 만든다. 그래서 소스는 고정되어 있어도 diff는 고정되지 않았다.

## 해결

- 체크아웃된 `HEAD`가 `MERGE_SHA`와 다르면 `::error::`로 실패시킨다.
- `ANALYSIS_BASE_SHA=$(git rev-parse "${MERGE_SHA}^1")`를 비교 기준으로 쓴다.
- diff는 `git diff "$ANALYSIS_BASE_SHA" "$MERGE_SHA"`로 생성한다.
- 변경 파일 목록은 `compare/${ANALYSIS_BASE_SHA}...${MERGE_SHA}`의 `.files`로 가져오고, `jq -e 'type == "array"'`로 형식을 검증한다.

## 재발 방지

- 분석 입력(소스, diff, 변경 파일 목록)은 모두 `merge_commit_sha` 기준으로 고정한다. 규칙은 `CLAUDE.md`의 "Claude Architecture Review" → "분석 기준"에 반영했다.
- PR 번호만으로 diff나 파일 목록을 조회하는 API(`gh pr diff`, `pulls/N/files`)는 분석 입력에 쓰지 않는다.
- 확인 필요: 병합 후 실제 실행에서 분석 대상 SHA와 diff 범위가 일치하는지, 그리고 rebase 병합에서 `MERGE_SHA^1`이 의도한 기준이 되는지는 검증하지 않았다.
