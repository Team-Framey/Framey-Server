# PR #11 검증 보고서

## 기본 정보

- **PR 번호**: 11
- **분석 대상 SHA**: e8e9e6d7bd246456b743c4f34eb8c11ad170b098
- **분석 일시**: 2026-12-08
- **변경 파일 수**: 114개
- **분석 대상**: feat/FBE-24-event-driven-communication 브랜치

## 변경 요약

이 PR은 Framey 프로젝트에 **이벤트 기반 비동기 통신 아키텍처**를 도입하는 대규모 변경입니다.

### 주요 추가 사항

1. **`framey-common/framey-messaging` 모듈**: RabbitMQ 기반 Transactional Outbox 패턴 구현
   - `OutboxEvent` Entity: 이벤트 저장소 모델
   - `OutboxRecorder`, `OutboxPublisher`, `OutboxRelay`, `OutboxCleaner` 서비스
   - 메시지 발행, 재시도, 정리 로직

2. **`framey-application/member-service`**: 첫 번째 이벤트 발행 서비스
   - `Member` Entity와 도메인 모델
   - `MemberEventPublisher` Port와 `OutboxMemberEventPublisher` Adapter
   - `MemberCreatedPayload` 이벤트 DTO

3. **`framey-application/archive-service`, `collage-service`**: 초기 아키텍처 설정
   - `TeamArchitectureRulesTest` ArchUnit 테스트 추가

4. **문서 및 CI/CD**:
   - 상세한 `CLAUDE.md` 아키텍처 문서
   - `.claude/skills/` 디렉터리: API 설계, 도메인 설계, 서비스 간 통신 skill
   - `claude-architecture-review.yaml` 워크플로우: 병합 후 아키텍처 자동 검증
   - `.claude/commands/pr-verify.md`: 아키텍처 검증 지침

## 영향 범위

### 직접 영향 받는 모듈
- **framey-common/framey-messaging**: 새로 추가 (공유 모듈)
- **framey-application/member-service**: 이벤트 발행 기능 추가
- **framey-common/framey-web**: ErrorCode 인터페이스 위치 변경 참조
- **framey-common/framey-jpa**: BaseEntity 의존 (Outbox 테이블)

### 서비스 간 의존성
- 서비스 간 직접 의존은 여전히 금지됨
- 모든 통신은 HTTP 또는 RabbitMQ 이벤트 기반

### 배포 영향
- `framey-common/**` 변경으로 member/collage/archive 3개 앱 모두 재배포 필요
- RabbitMQ 의존성 추가 (dev 배포 시 RabbitMQ 필수)

## 발견된 문제

### 1. 이벤트 발행 시점의 예외 처리 (대상: member-service)

**심각도**: major  
**분류**: architecture  
**파일**: `framey-application/member-service/src/main/java/framey/member/infrastructure/event/dto/MemberCreatedPayload.java:22-25`

**문제**:
```java
public static MemberCreatedPayload from(final Member member, final Instant occurredAt) {
    if (member.getMemberId() == null) {
        throw new BusinessException(MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED);
    }
    // ...
}
```

CLAUDE.md 오류 처리 규칙에 따르면:
> 클라이언트 요청과 무관한 서버 내부 오류(불변식 위반, 직렬화 실패 등)에는 `BusinessException`을 쓰지 않는다 — 400으로 응답되기 때문이다.

이벤트 발행 시점의 `getMemberId() == null` 체크는 저장되지 않은 Member 엔티티에 대한 불변식 위반입니다. 이는 클라이언트 입력이 아닌 애플리케이션 로직 오류이므로 500 오류여야 합니다.

**근거**:
- 이벤트는 Service에서 `repository.save()` 직후에 발행되므로, `getMemberId()`가 null인 상황은 프로그래밍 오류
- 클라이언트 요청과 무관한 서버 내부 오류로 분류됨
- 현재 `BusinessException(400)`으로 응답되면 클라이언트가 요청을 고쳐야 한다는 오류 신호를 받게 됨

**개선안**:
1. `IllegalStateException`으로 변경하여 500 오류 반환
2. 또는 별도의 `ApplicationException` 타입 정의 (공통 모듈 수정 필요)

**수정 방향**:
```java
if (member.getMemberId() == null) {
    throw new IllegalStateException("저장되지 않은 회원의 생성 이벤트는 발행할 수 없습니다");
}
```

### 2. SonarCloud S2583 이슈 (이미 해결됨)

**상태**: FIXED/CLOSED  
**파일**: `framey-common/framey-messaging/src/main/java/framey/messaging/application/service/OutboxPublisher.java:32`

**문제**: `Objects.requireNonNull()` 호출이 불필요한 null 체크 로직
```java
final Optional<ClaimedOutboxMessage> claimed = Objects.requireNonNull(
    transaction.execute(status -> claim(outboxId)),
    "Outbox claim transaction must return Optional, not null"
);
```

`transaction.execute()`가 항상 non-null `Optional`을 반환하므로 null 체크가 불필요합니다.

**상태**: SonarCloud에서 FIXED로 표시됨 (PR 작성 과정에서 개선됨)

## 아키텍처 검증

### 긍정적인 측면

1. **메시징 모듈 독립성 ✓**
   - `MessagingArchitectureTest`에서 `framey.messaging`이 개별 서비스에 독립적임을 검증
   - Application이 Infrastructure에 의존하지 않음

2. **계층 분리 ✓**
   - Domain → Application → Infrastructure 계층 구조 명확
   - Port/Adapter 패턴 올바르게 적용

3. **Outbox 패턴 구현 ✓**
   - 3단계 발행 프로세스 (선점 → 발행 → 반영) 정확
   - at-least-once 보장
   - 타임아웃 및 재시도 로직 구현
   - 지수 백오프(5초→5분) 사용

4. **트랜잭션 경계 ✓**
   - `OutboxRecorder`는 `PROPAGATION.MANDATORY` 사용
   - `OutboxPublisher`는 `REQUIRES_NEW` 트랜잭션 분리
   - 커밋 후 이벤트 발행 패턴 (`@TransactionalEventListener`)

5. **스레드 안전성 ✓**
   - `OutboxAfterCommitListener`가 전용 스레드풀 소유
   - `@Async` 미사용으로 Boot 기본 설정 간섭 방지
   - 종료 시 graceful shutdown 처리

6. **문서화 ✓**
   - `CLAUDE.md`의 "Messaging Module Layout"에서 모든 컴포넌트 상세 설명
   - 발행 3단계, 재시도 정책, 메시지 계약 명시

### 아키텍처 규칙 준수

**ArchUnit 테스트**:
- `MessagingArchitectureTest`: 메시징 모듈 독립성 검증
- `TeamArchitectureRulesTest` (member): 서비스 의존성 규칙 검증
- 작성된 규칙: 서비스 간 의존 금지, Controller 계층 분리, Entity 비노출

**서비스 간 통신**:
- member-service는 HTTP/RabbitMQ 계약만으로 타 서비스와 통신
- 도메인 Event DTO가 각 서비스 내부에서 관리됨
- 메시지 계약 (exchange, routing key, 헤더) 정의됨

### 향후 구현 대기 사항

**아직 구현되지 않은 기능** (예상대로):
1. 회원 생성 Service에서 `publishMemberCreated()` 호출 연결
2. archive-service, collage-service의 이벤트 구독자 구현
3. `processed_event` 멱등 처리 테이블 및 Handler

## 테스트 커버리지

**추가된 테스트**:
- `OutboxEventTest`: 도메인 모델 테스트
- `OutboxPublisherTest`: 발행 로직 테스트
- `OutboxRelayTest`: 재시도 로직 테스트
- `OutboxCleanerTest`: 정리 로직 테스트
- `RabbitMessagePublisherTest`: RabbitMQ 발행 어댑터
- `MessagingArchitectureTest`: 아키텍처 규칙
- `MemberCreatedOutboxIntegrationTest`: 통합 테스트
- `OutboxMemberEventPublisherTest`: 이벤트 발행 adapter
- `OutboxRelayIntegrationTest`: 재시도 통합 테스트
- 도메인 테스트: `MemberTest`, `NicknameGeneratorTest`

## 코드 품질

**Checkstyle**: 모든 파일이 Naver checkstyle 규칙 준수

**SonarCloud**: 
- 상태: ok
- 지적된 이슈 1개 (S2583) - FIXED/CLOSED
- Quality Gate: 통과

**CodeRabbit**: 
- 대상 파일 수 초과로 자동 리뷰 미수행
- 대신 개별 협업으로 품질 보증

## 참고 자료

### CLAUDE.md 관련 섹션
- Architecture → Messaging Module Layout (line 159-171)
- Architecture Rules (ArchUnit) (line 74-88)
- Event Rules (line 134-149)
- Error Handling (line 173-178)
- Database Migration (Flyway) (line 99-107)

### 관련 Skill 파일
- `.claude/skills/inter-service-communication/SKILL.md`: 서비스 간 통신 계약
- `.claude/skills/api-design/SKILL.md`: API 설계 규칙
- `.claude/skills/domain-design/SKILL.md`: 도메인 모델 설계

### GitHub 이슈
- #10: 아키텍처 분석 입력 SHA 고정 (해결됨)

## 종합 평가

이 PR은 **이벤트 기반 아키텍처의 견고한 기초**를 구축합니다:

✅ **긍정적 측면**:
- Transactional Outbox 패턴의 정확한 구현
- 명확한 계층 분리와 의존성 관리
- 포괄적인 문서화
- 아키텍처 규칙 자동 검증

⚠️ **개선 필요**:
- 이벤트 발행 시점의 예외 처리 타입 (BusinessException → IllegalStateException)

🔄 **향후 작업**:
- 회원 가입 Service에서 이벤트 발행 호출
- 구독자 서비스 구현

---

**검증 결과**: 대체로 양호. 발견된 1개 주요 이슈 해결 권장.
