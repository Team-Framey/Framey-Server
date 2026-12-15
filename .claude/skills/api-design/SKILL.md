---
name: api-design
description: Review FRAMEY controllers, services, DTOs, exception handling, and API conventions.
---

# API Design

## Controller
- `@RestController` + `@RequestMapping` 사용
- 반환형은 `ResponseEntity<ApiResponse<T>>` — raw Entity, `Map` 직접 반환 금지
- 비즈니스 로직 작성 금지 — Service로 위임
- `try-catch`로 예외 응답을 만들지 않는다 — `CommonExceptionHandler`가 처리
- 입력 검증은 `@Valid` + DTO 제약 어노테이션 사용
- 인증된 사용자 정보는 `@AuthUser`로 주입
- Swagger 어노테이션(`@Operation`, `@ApiResponse` 등)은 Controller에 직접 붙이지 않고 별도 문서화 인터페이스(예: `{Domain}ApiDocs`)에 선언하고 Controller가 구현하게 하여 Controller를 깔끔하게 유지한다.

### Controller 작성 규칙
- 성공 응답은 `ApiResponse`의 static 메서드를 static import한다. **데이터 없음**: `success(SuccessCode)`, **데이터 있음**: `successWithData(SuccessCode, data)`. `SuccessCode`는 `framey.web.response.SuccessCode` enum (OK, CREATED, UPDATED, DELETED).
- 메서드 파라미터는 `final`로 선언한다.
- PathVariable/RequestBody/AuthUser 순서는 기존 패턴을 따른다.

예시:
```java
@DeleteMapping("/{productId}")
public ResponseEntity<ApiResponse<Void>> deleteProduct(
        @AuthUser final Long memberId,
        @PathVariable final Long productId
) {
    productService.deleteProduct(memberId, productId);
    return ResponseEntity.ok(success(SuccessCode.DELETED));
}

@GetMapping("/{productId}")
public ResponseEntity<ApiResponse<GetMemberProductResponse>> getMemberProduct(
        @AuthUser final Long memberId,
        @PathVariable final Long productId
) {
    GetMemberProductResponse product = productService.findMemberProduct(memberId, productId);
    return ResponseEntity.ok(successWithData(SuccessCode.OK, product));
}
```

## Service
- `@Service` + `@RequiredArgsConstructor` 생성자 주입 (`final` 필드)
- 조회 전용 메서드는 `@Transactional(readOnly = true)`
- 데이터 변경 메서드는 쓰기 가능한 `@Transactional`
- 요청 기인 오류는 `BusinessException`, 서버 내부 결함은 `InternalException` + 도메인 `ErrorCode`로 던진다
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
- DTO 필드에 `@Schema(description = ..., requiredMode = Schema.RequiredMode.REQUIRED)`를 붙여 Swagger 스키마를 정의한다 (DTO 수준의 `@Schema`는 허용 — Controller의 운영 어노테이션과는 구분).
- Result → Response 변환은 DTO 내부의 static factory `from(final XxxResult result)`으로 수행한다.

예시:
```java
@Schema(description = "사용자 정보 응답")
public record MemberResponse(
        @Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long memberId,
        @Schema(description = "닉네임", requiredMode = Schema.RequiredMode.REQUIRED) String nickname
) {
    public static MemberResponse from(final MemberResult result) {
        return new MemberResponse(result.memberId(), result.nickname());
    }
}
```

## Exception
- 비즈니스 오류는 `BusinessException` + 도메인별 `ErrorCode` enum으로 던진다.
- 현재 상태와 충돌하는 요청(이미 탈퇴·이미 완료 등)은 `InvalidStateException` + 도메인 `ErrorCode`로 던진다 — `IllegalStateException`을 상속하며 도메인 코드로 409로 응답한다.
- 서버 내부 결함(불변식 위반, 예외 변환 등 클라이언트 요청과 무관한 오류)은 `InternalException` + `ErrorCode`로 던진다 (원본 예외는 `new InternalException(errorCode, cause)`로 보존). 응답은 도메인 코드·원인 없이 `CM-003` 500이며 서버에 ERROR 로그가 남는다. `BusinessException`을 쓰면 400이 되므로 쓰지 않는다.
- 도메인 `ErrorCode`는 각 서비스 모듈의 exception 패키지에 생성한다 (`{서비스 Prefix}-###` — member `MEMBER-###`, collage `COLLAGE-###`, archive `ARCHIVE-###`, `framey.web.response.ErrorCode` 구현). 형식 참조: `CommonErrorCode.java`.
- `ErrorCode` enum에는 `HttpStatus`를 두지 않는다 — 상태는 `CommonExceptionHandler`가 예외 타입으로 결정한다 (`BusinessException` 400, `InvalidStateException` 409, `ServiceUnavailableException` 503, `InternalException` 500). Swagger는 `@ApiErrorCodeExample(exception = InvalidStateException.class)`처럼 예외 타입을 지정하면 실제 상태를 반영한다(기본 `BusinessException.class`, 도메인 400). 서로 다른 타입은 어노테이션을 반복 선언하고 `include`로 원래 enum 이름을 필터링한다. `InternalException`은 내부 코드를 노출하지 않고 `500 / CM-003` 예제 하나로 통합하며 기존 동명 예제는 보존한다. `AuthenticationRequiredException`은 `401 / CM-006`, `ServiceUnavailableException`은 503이다.
- 지원하지 않는 HTTP 메서드는 `HttpRequestMethodNotSupportedException` → `405 / CM-002`(`Allow` 헤더 유지), 인증 필요는 `AuthenticationRequiredException` → `401 / CM-006`이다.
- 미지원 Content-Type은 415, 미지원 Accept는 406이며 `CM-001` JSON 응답과 지원 타입 헤더를 유지한다. JSON·필수 파라미터·헤더·타입·입력 검증 실패는 `400 / CM-005`, 반환값 검증 실패는 `500 / CM-003`이다.
- Controller/Service에서 `try-catch`로 응답을 만들지 않는다 — `CommonExceptionHandler`가 처리한다.

## 참조
모든 Java 소스는 `{모듈}/src/main/java/` 하위에 있다. 파일 탐색 전 `find {대상 모듈}/src/main/java -type d` 등으로 실제 패키지 구조를 먼저 확인한다.

- 응답 래퍼: `framey-common/framey-web/src/main/java/framey/web/response/ApiResponse.java`
- 예외: `framey-common/framey-web/src/main/java/framey/web/exception/BusinessException.java`, `InternalException.java`, `InvalidStateException.java`
- 공통 에러 코드 형식: `framey-common/framey-web/src/main/java/framey/web/exception/CommonErrorCode.java`
