# 2단계: 목록·상세 API

목표: 회원이 자기 보관함을 최신순으로 넘겨 보고 상세를 연다. 노션 ARCHIVE-01-01, 01-02.

먼저 읽기: `.claude/skills/api-design/SKILL.md`, `.claude/skills/persistence/SKILL.md`, `docs/guide-docs/common-docs/Swagger적용관련문서.md`

## 만들 파일

| 파일 | 내용 |
|---|---|
| `domain/exception/ArchiveErrorCode` | `00-design.md`의 표 중 이번 단계에서 쓰는 `ARCHIVE_NOT_FOUND`만 |
| `application/port/out/CollageArchiveRepository` | `findPage(memberId, cursor, limit)`, `findByIdAndMemberId(archiveId, memberId)` |
| `application/dto/ArchiveCursor` | `savedAt`, `archiveId`. 문자열 변환 포함 |
| `application/dto/ArchivePageResult`, `ArchiveSummaryResult`, `ArchiveDetailResult` | Service 출력 |
| `application/service/ArchiveQueryService` | `@Transactional(readOnly = true)` |
| `infrastructure/persistence/CollageArchiveJpaRepository`, `JpaCollageArchiveRepository`, `query/CollageArchiveQueries` | JPQL은 상수로 |
| `presentation/ArchiveController`, `ArchiveApiDocs` | `/api/v1/archives` |
| `presentation/dto/response/*` | `@Schema`의 `requiredMode` 지정 |

## 구현 기준

- 정렬은 `savedAt desc, archiveId desc`. 다음 페이지 조건은 `savedAt < :savedAt or (savedAt = :savedAt and archiveId < :archiveId)`.
- 첫 페이지와 다음 페이지 쿼리를 나눈다. `:cursor is null or ...` 형태는 PostgreSQL에서 타입 추론 오류와 인덱스 미사용을 부른다.
- `size` 기본 20, 허용 1~50. `size + 1`개를 조회해 `hasNext`를 정한다.
- 커서는 `{savedAt epoch 마이크로초}:{archiveId}`를 URL-safe Base64로 만든다. PostgreSQL의 시각 정밀도가 마이크로초라 밀리초로 줄이면 항목이 빠지거나 겹친다.
- 해석할 수 없는 커서는 `BusinessException(CommonErrorCode.INVALID_REQUEST_PARAMETER)`.
- 목록에는 `thumbnailUrl`만, 상세에는 `imageUrl`만 내려준다. 저장소 키는 응답에 넣지 않는다.
- `urlExpiresAt`은 가장 먼저 만료되는 주소의 시각이다. 항목이 없으면 `null`.
- 빈 보관함은 오류가 아니라 빈 목록이다.

## 먼저 작성할 테스트

- `ArchiveCursorTest`: 왕복 변환, 마이크로초 보존, 깨진 값 거부
- `ArchiveQueryServiceTest` (mock): 다음 페이지 유무, 마지막 페이지의 커서 없음, 없는 항목 `ARCHIVE_NOT_FOUND`
- `CollageArchiveRepositoryIntegrationTest` (PostgreSQL)
  - 최신순, 같은 시각이면 ID 내림차순
  - 같은 시각의 항목이 페이지 경계에 걸려도 빠지거나 겹치지 않음
  - 다른 회원의 항목이 섞이지 않음
- `ArchiveControllerIntegrationTest` (`MockMvc` + `springSecurityFilterChain`, 형식은 collage의 `CollageAccessIntegrationTest`)
  - `JwtDecoder`, `MemberSessionValidator`, `VisitorSessionValidator`, `ArchiveImageStorage`를 `@MockitoBean`으로 둔다. member의 인증 API가 아직 없기 때문이다
  - 토큰 없음 401, 유효한 비회원 토큰 403 `AUTH-004`, 다른 회원의 항목 404 `ARCHIVE-001`, `size=0`과 깨진 커서 400 `CM-005`, 정상 응답 형식

테스트 데이터는 임의의 큰 `memberId`로 만들고 끝나면 지운다. 테스트 DB를 여러 서비스가 함께 쓴다.

## 검증

```bash
./gradlew :framey-application:archive-service:check
```

## 완료 조건

- 검증 통과, `TeamArchitectureRulesTest`와 `ArchiveLayerArchitectureTest` 통과
- `/v3/api-docs`에 두 API와 오류 예시가 나온다

커밋: `feat: 보관함 목록·상세 조회 API 구현`
