# PR #16 검증 보고서

## 기본 정보

- **PR 번호**: 16
- **제목**: [FBE-30] 회원 도메인 분리 및 공통 기반 정비를 통한 아키텍처·코드 품질 개선
- **분석 대상 SHA**: 481ce2cacd81b44150e1574276121d82bad86350
- **분석 일시**: 2026-12-15
- **대상 브랜치**: dev

## 변경 요약

PR #16은 프로젝트의 아키텍처 기반을 정비하고 회원 도메인을 체계적으로 분리하는 주요 변경사항을 포함합니다.

### 주요 변경 항목

1. **도메인 분리** (회원과 소셜 계정 정보 정규화)
   - `Provider` enum 제거
   - `SocialProvider` enum 신규 추가 (GOOGLE, KAKAO, APPLE)
   - `SocialMember` Entity 신규 추가 (social_members 테이블)
   - Flyway 마이그레이션 `V3__split_social_member.sql` 추가

2. **공통 JPA 기반 정비**
   - `BaseEntity` 추상 엔티티 (createdAt)
   - `BaseAuditEntity` 추상 엔티티 (BaseEntity + updatedAt)
   - `DeletableBaseAuditEntity` 추상 엔티티 (BaseAuditEntity + deletedAt)
   - `JpaAuditingAutoConfiguration` 신규 추가
   - Clock 기반 DateTimeProvider 등록

3. **예외 처리 체계 개선**
   - `InvalidStateException` 신규 추가 (상태 충돌, 409)
   - `AuthenticationRequiredException` 신규 추가 (인증 필요, 401)
   - `CommonExceptionHandler` 개선 (상태별 핸들러)
   - Swagger `ErrorCodeExampleCustomizer` 개선

4. **로깅 및 트레이싱 강화**
   - `BackgroundTraceId` 신규 추가 (AutoCloseable)
   - MDC 기반 traceId 관리 및 복원

5. **테스트 강화**
   - 모든 서비스에 `TeamArchitectureRulesTest` 추가
   - `framey-messaging`에 `MessagingArchitectureTest` 추가
   - 통합 테스트 `OutboxTransactionIntegrationTest` 추가
   - 계층 및 기술 의존성 검증

6. **문서 정비**
   - CLAUDE.md 대폭 업데이트 (에러 코드 형식, 아키텍처 규칙 명확화)
   - 스킬 문서 (api-design, domain-design, inter-service-communication) 업데이트
   - Compound Engineering 기록 이동 (docs/claude-review-docs/ 하위)

### 변경 파일 통계
- 총 80개 파일 변경
- 약 3,233개 라인 추가
- 약 1,506개 라인 삭제

## 영향 범위

### 서비스 영향
- **member-service**: 도메인 분리, 엔티티 구조 변경
- **collage-service**: 아키텍처 테스트 추가
- **archive-service**: 아키텍처 테스트 추가
- **framey-common/framey-jpa**: 공통 기반 추가 (3개 서비스 영향)
- **framey-common/framey-web**: 예외 처리 개선 (3개 서비스 영향)
- **framey-common/framey-messaging**: 로깅 개선 (member-service 영향)
- **framey-monitoring**: 아키텍처 테스트 추가

### 호출 관계 변경
- 도메인 분리로 인한 엔티티 조회 경로 변경 없음 (ID 값으로만 참조 유지)
- 서비스 간 직접 의존성 추가 없음
- 공유 모듈 사용 추가 (기존 패턴 유지)

### 배포 영향
- `framey-common/**` 변경 → 3개 앱 서비스(member/collage/archive) 재배포 필요
- Flyway 마이그레이션 필수 (member-service)
- 모든 테스트 패스 필요

## 아키텍처 검증 결과

### 1. 도메인 계층 (Domain)

#### ✅ 엔티티 상속 계층 - 준수

**근거**:
```
Member extends DeletableBaseAuditEntity  // createdAt, updatedAt, deletedAt 필요
  └─ deletedAt을 withdrawn_at로 오버라이드 (@AttributeOverride)

SocialMember extends BaseEntity  // createdAt만 필요
```

**규칙 확인** (CLAUDE.md "Domain" 섹션):
- BaseEntity (createdAt) ← BaseAuditEntity (+ updatedAt) ← DeletableBaseAuditEntity (+ deletedAt) ✓
- 삭제 시각은 `markDeleted(now)` / `clearDeletedAt()`으로 명시적 기록 ✓
- 삭제 컬럼명 오버라이드: `withdrawn_at` ✓
- Entity는 null 검사(`@NonNull`)와 `jakarta.validation` 비사용 ✓

#### ✅ 도메인 검증 - 준수

**근거**:
```java
// SocialMember.of()
if (providerId == null || providerId.isBlank()) {
    throw new InternalException(  // 불변식 위반 → 500
            MemberErrorCode.SOCIAL_PROVIDER_ID_REQUIRED
    );
}

// Member.of()
if (nickname == null || nickname.isBlank()) {
    throw new InternalException(  // 업무 규칙 위반 → 500
            MemberErrorCode.NICKNAME_REQUIRED
    );
}

// Member.withdraw()
public void withdraw(final Instant now) {
    if (isWithdrawn()) {
        throw new InvalidStateException(  // 상태 충돌 → 409
                MemberErrorCode.MEMBER_ALREADY_WITHDRAWN
        );
    }
    markDeleted(now);
}
```

**규칙 확인** (CLAUDE.md "Error Handling" 섹션):
- BusinessException: 클라이언트 요청 오류 (400) - SocialProvider.fromString()에서 올바르게 사용 ✓
- InternalException: 서버 내부 불변식 위반 (500) - Entity 팩터리에서 올바르게 사용 ✓
- InvalidStateException: 상태 충돌 (409) - withdraw/restore에서 올바르게 사용 ✓

#### ✅ 엔티티 간 관계 - 준수

**근거**:
- SocialMember는 Member를 member_id로만 참조 (외래키 제약)
- 양방향 연관관계 없음
- 다른 서비스 Entity 참조 없음

**규칙 확인** (CLAUDE.md "Domain" 섹션):
- 불필요한 양방향 연관관계 없음 ✓
- 다른 서비스 Entity 직접 참조 없음 ✓
- 다른 서비스 식별자는 ID 값으로 참조 ✓

#### ✅ 시각 필드 - 준수

**근거**:
- 모든 시각 필드가 `Instant` 사용 (DB `TIMESTAMPTZ`)
- createdAt/updatedAt: JPA Auditing 자동 주입
- deletedAt: 도메인 메서드에서 `markDeleted(now)` 명시적 기록

**규칙 확인** (CLAUDE.md "Domain" 섹션):
- `Instant` 사용 ✓
- `LocalDateTime` 미사용 ✓
- `@PrePersist`/`@PreUpdate` 미사용 (Auditing 위임) ✓

### 2. 공통 모듈 (JPA)

#### ✅ 자동 구성 - 준수

**근거**:
```java
@AutoConfiguration(after = HibernateJpaAutoConfiguration.class)
@ConditionalOnClass(EntityManagerFactory.class)
@ConditionalOnBean(EntityManagerFactory.class)
@EnableJpaAuditing(
        dateTimeProviderRef = "jpaDateTimeProvider",
        modifyOnCreate = true
)
public class JpaAuditingAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock clock() {
        return Clock.systemUTC();
    }
    
    @Bean
    public DateTimeProvider jpaDateTimeProvider(final Clock clock) {
        return () -> Optional.of(clock.instant());
    }
}
```

**규칙 확인** (CLAUDE.md "Module Structure" 섹션):
- `@AutoConfiguration.imports`로 등록 ✓
- Clock 기반 DateTimeProvider ✓
- `@ConditionalOnMissingBean`으로 테스트 Override 가능 ✓

#### ✅ 모듈 독립성 - 준수

**근거**:
- framey-jpa는 서비스 패키지와 framey-web/framey-monitoring에 의존하지 않음 ✓
- 순수 JPA 계층만 담당

**규칙 확인** (CLAUDE.md "Architecture Rules(ArchUnit)" 섹션):
- `JpaArchitectureTest`로 검증 ✓

### 3. 예외 처리 (Web)

#### ✅ 예외 타입 및 상태 코드 - 준수

**근거**:
```java
@ExceptionHandler(InvalidStateException.class)
public ResponseEntity<ApiResponse<Void>> handleInvalidStateException(
        final InvalidStateException e
) {
    return ResponseEntity.status(HttpStatus.CONFLICT)  // 409
            .body(fail(e.getErrorCode()));
}

@ExceptionHandler(AuthenticationRequiredException.class)
public ResponseEntity<ApiResponse<Void>> handleAuthenticationRequiredException(
        final AuthenticationRequiredException e
) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)  // 401
            .body(fail(CommonErrorCode.AUTHENTICATION_REQUIRED));
}

@ExceptionHandler(InternalException.class)
public ResponseEntity<ApiResponse<Void>> handleInternalException(
        final InternalException e
) {
    return ResponseEntity.internalServerError()  // 500
            .body(fail(CommonErrorCode.INTERNAL_SERVER_ERROR));  // 도메인 코드 가림
}
```

**규칙 확인** (CLAUDE.md "Error Handling" 섹션):
- BusinessException → 400 ✓
- InvalidStateException → 409 ✓
- ServiceUnavailableException → 503 ✓
- AuthenticationRequiredException → 401 ✓
- InternalException → 500 (도메인 코드 가림) ✓
- ErrorCode enum에 HTTP 상태 없음 ✓

#### ✅ AuthenticationRequiredException 구현 - 적절

**근거**:
```java
public class AuthenticationRequiredException extends RuntimeException {
    public AuthenticationRequiredException() {
        super(CommonErrorCode.AUTHENTICATION_REQUIRED.getMessage());
    }
}
```

**고려사항**:
- CommonErrorCode를 직접 참조하므로, 인증 실패는 항상 같은 메시지 반환
- 이는 의도적 설계로 보임 (인증 메시지는 고정되어야 함)
- 도메인별 ErrorCode를 받지 않으므로 문제 없음

#### ✅ ErrorCode 형식 - 준수

**근거**:
```java
public enum MemberErrorCode implements ErrorCode {
    UNSAVED_MEMBER_EVENT_NOT_ALLOWED("MEMBER-001", "..."),
    NICKNAME_REQUIRED("MEMBER-002", "..."),
    SOCIAL_PLATFORM_REQUIRED("MEMBER-003", "..."),
    SOCIAL_PROVIDER_ID_REQUIRED("MEMBER-004", "..."),
    SOCIAL_PLATFORM_NOT_SUPPORTED("MEMBER-005", "..."),
    MEMBER_ALREADY_WITHDRAWN("MEMBER-006", "..."),
    MEMBER_NOT_WITHDRAWN("MEMBER-007", "...")
}
```

**규칙 확인** (CLAUDE.md 업데이트):
- 형식: `{서비스 Prefix}-###` ✓
- Member: MEMBER-###, Collage: COLLAGE-###, Archive: ARCHIVE-### ✓
- 001부터 순차 부여 ✓
- 한국어 메시지 ✓

### 4. 로깅 및 추적 (Messaging)

#### ✅ BackgroundTraceId 구현 - 적절

**근거**:
```java
public final class BackgroundTraceId implements AutoCloseable {
    private static final String TRACE_ID_KEY = "traceId";
    private final String previousTraceId;
    
    private BackgroundTraceId(final String prefix) {
        previousTraceId = MDC.get(TRACE_ID_KEY);  // 이전 traceId 저장
        final String suffix = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, ID_LENGTH);
        
        MDC.put(TRACE_ID_KEY, prefix + "-" + suffix);
    }
    
    @Override
    public void close() {
        if (previousTraceId == null) {
            MDC.remove(TRACE_ID_KEY);  // 복원
        } else {
            MDC.put(TRACE_ID_KEY, previousTraceId);
        }
    }
}
```

**규칙 확인** (CLAUDE.md "Logging & Tracing" 섹션):
- AutoCloseable 구현으로 try-with-resources 지원 ✓
- 이전 traceId 복원 기능 ✓
- 중첩된 작업 시 복원 가능 ✓

**사용 패턴**:
```java
try (var traceId = BackgroundTraceId.open("prefix")) {
    // 작업 수행
}  // 여기서 자동으로 이전 traceId 복원
```

### 5. 아키텍처 테스트

#### ✅ ArchUnit 테스트 추가 - 준수

**근거**:
- `member-service/src/test/.../architecture/TeamArchitectureRulesTest.java`
- `collage-service/src/test/.../architecture/TeamArchitectureRulesTest.java`
- `archive-service/src/test/.../architecture/TeamArchitectureRulesTest.java`
- `framey-common/framey-messaging/src/test/.../MessagingArchitectureTest.java`

**규칙 확인** (CLAUDE.md "Architecture Rules(ArchUnit)" 섹션):
- 팀 공통 규칙을 모든 서비스에 적용 ✓
- 메시징 모듈 고유 규칙 추가 ✓
- @AnalyzeClasses 범위: `framey.{domain}` ✓
- ImportOption.DoNotIncludeTests 사용 ✓

### 6. 데이터베이스 마이그레이션

#### ✅ Flyway 마이그레이션 - 준수

**근거**:
```sql
-- V3__split_social_member.sql
CREATE TABLE social_members (
    social_member_id BIGSERIAL PRIMARY KEY,
    member_id BIGINT NOT NULL,
    provider VARCHAR(20) NOT NULL,
    provider_id VARCHAR(255) NOT NULL,
    name VARCHAR(255),
    email VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_social_member_member FOREIGN KEY (member_id) REFERENCES members,
    CONSTRAINT uk_social_member_provider UNIQUE (provider, provider_id),
    CONSTRAINT uk_social_member_member UNIQUE (member_id),
    CONSTRAINT uk_social_member_email UNIQUE (email)
);

INSERT INTO social_members ...
UPDATE members SET withdrawn_at = ...
ALTER TABLE members DROP COLUMN provider;
ALTER TABLE members DROP COLUMN provider_id;
...
```

**규칙 확인** (CLAUDE.md "Database Migration" 섹션):
- 위치: `framey-application/member-service/src/main/resources/db/migration/member/V3__split_social_member.sql` ✓
- Entity 변경과 함께 마이그레이션 파일 추가 ✓
- 기존 데이터 마이그레이션 처리 ✓
- IF NOT EXISTS 미사용 (Flyway 정책 준수) ✓

### 7. 서비스 간 의존성

#### ✅ 의존성 규칙 - 준수

**확인 항목**:
- member-service, collage-service, archive-service 간 직접 의존 없음 ✓
- 공유 모듈(`framey-common/**`, `framey-monitoring`)만 의존 ✓
- 도메인별 Entity/DTO는 공유 모듈로 이동하지 않음 ✓

**규칙 확인** (CLAUDE.md "Dependency Rules" 섹션):
- 서비스 간 직접 의존 금지 ✓
- 공유 모듈 변경 시 3개 앱 재배포 필요 ✓

## 종합 평가

### ✅ 발견된 문제

**없음** - PR #16의 모든 주요 변경사항이 CLAUDE.md 아키텍처 규칙을 준수합니다.

### ✅ 긍정적 측면

1. **도메인 분리의 정합성**
   - 회원과 소셜 계정 정보를 명확하게 분리
   - 엔티티 상속 계층을 체계적으로 구성
   - Flyway 마이그레이션으로 기존 데이터 안전하게 처리

2. **공통 기반의 체계화**
   - 엔티티 기반 계층 구조로 중복 제거
   - Clock 기반 DateTimeProvider로 테스트 가능성 향상
   - AutoConfiguration으로 자동 등록 (서비스별 설정 불필요)

3. **예외 처리의 개선**
   - InvalidStateException (409), AuthenticationRequiredException (401) 추가
   - 상태별 HTTP 코드 명확화
   - Swagger 문서에 반영

4. **로깅 및 추적의 강화**
   - BackgroundTraceId로 비요청 작업의 traceId 관리
   - try-with-resources 패턴으로 안전한 사용
   - MDC 복원 기능으로 중첩 작업 지원

5. **테스트 강화**
   - 모든 서비스에 ArchUnit 테스트 추가
   - 계층 및 기술 의존성 검증
   - CI에서 자동 실패 조건 추가

6. **문서 정비**
   - CLAUDE.md에 아키텍처 규칙 명확화
   - Compound Engineering 기록 체계화
   - 스킬 문서 업데이트

### 권장사항

1. **이벤트 발행 예외 처리 확인**
   - Issue #12에서 지적한 MemberCreatedPayload의 InternalException 사용이 올바르게 적용되었음
   - 추후 다른 서비스의 이벤트 DTO도 동일 패턴 적용 필요

2. **테스트 커버리지**
   - BackgroundTraceId 테스트 추가 확인 (`BackgroundTraceIdTest.java`)
   - OutboxTransactionIntegrationTest로 트랜잭션 경계 검증
   - 추후 MemberService의 비즈니스 로직 테스트 필요

3. **배포 전 체크리스트**
   - Flyway 마이그레이션 적용 (member-service 필수)
   - 모든 테스트 패스 (ArchUnit, 통합 테스트)
   - `framey-common/**` 변경으로 인한 3개 앱 재배포

## 참고

- **CLAUDE.md**: 아키텍처 규칙의 기준 문서
- **관련 Skill**: domain-design, api-design, inter-service-communication
- **코드 리뷰**: CodeRabbit 리뷰 (소스 코드 정합성)
- **정적 분석**: SonarCloud (코드 품질, 보안)
- **기존 Issue**: #12 (이벤트 발행 예외), #14 (범위 초과 변경)

---

**결론**: PR #16은 프로젝트의 아키텍처 기반을 체계적으로 정비하고 도메인을 명확하게 분리하는 중요한 변경사항입니다. 모든 주요 변경이 아키텍처 규칙을 준수하며, 테스트와 문서도 함께 개선되었습니다. **병합 권장**합니다.
