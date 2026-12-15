# Swagger 적용 가이드
> 작성일: 2026.09.27 <br>
> 작성자: [@young0311](https://github.com/young0311) <br>
> 현행화: 2026.12.15 — 실제 서비스 설정·통합 Swagger·공통 예외 문서화 기준 <br>

## 1. 구성과 의존성

- Swagger 공통 코드는 `framey-common/framey-web`의 `framey.web.config.SwaggerConfig`, `framey.web.swagger.ErrorCodeExampleCustomizer`, `framey.web.swagger.annotation`에 있다.
- 서비스 모듈은 `framey-web`에 의존하면 된다. 기존 3개 서비스는 이미 의존하고 있으므로 springdoc이나 공통 설정 빈을 중복 등록하지 않는다.
- `framey-web`은 독립 실행 앱이 아니므로 자체 Swagger 접속 주소는 없다.

서비스 의존성:

```groovy
dependencies {
    api project(':framey-common:framey-web')
}
```

현재 `framey-web/build.gradle`의 관련 의존성:

```groovy
api 'org.springframework.boot:spring-boot-starter-web'
implementation 'org.springframework.boot:spring-boot-starter-validation'
api 'org.springdoc:springdoc-openapi-starter-webmvc-ui:3.1.1'
```

`SwaggerConfig`는 `springdoc.api-docs.enabled=true`일 때 자동 구성된다. 속성을 생략해도 공통 구성이 활성화된다고 가정하지 않는다. 다음을 등록한다.

- 공통 OpenAPI 정보: 제목 `Framey API`, 버전 `1.0.0`.
- HTTP bearer/JWT 보안 스키마 `bearerAuth`와 전역 보안 요구사항.
- `@PublicApi` 및 `@ApiErrorCodeExample`을 처리하는 `ErrorCodeExampleCustomizer`.

## 2. 환경별 실제 설정

프로젝트 설정 파일의 확장자는 `.yaml`이다. 현재 각 서비스의 `framey-application/{member,collage,archive}-service/src/main/resources/application.yaml`은 다음처럼 OpenAPI JSON을 활성화한다. 공통 `application.yaml`은 없으므로 설정을 바꿀 때는 서비스별 파일을 각각 수정한다.

```yaml
springdoc:
  api-docs:
    enabled: true
```

`application-local.yaml`:

```yaml
springdoc:
  swagger-ui:
    enabled: true
```

`application-dev.yaml`:

```yaml
springdoc:
  swagger-ui:
    enabled: false
```

| 환경 | OpenAPI JSON | 서비스 내장 UI | 사용 방식 |
|---|---|---|---|
| local | 활성 | 활성 | 각 서비스에 직접 접속 |
| dev | 활성 | 비활성 | Nginx 뒤 별도 통합 Swagger UI |

현재 서비스 설정에는 `SWAGGER_ENABLED` placeholder나 `/swagger` 커스텀 경로가 없다. 해당 env만 추가해도 활성화 여부가 바뀌지 않는다. API 문서와 UI는 서로 별개이며 dev에서 UI를 꺼도 JSON은 유지해야 한다.

현재 `application-prod.yaml`은 없다. 운영 배포 시에는 별도 프로필 또는 `SPRINGDOC_API_DOCS_ENABLED=false`, `SPRINGDOC_SWAGGER_UI_ENABLED=false`로 비활성화하는 정책을 적용하고 검증한다. 현재 코드가 이미 운영 비활성화를 보장한다고 가정하지 않는다.

### 로컬 접속

기본 프로필은 local이다. 실행 시 DB·RabbitMQ 등 서비스 기동에 필요한 env도 준비한다. Swagger 의존성만으로 외부 인프라 없이 앱 전체가 실행되는 것은 아니다.

| 서비스 | 기본 포트 | Swagger UI | OpenAPI JSON |
|---|---|---|---|
| member | 8081 | `http://localhost:8081/swagger-ui/index.html` | `http://localhost:8081/v3/api-docs` |
| collage | 8082 | `http://localhost:8082/swagger-ui/index.html` | `http://localhost:8082/v3/api-docs` |
| archive | 8083 | `http://localhost:8083/swagger-ui/index.html` | `http://localhost:8083/v3/api-docs` |

springdoc 기본 진입점 `/swagger-ui.html`도 사용할 수 있다. `server.port`를 덮어썼거나 Docker로 실행한다면 실제 호스트 매핑 포트를 사용한다.

### dev 통합 Swagger

현재 Nginx 설정 기준 접속 주소는 `https://dev-swagger.framey.kr/`이다. 이는 저장소의 배포 설정 기준이며 실제 서버 가용성을 확인했다는 의미는 아니다.

```text
브라우저 → Nginx(dev-swagger.framey.kr)
          ├─ /                  → swagger-dev:8080
          ├─ /api-docs/member   → member-dev:8081/v3/api-docs
          ├─ /api-docs/collage  → collage-dev:8082/v3/api-docs
          └─ /api-docs/archive  → archive-dev:8083/v3/api-docs
```

- `framey-infrastructure/swagger-dev/Dockerfile`은 `swaggerapi/swagger-ui:v5.31.0`을 사용하며 `CONFIG_URL=/swagger-config.json`으로 구성한다.
- `swagger-config.json`의 `urls`가 위 세 문서를 등록하고 기본 선택은 `Member Service`다. 실행 시간 표시·메서드/태그 정렬·인증 값 유지도 이 파일에서 설정한다. 서비스 UI 설정과 혼동하지 않는다.
- Nginx는 `/api/v1/members`, `/api/v1/collages`, `/api/v1/archives` 및 하위 경로를 각 서비스로 전달한다. 새 API 루트가 생기면 Try it out 요청 경로도 프록시되는지 확인한다.
- 서비스 추가·경로 변경 시 `swagger-config.json`, Nginx 라우팅, 배포 compose 및 서비스 포트를 함께 점검한다.

## 3. 문서화 인터페이스와 Controller 분리

Swagger 어노테이션(`@Tag`, `@Operation`, `@Parameter`, `@ApiResponse`, `@ApiErrorCodeExample`)은 별도 `{Domain}ApiDocs` 인터페이스에 선언하고 Controller가 구현한다. Controller에는 요청 매핑·검증·Service 위임 등 실행 책임을 둔다. 인터페이스의 메서드명과 파라미터 타입은 구현과 일치해야 한다.

다음은 작성 형식 예시이며 현재 회원 탈퇴 Controller가 구현되어 있다는 의미는 아니다. `MemberErrorCode`와 예외 타입은 실제 존재하는 코드를 사용한다.

```java
import framey.member.domain.exception.MemberErrorCode;
import framey.web.exception.InvalidStateException;
import framey.web.response.ApiResponse;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

@Tag(name = "Member", description = "회원 API")
public interface MemberApiDocs {

    @Operation(summary = "회원 탈퇴", description = "회원의 탈퇴 상태를 기록합니다.")
    @ApiErrorCodeExample(
            value = MemberErrorCode.class,
            include = "MEMBER_ALREADY_WITHDRAWN",
            exception = InvalidStateException.class
    )
    ResponseEntity<ApiResponse<Void>> withdraw(
            @Parameter(description = "회원 ID", example = "1", required = true) final Long memberId
    );
}
```

- 구현 Controller는 `@RestController`, `@RequestMapping`, `@DeleteMapping` 등 실행 매핑을 선언하고 `implements MemberApiDocs`로 연결한다. 경로 변수는 `@PathVariable("memberId")`처럼 이름을 명시한다.
- Query Parameter는 구현 메서드의 `@RequestParam`과 문서 인터페이스의 `@Parameter` 설명·기본값이 일치하게 작성한다.
- 반환형은 `ResponseEntity<ApiResponse<T>>`다. Entity나 raw Map을 직접 반환하지 않으며 Controller는 Service 호출과 Application Result → Response DTO 변환만 담당한다.
- 성공 응답은 `success(SuccessCode)` 또는 `successWithData(SuccessCode, data)`를 static import한다. 데이터가 없으면 전자, 있으면 후자를 사용한다. HTTP 상태는 `ResponseEntity`에서 정하며 SuccessCode만 바꿔도 201로 변경되지는 않는다.
- 예외 응답은 Controller에서 try-catch로 만들지 않고 `CommonExceptionHandler`에 맡긴다.

## 4. Request·Response DTO

DTO는 Java record를 사용한다. Request의 Jakarta Validation 제약은 실제 입력 검증용이며 Controller의 `@Valid`와 연결한다. `@Schema`는 문서 설명이지 검증을 수행하는 어노테이션이 아니다.

Response DTO의 각 필드에는 `@Schema(description = ..., requiredMode = Schema.RequiredMode.REQUIRED)`를 작성한다. DTO 수준 `@Schema`는 인터페이스 분리 규칙과 무관하게 허용한다. Result → Response 변환은 DTO의 `from(final XxxResult result)`에서 수행한다.

```java
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "회원 프로필 응답")
public record MemberProfileResponse(
        @Schema(description = "회원 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED) Long memberId,
        @Schema(description = "닉네임", example = "framey", requiredMode = Schema.RequiredMode.REQUIRED) String nickname
) {
}
```

위 DTO 역시 형식 예시다. 예제에 비밀번호·실제 토큰·개인정보를 넣지 않는다.

## 5. 인증 문서화와 실제 인증 구분

- 기본 OpenAPI 보안 요구사항은 `bearerAuth`다. Swagger의 Authorize에는 Access Token 값만 입력하면 `Authorization: Bearer ...`가 구성된다.
- 이는 Swagger 문서·요청 UI 설정이지 서버의 JWT 검증이나 접근 제어를 구현하는 기능이 아니다.
- 공개 API는 문서화 인터페이스의 메서드에 `@PublicApi`를 선언한다. Customizer는 메서드 어노테이션을 읽어 해당 operation의 security를 비운다. 실제 인증 허용 정책은 별도로 적용해야 한다.
- 모든 메서드가 공개라면 **구현 Controller 클래스**에 `@PublicApi`를 붙일 수 있다. 현재 클래스 단위 검사는 실제 bean 타입의 `isAnnotationPresent`를 사용하므로 인터페이스 타입 선언만으로 적용된다고 가정하지 않는다.
- 통합 UI는 `persistAuthorization=true`다. 공용 PC에서 사용한 인증 정보는 정리한다.

## 6. ErrorCode와 HTTP 상태

도메인 ErrorCode enum은 각 서비스 내부에서 `framey.web.response.ErrorCode`를 구현한다. 코드 형식은 `MEMBER-###`, `COLLAGE-###`, `ARCHIVE-###`이며 공통 코드는 `CommonErrorCode`의 `CM-###`다. ErrorCode에는 HTTP 상태를 넣지 않는다.

`@ApiErrorCodeExample`의 속성:

| 속성 | 의미 | 기본값 |
|---|---|---|
| `value` | ErrorCode enum 타입 목록 | 필수 |
| `include` | 포함할 원래 enum 상수 이름 | 빈 배열: 모든 상수 |
| `exception` | 문서 상태를 정할 예외 타입 | `BusinessException.class` |

### 예외 타입으로 상태 지정

| `exception` | 도메인 코드의 Swagger 상태·본문 |
|---|---|
| 생략 또는 `BusinessException.class` | 400, 지정한 도메인 코드 |
| `InvalidStateException.class` | 409, 지정한 도메인 코드 |
| `ServiceUnavailableException.class` | 503, 지정한 도메인 코드 |
| `InternalException.class` | 500, 내부 도메인 코드 대신 `CM-003` |
| `AuthenticationRequiredException.class` | 401, `CM-006` |

도메인 코드가 항상 400으로 고정되는 것은 아니다. 예를 들어 실제로 `InvalidStateException`으로 던지는 오류는 위 인터페이스 예시처럼 `exception = InvalidStateException.class`로 409를 문서화한다. 생략하면 기본 BusinessException이 적용되어 400이며, 코드 이름으로 상태를 자동 추론하지 않는다.

이 속성은 Swagger 문서를 선택할 뿐 실제 API의 예외 처리 동작을 변경하지 않는다. 실제 Service/Domain이 던지는 예외 타입과 일치시켜야 한다. 지원하지 않는 예외 타입을 지정하면 문서 생성 중 `IllegalArgumentException`이 발생한다.

### 필터링·반복 선언·여러 enum

- `include`는 `"MEMBER_ALREADY_WITHDRAWN"`처럼 enum 이름이다. `"MEMBER-006"` 같은 코드값이 아니다. 필터는 내부 오류의 CM-003 치환 전 원래 enum에 적용된다.
- 한 API에서 서로 다른 상태가 필요하면 예외 타입별로 `@ApiErrorCodeExample`을 반복 선언한다.
- 한 선언의 `value = {CommonErrorCode.class, MemberErrorCode.class}`로 여러 enum을 지정할 수도 있다. 하나의 `exception`은 그 선언에서 선택한 코드 전체에 적용된다.
- 도메인 enum에는 요청 오류와 서버 내부 오류가 함께 있을 수 있으므로 실제로 노출할 코드만 `include`로 제한한다.

문서 인터페이스의 한 메서드에 다음 두 어노테이션을 함께 선언하면 400과 409가 생성된다. 실제로 해당 두 예외가 발생하는 API에만 적용한다.

```java
@ApiErrorCodeExample(
        value = CommonErrorCode.class,
        include = "INVALID_REQUEST_PARAMETER"
)
@ApiErrorCodeExample(
        value = MemberErrorCode.class,
        include = "MEMBER_ALREADY_WITHDRAWN",
        exception = InvalidStateException.class
)
```

위 예시의 import 대상은 `framey.web.swagger.annotation.ApiErrorCodeExample`, `framey.web.exception.CommonErrorCode`, `framey.web.exception.InvalidStateException`, `framey.member.domain.exception.MemberErrorCode`다.

### 예제 병합과 내부 정보 보호

- 예제 이름은 기본적으로 `{enum 상수 이름}_{코드값}`이며 HTTP 상태별 `application/json`에 병합한다.
- 여러 `InternalException` 코드·반복 선언은 공개 응답 기준 `INTERNAL_SERVER_ERROR_CM-003` 하나로 통합한다. 내부 코드와 원인을 노출하지 않는다.
- 기존 응답·콘텐츠·다른 예제는 유지하며, 동일 이름의 기존 예제를 덮어쓰지 않는다.
- ErrorCode 구현체는 enum이어야 한다. 일반 클래스 구현은 문서 생성 시 거부된다.
- 어노테이션이 없으면 Customizer가 오류 예제를 자동으로 추가하지 않는다. 모든 런타임 예외가 자동 문서화되는 것은 아니다.

### CommonErrorCode의 기본 매핑과 실제 런타임

기본 예외 타입에서는 CommonErrorCode를 코드별로 400(CM-001·CM-005), 401(CM-006), 404(CM-004), 405(CM-002), 500(CM-003), 503(CM-007)에 배치한다. 이는 Swagger의 공통 코드 매핑이며, 도메인 코드는 기본 400이다.

실제 런타임은 `CommonExceptionHandler`가 예외 타입으로 결정한다.

| 예외·조건 | 실제 응답 |
|---|---|
| `BusinessException` | 400 + 지정 코드 |
| `InvalidStateException` | 409 + 지정 코드 |
| `ServiceUnavailableException` | 503 + 지정 코드 |
| `AuthenticationRequiredException` | 401 / CM-006 |
| `HttpRequestMethodNotSupportedException` | 405 / CM-002, Allow 헤더 유지 |
| `NoResourceFoundException` | 404 / CM-004 |
| JSON·필수 파라미터/헤더·타입·입력 검증 실패 | 400 / CM-005 |
| `HttpMediaTypeNotSupportedException` | 415 / CM-001 |
| `HttpMediaTypeNotAcceptableException` | 406 / CM-001 |
| 반환값 검증 실패·`InternalException`·예상하지 못한 예외 | 500 / CM-003 |

406·415는 JSON 공통 오류 본문과 지원 타입 헤더를 유지한다. 단순히 `CommonErrorCode.INVALID_REQUEST`를 기본 어노테이션으로 등록하면 Swagger는 400에 배치하므로 406·415를 문서화하려면 인터페이스의 명시적 OpenAPI `@ApiResponse(responseCode = "406")`·`@ApiResponse(responseCode = "415")`로 응답·본문을 작성한다. 이 프레임워크 예외들은 `exception` 속성이 지원하는 타입 목록에 포함되지 않는다.

## 7. 검증·문제 해결

- 문서가 열리지 않으면 프로필·실제 포트·`springdoc.api-docs.enabled` 및 UI 활성화를 구분해 확인한다. dev는 서비스 UI가 아니라 통합 UI로 접속한다.
- Authorize 버튼·공통 예제가 없으면 `SwaggerConfig` 조건과 자동 구성 등록을 확인한다.
- API가 안 보이면 Controller 등록, 매핑, 문서 인터페이스 구현과 메서드 시그니처를 확인한다. 아직 Controller가 없는 서비스는 paths가 비어 있을 수 있다.
- 409가 400으로 보이면 `exception` 지정 여부와 `include`의 enum 이름을 확인한다. 기존 응답·예제와 동일 이름인지도 확인한다.
- dev의 Failed to load API definition은 `/api-docs/{서비스}` 응답과 Nginx upstream·서비스 상태를 확인한다. Try it out 실패는 실제 API 경로의 프록시와 인증을 별도로 확인한다.
- 새 서비스를 등록할 때는 통합 UI 목록과 문서 프록시뿐 아니라 API 프록시도 함께 추가한다.

`ErrorCodeExampleCustomizerTest`는 공통 코드 상태·도메인 기본 400·예외별 상태·반복 선언·내부 오류 병합·인터페이스 어노테이션·기존 예제 보존을 검증한다. `CommonExceptionHandlerHttpTest`는 실제 HTTP 예외 응답을 MockMvc standalone으로 검증한다. 둘 다 외부 DB·RabbitMQ 없이 실행된다.

```bash
./gradlew :framey-common:framey-web:test
```

이 가이드는 저장소 설정을 기준으로 한다. 운영 환경의 실제 접근 제어·DNS·인증 정책·서버 가용성은 배포 시 별도로 검증한다.
