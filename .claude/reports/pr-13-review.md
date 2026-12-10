# PR #13 검증 보고서

## 기본 정보

- **PR 번호**: 13
- **분석 대상 SHA**: 99e232b7a6c5b5611c403536406e3f3a38345307
- **분석 일시**: 2026-12-10
- **제목**: [NO-ISSUE] 공통 예외 처리 및 Outbox 메시징 구조 개선

## 변경 요약

### #12 범위 내 변경 (핵심)

이 PR은 Issue #12 "이벤트 발행 시점 예외는 500 오류로 처리"의 수정을 포함합니다:

1. **`InternalException` 추가** (`framey-common/framey-web`)
   - 서버 내부 결함을 나타내기 위한 새로운 예외 타입
   - `ErrorCode`를 받아 에러 추적 가능

2. **`CommonExceptionHandler` 확장**
   - `InternalException` 처리 추가
   - ERROR 로그 기록 후 `CM-003` 500 응답

3. **`MemberCreatedPayload` 검증 개선**
   - Compact constructor에서 `memberId == null` 불변식 검증
   - `BusinessException` 대신 `InternalException` 사용

4. **테스트 및 문서**
   - `MemberCreatedPayloadTest`: 저장되지 않은 회원 오류 검증
   - `CommonExceptionHandlerTest`: InternalException → 500 응답 검증
   - CLAUDE.md, 스킬 문서 업데이트

### #12 범위 초과 변경 (CodeRabbit 지적)

다음 변경은 Issue #12 요구사항과 직접 관련이 없습니다:

#### (a) Transactional Outbox 리팩터링
- `MessagingAutoConfiguration` 분해
- `config/outbox/*`, `config/rabbit/*` 세부 구조 추가
- `OutboxExecutorConfiguration`, `OutboxSchedulingConfiguration`, `OutboxTransactionConfiguration` 신규
- `OutboxPublisher`, `OutboxCleaner` 메서드 시그니처 변경
- 설정 키 변경 (`framey.outbox.*` → `framey.messaging.outbox.*`)

#### (b) 로깅 및 추적 변경
- `TraceIdFilter`: 우선순위 설정, 헤더 검증 강화
- `BackgroundTraceId`, `MdcTaskDecorator` 신규 추가
- `logback-spring.xml` 로거 레벨 변경

#### (c) 배포 스크립트 및 인프라
- `deploy-dev.sh`: 환경변수 처리, RabbitMQ 계정 검증 추가
- 서비스별 YAML 구조 통일 (application-local.yaml, application-dev.yaml 등)
- `build.gradle`: 테스트 환경변수 주입 로직 추가

#### (d) 문서 정비
- CLAUDE.md: 광범위한 구조·내용 개선
- README.md: 프로필, 아키텍처 설명 추가
- 여러 스킬 문서 업데이트

## 영향 범위

### 직접 영향 (변경된 서비스)

- **framey-common/framey-web**: 예외 처리 확장
- **framey-common/framey-messaging**: 설정 및 구조 변경
- **member-service**: 이벤트 DTO 검증 변경
- **collage-service, archive-service**: YAML 설정 통일

### 간접 영향

- 모든 서비스의 테스트 실행 환경 (새 build.gradle 환경변수)
- 개발 배포 프로세스 (deploy-dev.sh 변경)
- Outbox 메시징 사용처 (스케줄러 설정 키 변경)

## 발견된 문제

### 1. 범위 초과 변경 (Severity: major)

**요약**: PR의 작업 범위가 Issue #12 해결을 넘어선 광범위한 리팩터링 포함

**근거**:
- CodeRabbit "Out of Scope Changes check" FAIL
- #12 요구사항: "저장되지 않은 회원의 이벤트 발행 예외를 500으로 처리"
- 현재 PR: Outbox 리팩터링, 로깅 변경, 배포 스크립트, YAML 통일, 문서 정비 포함

**영향**:
- 리뷰 복잡도 증가 (67개 파일 변경)
- 각 변경의 필요성 판단 어려움
- 회귀 테스트 범위 확대
- 배포 위험도 증가

**수정 방향**:
1. 현재 PR에서 범위 초과 변경 제거
2. 별도 PR로 분리:
   - **PR#A**: Transactional Outbox 리팩터링 (설정, service, 스케줄러)
   - **PR#B**: 로깅 및 트레이싱 개선 (TraceIdFilter, BackgroundTraceId 등)
   - **PR#C**: 배포 인프라 개선 (deploy-dev.sh, 환경변수)
   - **PR#D**: 개발 환경 통일 (YAML, build.gradle)
   - **PR#E**: 문서 정비 및 아키텍처 설명
3. 현재 PR #13은 #12 핵심만 유지:
   - `InternalException`, `CommonExceptionHandler`, `MemberCreatedPayload` 변경
   - 관련 테스트 및 최소한의 문서 업데이트

### 2. 설정 키 변경의 영향 (Severity: major)

**요약**: `framey.outbox.*` → `framey.messaging.outbox.*` 설정 키 변경

**근거**:
- CLAUDE.md 174-175행: 새 키 `framey.messaging.*`
- Outbox 스케줄러 애노테이션이 placeholder를 참조 (`@Scheduled(cron = "${framey.messaging.outbox.relay.fixed-delay}")`)
- 기존 애플리케이션 설정에서 사용하는 키와 불일치 가능

**영향**:
- 기존 환경 변수 또는 설정 파일의 `framey.outbox.*` 무시됨
- 로컬·테스트·dev 환경에서 예기치 않은 기본값 사용
- 배포 후 Outbox 스케줄러 동작 확인 필요

**필요 확인**:
- member-service의 `application*.yaml`에 새 키 명시 여부
- 로컬 테스트 환경에서 기본값이 의도한 동작과 일치하는지

## 개선안

### 1단계: PR 범위 정리

현재 PR #13을 다음과 같이 정리해야 합니다:

**유지할 변경** (Issue #12 직접 관련):
- `framey-web`: `InternalException.java`, `CommonExceptionHandler` 추가 처리
- `member-service`: `MemberCreatedPayload.java` 검증 변경
- 테스트: `MemberCreatedPayloadTest`, `CommonExceptionHandlerTest`
- 문서: CLAUDE.md Error Handling 섹션, `api-design` 스킬, `add-error-code` 명령 업데이트

**제거할 변경** (별도 PR로 분리):
- Outbox 모듈 리팩터링 (57개 파일)
- TraceIdFilter 및 로깅 (5개 파일)
- deploy-dev.sh 환경변수 (1개 파일)
- YAML 구조 통일 (8개 파일)
- 광범위한 문서 정비

### 2단계: 설정 키 일관성 검증

분리된 Outbox 리팩터링 PR에서 다음을 확인합니다:

```yaml
# member-service/src/main/resources/application.yaml
framey:
  messaging:
    outbox:
      relay:
        initial-delay: 10s
        fixed-delay: 5s
        batch-size: 100
      cleanup:
        # ...
```

## 아키텍처 규칙 준수 현황

### 준수 (변경 범위 내)

✓ **Error Handling**: 비즈니스 오류와 서버 내부 결함 구분
- `InternalException` → 500 (서버 내부 결함)
- `BusinessException` → 400 (클라이언트 요청 오류)

✓ **예외 추적**: `ErrorCode`를 통한 에러 로그 기록
- `CommonExceptionHandler.handleInternalException`: ERROR 로그에 `errorCode` 기록
- 응답에는 도메인 코드와 원인 미노출

✓ **이벤트 DTO 검증**: 불변식을 생성자에서 검증
- `MemberCreatedPayload` compact constructor에서 `memberId == null` 체크
- 호출자 오류는 `InternalException`으로 처리

### 미결정 사항 (범위 초과 변경)

? **설정 구조**: Outbox 리팩터링의 config 패키지 분해가 적절한지
? **로깅 전략**: TraceIdFilter 우선순위 변경이 기존 필터와 충돌하지 않는지
? **배포 안정성**: deploy-dev.sh 환경변수 처리가 CI/CD 흐름과 일치하는지

## 참고

- **Issue #12**: `[CLAUDE-REVIEW] 이벤트 발행 시점 예외는 500 오류로 처리` (closed)
- **CodeRabbit 검토**: "Out of Scope Changes check" FAIL - 범위 초과 변경 명시
- **CLAUDE.md**: Error Handling 섹션 (214-222행), Messaging Module Layout (158-211행)
- **Skills**: `.claude/skills/api-design/SKILL.md` (Exception 섹션), `inter-service-communication/SKILL.md`

## 결론

PR #13은 Issue #12의 핵심 수정(예외 처리, `MemberCreatedPayload` 검증)을 올바르게 구현하고 있으나, **범위 초과 변경으로 인해 리뷰·테스트·배포 복잡도가 불필요하게 증가**하고 있습니다.

**권장 조치**:
1. **현재 PR #13**: #12 관련 변경만 유지 (InternalException, CommonExceptionHandler, MemberCreatedPayload + 테스트)
2. **신규 PR들**: 범위 초과 변경을 별도 PR로 분리하여 순차적으로 검토·병합

이 접근은:
- 각 PR의 목적을 명확히 함
- 리뷰 부담을 경감
- 회귀 추적을 용이하게 함
- 배포 위험을 최소화
