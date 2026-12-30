---
name: domain-design
description: Review FRAMEY entities and domain models for DDD principles, package conventions, and architectural violations.
---

# Domain Design

## Entity
- 프로젝트 기반 엔티티를 상속한다 — `BaseEntity`(생성 시각) ← `BaseAuditEntity`(+수정 시각) ← `DeletableBaseAuditEntity`(+삭제 시각). 필요한 시각 범위에 맞는 가장 작은 것을 고른다. 생성·수정 시각은 JPA Auditing이 채우므로 `@PrePersist`/`@PreUpdate`로 직접 넣지 않는다. 삭제 시각은 자동으로 채워지지 않으므로 `markDeleted(now)`/`clearDeletedAt()`을 도메인 메서드에서 호출한다.
- Entity 간 불필요한 양방향 연관관계를 생성하지 않는다 — 필요한 방향만 단방향
- 다른 도메인(서비스)의 Entity/Repository를 직접 참조하지 않는다 — 다른 도메인 식별자는 ID 값으로만 참조
- `@Setter` / `@Data` 사용 금지 — 상태 변경은 의도 있는 도메인 메서드로 수행
- 생성은 생성자 또는 정적 팩터리 메서드로 제한한다
- 시각 필드는 `Instant`(DB `TIMESTAMPTZ`)를 사용하고 `LocalDateTime`을 쓰지 않는다 — 현재 시각은 메서드 인자로 받아 테스트 가능하게 한다 (`Instant.now()`는 Service/Adapter에서 만든다)
- Entity는 필드와 생성 팩터리만 간단하게 둔다. `@NoArgsConstructor(access = PROTECTED)`와 `@AllArgsConstructor(access = PRIVATE)`를 붙이고 `of(...)`/`create(...)`는 ID를 포함한 필드를 모두 인자로 받아 전체 인자 생성자를 호출한다(팩터리에서 `null`·기본값을 채우지 않고, 새 객체의 ID는 호출하는 쪽이 `null`을 넘긴다. 예외로 `PhotoSlot`·`CollageArchive`의 `of`는 ID(와 `@Version`)를 받지 않고, 전체 값은 `restore`가 받는다). 상태를 바꾸는 메서드는 필드 대입만 하고, 필수값과 업무 규칙은 Service에서 검증한다(위반 시 `BusinessException` + 도메인 `ErrorCode`). 회원 세션(`MemberSession`·`UsedRefreshToken`·`RefreshToken`)은 예외로 도메인이 스스로 규칙을 지킨다(`CLAUDE.md`의 "회원 토큰 정책").
- Entity를 추가·변경하면 Flyway 마이그레이션(`src/main/resources/db/migration/{service}/V{n}__*.sql`)을 함께 추가한다. `ddl-auto`는 `validate`라서 Entity와 SQL이 불일치하면 기동이 실패한다. 병합된 마이그레이션은 수정하지 않는다.

## 패키지
- Java 소스 루트: `framey-application/{service}/src/main/java`
- 패키지 루트: `framey.{domain}`
- 모든 서비스(member, collage, archive)는 동일한 패키지 컨벤션을 따른다. 
- Entity는 `domain/model` 아래에 둔다. member는 `account`, `session`, `terms` 하위 패키지를 두고, collage의 `Theme`·`FrameTemplate`·`PhotoSlot`과 archive의 `CollageArchive`는 `domain/model`에 바로 둔다.
- 여러 컬럼을 record(`@Embeddable`)로 묶지 않고 Entity 필드로 둔다. `@Column`은 컬럼명이 필드명의 snake_case와 다르거나 `updatable = false`처럼 동작이 달라질 때만 붙인다.
- 도메인 값 객체가 필요하면 record로 `vo`, 업무 enum은 `constant`에 두고 생성 입력용 `spec`은 만들지 않는다. 길이·개수 제한은 상수 클래스로 빼지 않고 숫자로 적는다. 서비스별 오류 코드는 `domain.exception`에 둔다.
- 새 Entity는 `framey-application/{service}/src/main/java/framey/{domain}/domain/model/` 하위에 배치 — 작업 전 `find framey-application/{service}/src/main/java -type d`로 실제 구조를 확인한다
- 도메인별 `ErrorCode` enum은 `framey/{domain}/domain/exception/` 패키지에 배치하고 오류의 종류(`ErrorType`)를 함께 정한다 — Domain은 `HttpStatus`를 모른다
