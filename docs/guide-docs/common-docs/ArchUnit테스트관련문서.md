# ArchUnit 테스트 가이드

> 작성일: 2026.11.13 <br>
> 작성자: [@young0311](https://github.com/young0311) <br>
> 현행화: 2026.12.29 — member 내부 API 규칙과 테스트 인프라 반영

## 역할과 운영 정책

ArchUnit은 운영 클래스의 패키지 의존·어노테이션·계층 접근을 정적으로 검사한다. 단위 테스트나 통합 테스트를 대신하지 않으며, 트랜잭션 의미·메시지 전달·멱등성·도메인 로직·계약 호환성은 별도 테스트와 리뷰로 확인한다.

팀 공통 규칙은 선택 사항이 아니다. 모든 서비스에 적용하고 PR CI에서 위반을 차단한다. 서비스 담당자는 추가 도메인 규칙을 자율적으로 관리하되 공통 규칙 변경 시 테스트와 `CLAUDE.md`를 함께 갱신한다. 새 서비스를 만들면 공통 규칙 테스트도 추가한다.

루트 `build.gradle`의 `subprojects`가 `com.tngtech.archunit:archunit-junit5:1.4.0`을 제공한다. 서비스별 중복 의존성 선언은 필요 없다.

## 현재 구현 위치

| 범위 | 테스트 소스 위치 | 검증 역할 |
|---|---|---|
| member | `framey-application/member-service/src/test/java/framey/member/architecture/TeamArchitectureRulesTest.java` | 서비스 공통 6개 규칙 |
| collage | `framey-application/collage-service/src/test/java/framey/collage/architecture/TeamArchitectureRulesTest.java` | 서비스 공통 6개 규칙 |
| archive | `framey-application/archive-service/src/test/java/framey/archive/architecture/TeamArchitectureRulesTest.java` | 서비스 공통 6개 규칙 |
| member 고유 | 같은 architecture 패키지의 `MemberLayerArchitectureTest.java` | Port/Adapter·도메인 계층 의존 |
| collage·archive 고유 | 각 서비스 architecture 패키지의 `CollageLayerArchitectureTest.java`·`ArchiveLayerArchitectureTest.java` | 도메인 계층 의존 |
| 예외 계약 | `framey-common/framey-exception/src/test/java/framey/web/architecture/ExceptionArchitectureTest.java` | 프레임워크 비의존 |
| 인증 공통 | `framey-common/framey-security/src/test/java/framey/security/architecture/SecurityArchitectureTest.java` | 서비스 비의존 |
| JPA 공통 | `framey-common/framey-jpa/src/test/java/framey/jpa/architecture/JpaArchitectureTest.java` | 공통 JPA 모듈 독립성 |
| Messaging 공통 | `framey-common/framey-messaging/src/test/java/framey/messaging/architecture/MessagingArchitectureTest.java` | 공통 모듈·계층 독립성, 브로커 격리, 스케줄러·application 규칙 |

## 서비스 공통 검증 규칙

1. 다른 서비스의 `framey.{domain}..` 클래스에 직접 의존하지 않는다.
2. `@RestController`는 `..infrastructure..`에 의존하지 않는다.
3. `@RestController`는 `@Entity` 클래스에 의존하지 않는다.
4. `..infrastructure.event.handler..`는 `..infrastructure.persistence..`에 직접 의존하지 않는다. Handler는 Application Service에 위임한다.
5. `@Scheduled` 및 반복 선언 컨테이너 `@Schedules` 메서드는 `..infrastructure.scheduler..`에만 둔다.
6. `..application..`은 다음 기술 패키지에 직접 의존하지 않는다.
   - JPA: `jakarta.persistence..`, `javax.persistence..`
   - Hibernate: `org.hibernate..`
   - Spring ORM JPA: `org.springframework.orm.jpa..`
   - Spring Data: `org.springframework.data..`
   - Spring AMQP: `org.springframework.amqp..`
   - RabbitMQ Client: `com.rabbitmq.client..`

Spring 트랜잭션 추상화(`@Transactional`, `TransactionOperations`)는 허용한다. 도메인의 JPA Entity 사용을 금지하는 규칙이 아니라 application의 기술 타입 직접 참조를 금지하는 규칙이다.

## 공통 모듈·서비스 고유 규칙

- `JpaArchitectureTest`: `framey.jpa`는 서비스 패키지 및 `framey.web`, `framey.monitoring`에 의존하지 않는다.
- `MessagingArchitectureTest`: messaging은 서비스 패키지 및 `framey.web`, `framey.monitoring`에 의존하지 않는다. application은 infrastructure/config에, domain은 바깥 계층에 의존하지 않는다. domain/application에서 Spring AMQP·RabbitMQ Client를 참조하지 않는다. 위 공통 규칙 5·6도 적용한다.
- `MemberLayerArchitectureTest`: application/domain의 의존 방향, 출력 Port가 인터페이스임, Adapter와 이벤트 Publisher의 출력 Port 구현, `presentation.internal`에 있는 `@RestController`의 `@Hidden` 선언 등을 검증한다. 같은 패키지의 DTO에는 `@Hidden`을 요구하지 않는다. 다른 서비스에 member 전용 규칙을 무조건 복사하지 않는다.
- `CollageLayerArchitectureTest`·`ArchiveLayerArchitectureTest`: domain은 바깥 계층과 HTTP 상태·웹 기술에 의존하지 않고, 값 객체(`vo`)는 영속 엔티티에 의존하지 않는다.
- `ExceptionArchitectureTest`: `framey-exception`은 Spring·Jakarta에 의존하지 않는다.
- `SecurityArchitectureTest`: `framey.security`는 서비스 패키지에 의존하지 않는다.
- messaging의 Application Service는 자동 구성에서 빈으로 등록한다. 모든 Service 이름의 클래스에 `@Service`가 있어야 한다는 일괄 규칙을 추가하지 않는다.

## 작성 기준

- 분석 범위는 서비스의 `framey.member`, `framey.collage`, `framey.archive` 또는 공통 모듈의 `framey.messaging`, `framey.jpa`, `framey.web`, `framey.security`로 한정한다.
- `@AnalyzeClasses`에 `ImportOption.DoNotIncludeTests.class`를 지정해 테스트 fixture·mock 의존이 운영 규칙 검사에 섞이지 않게 한다.
- 패키지 패턴은 실제 구조를 따른다. 소스 루트는 `{모듈}/src/main/java`이며 서비스 테스트는 `src/test/java/framey/{domain}/architecture`에 둔다.
- `@ArchTest static final ArchRule`로 규칙을 등록하며 필드 이름은 Checkstyle `ConstantName`에 따라 UPPER_SNAKE로 쓴다. 클래스 선택은 `noClasses()`/`classes()`, 메서드 어노테이션 규칙은 `methods()`를 사용한다.
- 아직 대상 클래스가 없어도 되는 패키지는 `.allowEmptyShould(true)`를 지정한다. 실제 대상이 누락된 것을 감추는 용도로 쓰지 않는다.
- JUnit 테스트 메서드에는 한국어 `@DisplayName`을 작성한다. 필드형 `@ArchTest`에는 JUnit `@DisplayName`을 붙일 수 없으므로 의미 있는 필드명과 `because`/`as`로 설명한다.
- 새 규칙은 정상 코드에서 통과하는지뿐 아니라 위반 사례가 실제로 실패하는지도 확인하는 것을 권장한다.

## 새 규칙 예시

아래는 현재 테스트에서 사용하는 스케줄러 위치 규칙이다. static import는 `com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods`를 사용한다.

```java
@ArchTest
static final ArchRule SCHEDULED_METHODS_BELONG_TO_SCHEDULERS = methods()
        .that().areAnnotatedWith("org.springframework.scheduling.annotation.Scheduled")
        .or().areAnnotatedWith("org.springframework.scheduling.annotation.Schedules")
        .should().beDeclaredInClassesThat().resideInAPackage("..infrastructure.scheduler..")
        .allowEmptyShould(true);
```

`@Schedules`도 포함해야 `@Scheduled` 반복 선언이 검사에서 빠지지 않는다. 기술 의존 금지 규칙은 `noClasses().that().resideInAPackage("..application..")`에서 시작해 위의 금지 패키지를 `resideInAnyPackage`에 지정한다. 상세 구현은 각 서비스의 `TeamArchitectureRulesTest`와 messaging 테스트를 기준으로 삼는다.

## 실행

ArchUnit 자체는 Spring 컨텍스트나 DB·RabbitMQ를 사용하지 않는다. 전체 서비스 테스트에는 통합 테스트가 포함되므로 PostgreSQL 5434·RabbitMQ 5673이 필요하고, member는 Redis 6380도 필요하다. Gradle의 JaCoCo 후속 태스크 의존성으로 필터 실행에서도 추가 테스트가 실행될 수 있으므로 인프라 없는 환경에서는 실행 태스크 구성을 확인한다.

```bash
./gradlew :framey-application:member-service:test --tests 'framey.member.architecture.*'
./gradlew :framey-application:collage-service:test --tests 'framey.collage.architecture.*'
./gradlew :framey-application:archive-service:test --tests 'framey.archive.architecture.*'
./gradlew :framey-common:framey-messaging:test --tests 'framey.messaging.architecture.*'
./gradlew :framey-common:framey-jpa:test --tests 'framey.jpa.architecture.*'
./gradlew :framey-common:framey-exception:test --tests 'framey.web.architecture.*'
./gradlew :framey-common:framey-security:test --tests 'framey.security.architecture.*'
./gradlew test
```

## CI와 다른 품질 도구

PR CI(`.github/workflows/ci.yml`)의 `gradle-with-retry.sh build testCodeCoverageReport`가 일반 테스트·통합 테스트·ArchUnit·Checkstyle을 실행한다. 규칙 위반은 테스트 실패이며 CI를 차단한다. 문서에 규칙을 쓰는 것만으로 자동 검증되지는 않으므로 실제 `@ArchTest`도 함께 유지해야 한다.

| 도구 | 역할 |
|---|---|
| `CLAUDE.md`·스킬 | 팀 규칙과 재사용 가능한 설계 지침 |
| ArchUnit | 정적 아키텍처 규칙 검사 |
| Checkstyle | Java 코드 스타일 검사 |
| SonarCloud | 버그·취약점·커버리지 Quality Gate |
| CodeRabbit | 코드 정확성 리뷰 |
| Claude 리뷰 | 설계 의도·변경 영향·테스트로 표현하기 어려운 규칙 검토 |
