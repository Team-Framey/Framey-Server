# COMPOUND_ENGINEERING
> 작성일: 2026.11.16 <br>
> 작성자: [@young0311](https://github.com/young0311) <br>
> 현행화: 2026.12.20 — Compound 기록 생성 및 검증 자동화 기준 <br>

Compound Engineering으로 해결한 문제를 기록하고 재사용하기 위한 규칙이다.
Plan 단계에서 기존 Solution을 조회하고, 해결 과정에서 얻은 지식을 기록하여 이후 개발과 Claude 사후 검증에 활용한다.

## 파일 위치

- Plan: `docs/claude-review-docs/plans/{slug}.md`
- Solution: `docs/claude-review-docs/solutions/{category}/{slug}.md`

`slug`는 영문 kebab-case로 작성한다.

`category`는 다음 중 하나이며, 파일이 위치한 폴더 이름과 일치해야 한다.

- `architecture`
- `domain`
- `api`
- `persistence`
- `event`
- `test`
- `infrastructure`
- `security`

## Plan 기록

작업을 시작하기 전에 기존 Solution을 검색하고 관련 지식을 계획에 반영한다.

### 권장 구성

1. 문제 및 작업 배경
2. 기존 Solution 및 관련 규칙
3. 해결 방향과 선택 이유
4. 변경 범위
5. 검증 계획

참고한 Solution이 있다면 해당 문서의 경로를 기록한다.

## Solution 기록

`claude-review` Issue를 해결하는 PR은 해결 대상 Issue마다 유효한 Solution을 작성해야 한다.

동일한 Issue의 기존 Solution이 있다면 중복 생성하지 않고 기존 기록을 보완한다.

### 필수 frontmatter

파일의 첫 줄은 `---`이어야 하며, 다음 `---` 사이에 유효한 YAML을 작성한다.

```yaml
---
title: MemberService 트랜잭션 경계 정리
category: persistence
tags: [transaction, member]
issue: 42
pr: 57
applied_to:
  - CLAUDE.md
  - .claude/skills/persistence/SKILL.md
---
```

| 필드 | 자료형 | 조건 |
| --- | --- | --- |
| `title` | 문자열 | 비어 있지 않은 문제 또는 해결 내용 |
| `category` | 문자열 | 허용된 분류이며 폴더 이름과 일치 |
| `tags` | 문자열 배열 | 하나 이상의 비어 있지 않은 태그 |
| `issue` | 양의 정수 | PR이 해결하는 `claude-review` Issue 번호 |
| `pr` | 양의 정수 | 현재 PR 번호 |
| `applied_to` | 문자열 배열 | 같은 PR에서 실제로 변경한 규칙 파일 |

`issue`는 PR 본문의 `Closes`, `Fixes`, `Resolves` 등으로 연결한 해결 대상 Issue와 일치해야 한다.

기존 Solution을 현재 Issue의 해결 기록으로 보완하는 경우 `pr`은 현재 PR 번호로 갱신한다.

### 본문 권장 구성

1. 증상 및 문제
2. 원인과 근거 코드
3. 해결 방법과 선택 이유
4. 재발 방지 규칙 및 반영 위치

코드에서 확인되지 않은 추측이나 자리표시자는 기록하지 않는다.

## 지식 승격

재사용 가능한 지식은 Solution에만 남기지 않고 관련 규칙 파일에 반영한다.

- 프로젝트 공통 규칙: `CLAUDE.md`
- 계층 및 도메인별 규칙: `.claude/skills/{skill}/SKILL.md`

이미 존재하는 규칙은 중복 작성하지 않고 기존 내용을 보강한다.

오타나 단순 누락과 같은 일회성 문제는 일반 규칙으로 승격하지 않는다.
이 경우 관련 규칙을 보강하거나 Solution을 참조하는 경로를 추가한다.

`applied_to`에는 실제로 변경한 규칙 파일만 작성한다.

- 하나 이상의 경로가 필요하다.
- 작성한 모든 파일은 같은 PR에서 변경되어야 한다.
- `CLAUDE.md` 또는 `.claude/skills/{skill}/SKILL.md`만 허용한다.
- `.claude/commands/*.md` 변경만으로는 요건을 충족하지 않는다.
- 검증 통과만을 위한 의미 없는 변경은 허용하지 않는다.

## 작성 방법

직접 작성하거나 PR 댓글에 다음 명령을 남겨 Claude에게 작성을 요청한다.

```text
@claude compound
```

### 자동 생성 조건

- 같은 저장소의 `dev` 대상 열린 PR
- 저장소 Write 이상의 권한을 가진 요청자
- `claude-review` 라벨이 있는 해결 대상 Issue 연결

### 자동 생성 흐름

1. 요청자 권한 및 PR 상태 검증
2. BASE 및 HEAD SHA 확정
3. PR diff, 해결 대상 Issue 및 기록 규칙 수집
4. Claude를 통한 Plan, Solution 및 관련 규칙 작성
5. 생성된 변경 파일 수집 및 허용 경로 검증
6. 로컬 커밋 생성 및 Compound 기록 검증
7. BASE 및 HEAD SHA 재확인
8. 검증된 커밋을 PR 브랜치에 Push
9. 실행 결과 및 요약 게시

검증을 통과하지 못한 커밋은 Push하지 않는다.

기록 생성 중 BASE 또는 HEAD SHA가 변경된 것이 확인되면 결과를 반영하지 않는다.

Claude가 작성한 문서와 규칙 변경은 반드시 개발자가 검토한다.

## Claude Compound 수정 가능 경로

- `docs/claude-review-docs/plans/**/*.md`
- `docs/claude-review-docs/solutions/{category}/{slug}.md`
- `CLAUDE.md`
- `.claude/skills/{skill}/SKILL.md`
- `.claude/commands/*.md`

`.claude/commands/*.md`는 commands 디렉터리 바로 아래의 Markdown 파일만 허용한다.

`.compound-context/summary.md`는 실행 요약용이며 커밋하지 않는다.

### 자동 생성 변경 제한

- 허용 경로 밖의 파일 수정 금지
- 기존 파일 삭제 금지
- 심볼릭 링크 생성 및 사용 금지
- 소스 코드, 테스트, CI 설정 변경 금지
- `.claude/reviews/.gitkeep` 수정 및 삭제 금지

허용되지 않은 변경이 발견되면 생성한 변경 사항 전체를 반영하지 않는다.

자동 생성 결과에는 다음 제한을 적용한다.

| 항목 | 제한 |
| --- | --- |
| 변경 파일 수 | 최대 100개 |
| 개별 파일 크기 | 최대 1 MiB |
| 전체 파일 크기 | 최대 10 MiB |

위 변경 제한과 크기 제한은 Claude Compound 자동 생성 결과에 적용한다.

## Compound 검증 기준

검증 대상은 PR이 해결하는 `claude-review` Issue이다.

### Plan

- 신규 또는 수정된 Plan 기록이 하나 이상 존재해야 한다.
- README, 빈 문서 및 심볼릭 링크는 인정하지 않는다.

### Solution

- 해결 대상 Issue마다 유효한 Solution이 존재해야 한다.
- 필수 frontmatter를 충족해야 한다.
- `category`와 파일 경로가 일치해야 한다.
- `issue`와 `pr`이 검증 대상과 일치해야 한다.
- `applied_to`에 명시한 모든 규칙 파일이 같은 PR에서 변경되어야 한다.
- 심볼릭 링크는 인정하지 않는다.

현재 해결 대상과 관계없는 기존 Solution은 해결 증빙으로 인정하지 않는다.

### 변경 파일

변경 파일은 BASE와 HEAD의 Merge Base를 기준으로 수집한다.

- 신규 또는 수정된 파일을 증빙으로 인정한다.
- 삭제된 파일은 인정하지 않는다.
- 파일 유형이 변경된 파일은 인정하지 않는다.
- 내용 변경을 동반한 파일 이동은 인정한다.
- 문서 영역 내부에서 내용 변경 없이 이동한 파일은 인정하지 않는다.
- 문서 영역 밖에서 Plan 또는 Solution 경로로 이동한 파일은 신규 기록으로 인정한다.

문서 영역은 다음 경로를 기준으로 한다.

- `docs/`
- `claude-review-docs/`
- `guide-docs/`
- `.claude/`

### 검증 기준의 신뢰성

검증 스크립트는 PR에서 변경한 파일이 아닌 BASE 커밋의 스크립트를 사용한다.

검증 스크립트와 Workflow 자체의 변경은 개발자가 별도로 검토한다.

자동 검증은 기록의 형식, 해결 대상 Issue와의 연결 및 규칙 파일 변경 여부를 확인한다.

다음 항목은 개발자가 직접 검토해야 한다.

- 실제 문제 해결 여부
- 원인 분석과 근거 코드의 정확성
- 해결 방법의 적절성
- 승격한 규칙의 재사용 가능성
- 기존 규칙과의 중복 및 충돌 여부

## Compound Badge

Compound Badge Workflow가 PR 변경 시 기록을 검증하고 배지를 관리한다.

| 결과 | 의미 | 배지 |
| --- | --- | --- |
| `pass` | 모든 자동 검증 기준 충족 | 적용 |
| `fail` | 검증 기준 미충족 | 제거 |
| `not-applicable` | 해결 대상 Claude Review Issue 없음 | 제거 |

`fail`이면 Compound Badge Workflow가 실패한다.

GitHub API 호출 실패, Git 명령 실패, 검증기 실행 오류 등으로 검증을 완료하지 못한 경우 정상적인 검증 결과로 처리하지 않는다.

시스템 오류 발생 시 Workflow는 실패하며, 배지 갱신까지 완료되지 않았을 수 있다.

배지는 Compound 기록의 자동 검증 결과를 나타내며, 코드 품질이나 문제 해결의 정확성을 보증하지 않는다.

PR 병합을 차단하려면 PR HEAD에 연결되는 필수 상태 검사와 Ruleset을 별도로 구성해야 한다.

## 관련 파일

| 파일 | 역할 |
| --- | --- |
| `.claude/skills/compound-knowledge/SKILL.md` | 작업 전후 지식 재사용 및 기록 규칙 |
| `CLAUDE.md` | 프로젝트 공통 규칙 및 Compound Engineering 흐름 |
| `.github/workflows/ai-compound.yml` | Claude 기록 생성 및 검증 후 반영 |
| `.github/workflows/ai-compound-badge.yml` | PR 기록 검증 및 배지 관리 |
| `.github/scripts/ai/compound/compound-changes.py` | 변경 파일 수집 |
| `.github/scripts/ai/compound/compound-artifact.py` | 생성 파일 수집 및 검증 |
| `.github/scripts/ai/compound/verify-compound.sh` | 기록 검증 진입점 |
| `.github/scripts/ai/compound/verify-compound.py` | 기록 및 frontmatter 검증 |
| `.github/scripts/ai/compound/update-compound-badge.sh` | 배지 갱신 진입점 |
| `.github/scripts/ai/compound/update-compound-badge.py` | PR 본문 배지 관리 |
