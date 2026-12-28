---
name: api-design
description: Review FRAMEY controllers, services, DTOs, exception handling, and API conventions.
---

# API Design

## Controller
- `@RestController` + `@RequestMapping` 사용
- 반환형은 `ResponseEntity<SuccessResponse<T>>` — raw Entity, `Map` 직접 반환 금지
- 비즈니스 로직 작성 금지 — Service로 위임
- `try-catch`로 예외 응답을 만들지 않는다 — `CommonExceptionHandler`가 처리
- 입력 검증은 `@Valid` + DTO 제약 어노테이션 사용
- 인증된 사용자 정보는 `@AuthUser`로 주입
- Swagger 어노테이션(`@Operation`, `@ApiResponse` 등)은 Controller에 직접 붙이지 않고 별도 문서화 인터페이스(예: `{Domain}ApiDocs`)에 선언하고 Controller가 구현하게 하여 Controller를 깔끔하게 유지한다.

### 패키지
- member-service는 호출하는 쪽을 기준으로 `presentation`을 나눈다. 앱이 호출하는 API는 `presentation/external`, 다른 서비스가 호출하는 `/api/v1/{도메인}/internal/**` API는 `presentation/internal`에 둔다.
- 각각 `controller`와 `dto/response`(요청 DTO가 생기면 `dto/request`)를 둔다.
- 문서화 인터페이스는 `external/docs`에 둔다. `internal`의 Controller에는 `@Hidden`을 붙인다(`MemberLayerArchitectureTest`가 검증).
- 내부 경로(`/internal/**`, `/api/v1/*/internal/**`)는 `framey-security`가 `X-Internal-Secret`으로 인증한다. `/api/v1/` 아래에 두는 내부 경로는 Nginx에서도 404로 막아 외부에 노출하지 않는다.

### Controller 작성 규칙
- 성공 응답은 `SuccessResponse`로 만든다. **데이터 있음**: `SuccessResponse.of(data)` 또는 `of(data, message)`, **데이터 없음**: `of(message)`. 오류 응답 `ErrorResponse`는 `CommonExceptionHandler`만 만든다.
- 메서드 파라미터는 `final`로 선언한다.
- PathVariable/RequestBody/AuthUser 순서는 기존 패턴을 따른다.

예시:
```java
@DeleteMapping("/{productId}")
public ResponseEntity<SuccessResponse<Void>> deleteProduct(
        @AuthUser final Long memberId,
        @PathVariable final Long productId
) {
    productService.deleteProduct(memberId, productId);
    return ResponseEntity.ok(SuccessResponse.of("상품이 삭제되었습니다."));
}

@GetMapping("/{productId}")
public ResponseEntity<SuccessResponse<GetMemberProductResponse>> getMemberProduct(
        @AuthUser final Long memberId,
        @PathVariable final Long productId
) {
    GetMemberProductResponse product = productService.findMemberProduct(memberId, productId);
    return ResponseEntity.ok(SuccessResponse.of(product));
}
```

## Service
- `@Service` + `@RequiredArgsConstructor` 생성자 주입 (`final` 필드)
- 조회 전용 메서드는 `@Transactional(readOnly = true)`
- 데이터 변경 메서드는 쓰기 가능한 `@Transactional`
- 업무 오류는 `BusinessException` + 도메인 `ErrorCode`로, 서버 내부 결함은 `IllegalStateException`으로 던진다
- 조회 결과가 없을 때는 `orElseThrow(() -> new BusinessException(XxxErrorCode.NOT_FOUND))` 패턴 사용
- Entity → Result 변환은 `map(XxxResult::from)` 등 Result의 static factory로 수행

예시:
```java
public MemberInfo getProfile(final Long memberId) {
    return memberRepository.findById(memberId)
            .map(MemberInfo::from)
            .orElseThrow(() -> new BusinessException(MemberErrorCode.MEMBER_NOT_FOUND));
}
```

## DTO Mapping
- Controller는 Request DTO를 Application Command로 변환한다.
- Service는 Application Command를 입력받아 비즈니스 로직을 수행한다.
- Service는 Application Result를 반환한다.
- Controller는 Application Result를 Response DTO로 변환한다.
- Service는 Controller 전용 DTO에 의존하지 않는다.
- Entity를 Controller에 전달하거나 API 응답으로 직접 반환하지 않는다.

### Response DTO 작성 규칙
- Java `record` 사용.
- `@Schema`는 이름과 타입만으로 의미를 알 수 없는 필드에만 붙인다 — 단위(초·밀리초), 기준 시점, 허용 값, `null`의 의미 등. 이름을 풀어 쓰기만 하는 설명은 적지 않는다.
- Result → Response 변환은 DTO 내부의 static factory `from(final XxxResult result)`으로 수행한다.

예시:
```java
public record MemberResponse(
        Long memberId,
        @Schema(description = "닉네임. 정하지 않은 회원은 null") String nickname
) {
    public static MemberResponse from(final MemberResult result) {
        return new MemberResponse(result.memberId(), result.nickname());
    }
}
```

## Exception
- 업무 오류는 모두 `BusinessException` + 도메인별 `ErrorCode`로 던진다. 도메인별 예외 클래스나 상태별 예외 클래스를 만들지 않는다.
- HTTP 상태는 `ErrorCode`의 `ErrorType`이 정한다 — `BAD_REQUEST` 400, `UNAUTHORIZED` 401, `FORBIDDEN` 403, `NOT_FOUND` 404, `CONFLICT` 409(이미 탈퇴·이미 완료·중복), `TOO_MANY_REQUESTS` 429, `SERVICE_UNAVAILABLE` 503. enum에 `HttpStatus`를 두지 않으며 변환은 `ErrorHttpStatus`가 맡는다.
- `Retry-After`를 함께 보낼 때만 `TooManyRequestsException`을 쓴다.
- 서버 내부 결함(불변식 위반, 설정 누락 등 클라이언트 요청과 무관한 오류)은 `IllegalStateException`으로 던진다 (원본 예외는 cause로 보존). 응답은 원인 없이 `CM-003` 500이며 서버에 ERROR 로그가 남는다.
- 도메인 `ErrorCode`는 각 서비스 모듈의 exception 패키지에 생성한다 (`{서비스 Prefix}-###` — member `MEMBER-###`, collage `COLLAGE-###`, archive `ARCHIVE-###`, `framey.web.response.ErrorCode` 구현). 형식 참조: `CommonErrorCode.java`.
- Swagger는 `@ApiErrorCodeExample(value, include)`로 코드만 지정하면 `ErrorType`에서 상태를 읽는다. `include`는 enum 이름이며, 없는 이름을 적으면 문서 생성이 실패한다. 내부 오류는 `500 / CM-003` 예제 하나로 통합하며 기존 동명 예제는 보존한다.
- 지원하지 않는 HTTP 메서드는 `HttpRequestMethodNotSupportedException` → `405 / CM-002`(`Allow` 헤더 유지), 인증 필요는 `CommonErrorCode.AUTHENTICATION_REQUIRED` → `401 / CM-006`이다.
- 미지원 Content-Type은 415, 미지원 Accept는 406이며 `CM-001` JSON 응답과 지원 타입 헤더를 유지한다. JSON·필수 파라미터·헤더·타입·입력 검증 실패는 `400 / CM-005`, 반환값 검증 실패는 `500 / CM-003`이다.
- Controller/Service에서 `try-catch`로 응답을 만들지 않는다 — `CommonExceptionHandler`가 처리한다.

## 참조
모든 Java 소스는 `{모듈}/src/main/java/` 하위에 있다. 파일 탐색 전 `find {대상 모듈}/src/main/java -type d` 등으로 실제 패키지 구조를 먼저 확인한다.

- 응답 형식: `framey-common/framey-web/src/main/java/framey/web/response/` — `SuccessResponse.java`, `ErrorResponse.java`
- 예외 계약: `framey-common/framey-exception/src/main/java/framey/web/` — `exception/BusinessException.java`, `response/ErrorCode.java`, `response/ErrorType.java`
- 공통 에러 코드 형식: `framey-common/framey-web/src/main/java/framey/web/exception/CommonErrorCode.java`
