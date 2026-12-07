---
name: domain-design
description: Review FRAMEY entities and domain models for DDD principles, package conventions, and architectural violations.
---

# Domain Design

## Entity
- 프로젝트 `BaseEntity`를 상속한다 (없으면 생성 전 사용자에게 확인)
- Entity 간 불필요한 양방향 연관관계를 생성하지 않는다 — 필요한 방향만 단방향
- 다른 도메인(서비스)의 Entity/Repository를 직접 참조하지 않는다 — 다른 도메인 식별자는 ID 값으로만 참조
- `@Setter` / `@Data` 사용 금지 — 상태 변경은 의도 있는 도메인 메서드로 수행
- 생성은 생성자 또는 정적 팩터리 메서드로 제한한다
- 시각 필드는 `Instant`(DB `TIMESTAMPTZ`)를 사용하고 `LocalDateTime`을 쓰지 않는다 — 현재 시각은 메서드 인자로 받아 테스트 가능하게 한다
- Entity를 추가·변경하면 Flyway 마이그레이션(`src/main/resources/db/migration/{service}/V{n}__*.sql`)을 함께 추가한다. `ddl-auto`는 `validate`라서 Entity와 SQL이 불일치하면 기동이 실패한다. 병합된 마이그레이션은 수정하지 않는다.

## 패키지
- Java 소스 루트: `framey-application/{service}/src/main/java`
- 패키지 루트: `framey.{domain}`
- 모든 서비스(member, collage, archive)는 동일한 패키지 컨벤션을 따른다. 
- Entity는 framey/{domain}/domain/model/ 패키지에 배치한다.
- 새 Entity는 `framey-application/{service}/src/main/java/framey/{domain}/domain/` 하위에 배치 (기존 member-service는 `framey/member/domain/model/`) — 작업 전 `find framey-application/{service}/src/main/java -type d`로 실제 구조를 확인한다
- 도메인별 `ErrorCode` enum은 `framey/{domain}/domain/exception/` 패키지에 배치
