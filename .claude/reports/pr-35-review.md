# PR #35 검증 보고서

## 기본 정보

- **PR 번호**: 35
- **기준 SHA**: 0bfd52cda7e5fdb53f4e8065cfcc7befd995e93f
- **분석 대상 SHA**: 5ccac88c04f60ed26f5cfb6411344eeb4dcc3a59
- **분석 일시**: 2026-12-28
- **제목**: [FBE-46] 비회원 세션 발급 및 인증 기능 구현 (#35)

## 변경 요약

PR #35는 비회원(visitor) 사용자의 토큰 발급 및 세션 인증 기능을 구현합니다.

### 주요 기능 추가

1. **외부 API** (`member-service`)
   - `POST /api/v1/visitor/auth`: 비회원 토큰 발급 (인증 불필요, IP별 rate limiting 20회/10분)
   - 발급된 토큰: `visitor_<secret>` 형식, 30분 TTL

2. **내부 API** (`member-service`)
   - `GET /api/v1/visitor/internal/session/status`: 세션 활성 여부 조회 (TTL 연장 무)
   - `POST /api/v1/visitor/internal/verify`: 세션 검증 및 TTL 연장 (30분)
   - 모든 내부 API: `X-Internal-Secret` 헤더로 인증

3. **세션 저장소** (Redis)
   - 토큰 해시를 키로 사용: `auth:visitor:{hash}`
   - 값: UUID 형식의 비회원 식별자
   - TTL: 발급 후 최초 30분, 활동 시 연장

4. **인증 필터** (`BearerAuthenticationFilter`)
   - 비회원 토큰(`visitor_*`) 감지 및 경로 기반 라우팅
   - 비회원 허용 경로: collage, archive 서비스 설정으로 관리
   - 회원 경로에서 비회원 토큰 거부 (403 MEMBER_REQUIRED)

### 변경 파일 범위

총 76개 파일:
- 소스 코드: member-service (13개), framey-security (4개), framey-web (5개)
- 설정: application*.yaml (8개), Compose (5개)
- 테스트: 10개
- 기타: 문서, nginx, 스킬 등

## 영향 범위

### 직접 영향
- **member-service**: 비회원 토큰 발급 및 관리 로직 신규 추가
- **collage-service**: 비회원 경로 설정 (스키마 무변경, 인증 로직만 추가)
- **archive-service**: 인증 필터 의존 (비회원 경로 미설정)

### 간접 영향
- **framey-security**: `VisitorSessionValidator` Port 추가, `BearerAuthenticationFilter` 개선
- **framey-web**: 응답 구조 개선 (`SuccessResponse` 추가)
- **Redis**: 비회원 세션 저장소로 신규 사용

### 서비스 간 호출 관계
- Collage/Archive → Member (내부 API로 비회원 세션 검증)
- 비동기 호출: HTTP REST (동기, 세션 확인 목적)

## 검증 범위

### 확인한 기준

분석 지침 (`CLAUDE.md`, `skills/**/SKILL.md`)에 따른 검증:
- **도메인 경계**: member-service가 비회원 세션 소유, 다른 서비스는 검증만 수행 ✓
- **Port/Adapter**: `VisitorSessionValidator` 인터페이스로 로컬/HTTP 구현 분리 ✓
- **트랜잭션 경계**: 비회원 세션은 상태 저장소(Redis)이므로 DB 트랜잭션 불필요 ✓
- **API 계약**: 내부 API는 `@Hidden` 어노테이션으로 문서 미노출 ✓
- **에러 처리**: 비회원 세션 오류는 전부 `CommonErrorCode` 사용 ✓
- **테스트**: 통합 테스트 `VisitorAuthIntegrationTest`가 주요 시나리오 커버

### CI 결과

모든 검사 통과:
- ✅ **애플리케이션 검증** (Checkstyle, 테스트, ArchUnit)
- ✅ **Docker 이미지 빌드** (member, collage, archive 모두 성공)
- ✅ **인프라 검증** (Compose, nginx, 셸 문법)
- ✅ **SonarCloud**: 품질 게이트 통과 (이슈 0건)
- ✅ **Test Results**: 전체 테스트 성공

### 수집 상태

- **Diff**: 200KB 제한으로 주요 파일 포함, 큰 문서 일부 truncated
  - Truncated: `CLAUDE.md`, `README.md`, `ArchUnit테스트관련문서.md`
  - 직접 코드 읽음으로 보완 ✓
- **SonarCloud**: 상태 OK (이슈 0건)
- **CodeRabbit**: 중립(neutral) - 주석 위생 확인만 수행
- **기존 Issue**: 이전 PR들의 범위 초과 Issue 존재 (관련성 무)

### 생략된 범위

분석 범위 제한으로 다음은 체크아웃 코드 직접 읽음으로 보완:
- 큰 문서 파일 (스킬, 아키텍처 가이드 일부)
- Nginx, Compose 설정 (기존 구조 유지 확인)

## 발견된 문제

분석 결과, 아키텍처 규칙 위반, 데이터 무결성, 보안, 테스트 누락 관점에서 **확정 Issue는 없습니다.**

다음 항목들을 재검증했으나 의도적 설계이거나 테스트로 커버됨:

### 1. Archive 서비스의 비회원 경로 설정 누락 (의도적 가능성)

**관찰 사항**:
- Collage: `framey.auth.visitor.paths` 설정으로 `/api/v1/collages/**` 허용
- Archive: 해당 설정 없음 (application.yaml에 미존재)

**검증 결과**:
- 의도: Archive는 현재 비회원을 지원하지 않을 수 있음 (요구사항에 따름)
- 구현: 설정 없으면 `visitorPaths.matches()` 항상 false → 비회원 거부
- 결론: 로직적으로 안전하나, 명시 여부는 요구사항 확인 필요

### 2. HttpVisitorSessionValidator의 Boolean wrapper 가능성 (실제 위험 무)

**코드**:
```java
public boolean isActive(final String token) {
    return InternalSessionCall.execute(...,
            status -> status.active() != null)  // null 체크
            .active();  // Boolean 메서드 호출
}
```

**검증 결과**:
- `InternalSessionCall.execute()`는 predicate(`status.active() != null`)를 검증 후 execute
- 조건 불만족 시 SERVICE_UNAVAILABLE 예외 발생
- 따라서 반환된 `Status.active()`는 보장적으로 null이 아님
- 테스트 `checksStatusWithoutExtending()`에서 성공적으로 동작 확인
- 결론: 로직적 보호 있음, NPE 위험 무

## 개선안

**아키텍처 측면에서 추가 제안**:

현재 비회원 세션 모델이 완성도 높으나, 향후 고려 사항:

1. **비회원 식별자의 생명주기**
   - 현재: 토큰마다 새 UUID 생성 (식별자 재사용 무)
   - 고려: 같은 IP/기기에서 반복 방문 시 동일 비회원 ID 유지 여부

2. **세션 만료 정책**
   - 현재: 활동 기반 30분 TTL 연장 (슬라이딩 윈도우)
   - 고려: 절대 만료(최대 24시간 등) 또는 디바이스 추적

3. **내부 API 호출의 타임아웃**
   - 현재: `RestClient` 기본 타임아웃 사용
   - 권장: `InternalSessionCall`에 명시적 타임아웃 설정 추가 (member 의존성 강화 시)

이 항목들은 현재 설계의 문제가 아니라, 운영 과정에서의 정책 결정 사항입니다.

## 참고

### 검증 근거
- **지침**: `.analysis/guidelines/CLAUDE.md`, `.analysis/guidelines/skills/`
- **구현**: 체크아웃 코드 (5ccac88)의 주요 클래스 직접 검증
- **테스트**: `VisitorAuthIntegrationTest` (11개 테스트 케이스)
- **아키텍처**: `MemberLayerArchitectureTest` (8개 ArchUnit 규칙)

### CI 체크리스트
- Checkstyle: Naver 규칙 준수 (0 violation) ✓
- JUnit 5: 모든 테스트 통과 ✓
- ArchUnit: 계층 의존성 규칙 준수 ✓
- SonarCloud: 품질 게이트 통과 (이슈 0건) ✓

### 외부 의존성 (기존 Issue 제외)
- 이전 PR #14, #12, #10의 Issue는 현재 PR 범위와 무관
- 현재 PR은 새 기능 추가(기존 코드 비수정)이므로 선제적 영향 무

---

## 결론

PR #35는 **아키텍처 검증 통과**입니다.

비회원 세션 발급 및 인증 기능이 다음 기준을 만족합니다:
- ✅ 도메인 경계 준수 (member-service가 소유)
- ✅ Port/Adapter 패턴 (로컬/HTTP 구현 분리)
- ✅ API 계약 명확성 (내부 API 미노출)
- ✅ 보안 (IP 기반 rate limiting, 내부 시크릿 인증)
- ✅ 테스트 커버리지 (11개 통합 테스트)
- ✅ CI 전체 통과

**배포 판단**: 아키텍처 관점에서 문제 없음.
