# 3단계: 업로드 주소와 저장 API

목표: 앱이 S3에 올린 결과를 보관함에 저장하거나 교체한다. 노션 COLLAGE-08-02. 이 작업의 핵심이므로 `00-design.md` 2절과 5절을 먼저 정확히 읽는다.

## 만들 파일

| 파일 | 내용 |
|---|---|
| `domain/exception/ArchiveErrorCode` | `ARCHIVE_FULL`, `UPLOADED_IMAGE_NOT_FOUND`, `INVALID_IMAGE`, `ARCHIVE_SAVE_CONFLICT` 추가 |
| `application/dto/UploadId` | `{epochMilli}-{UUID}` 생성·해석. 형식이 다르면 `CM-005` |
| `application/dto/ArchiveImageKeys` | 임시·최종 키 생성을 한곳에 모은다 |
| `application/dto/` Command·Result | `CreateUploadUrlCommand`, `UploadUrlResult`, `SaveArchiveCommand`, `SaveArchiveResult` |
| `application/service/ArchiveUploadService` | 업로드 주소 발급 |
| `application/service/ArchiveSaveService` | S3 확인·복사와 정리. **트랜잭션 없음** |
| `application/service/ArchiveRecorder` | DB 기록만 담당. `@Transactional` |
| Repository 포트와 구현 | `findByMemberIdAndWorkIdForUpdate`, `existsByMemberIdAndWorkId`, `findSmallestEmptySlot`, `insertIfAbsent` |
| Controller·ApiDocs·요청 DTO | `POST /upload-urls`, `PUT /works/{workId}` |

`ArchiveSaveService`와 `ArchiveRecorder`를 한 클래스로 합치지 않는다. 같은 클래스 안의 호출에는 `@Transactional`이 적용되지 않는다.

## 업로드 주소 발급

1. 형식(`image/jpeg`, `image/png`)과 크기(이미지 10MB, 썸네일 1MB 이하)를 확인한다. 어긋나면 `INVALID_IMAGE`. 값은 iOS 합의 전 가정이다.
2. 새 작업인데 빈 칸이 없으면 `ARCHIVE_FULL`. 이미 저장된 작업이면 통과한다.
3. `Clock`의 현재 시각으로 `uploadId`를 만들고 주소 2개를 발급한다.

이 확인은 불필요한 업로드를 줄이는 용도다. 최종 판단은 저장할 때 한다.

## 저장

`ArchiveSaveService`
1. 임시 파일 2개를 확인한다. 하나라도 없으면 `UPLOADED_IMAGE_NOT_FOUND`, 형식·크기가 어긋나면 `INVALID_IMAGE`.
   단, 이 확인 전에 이미 같은 `uploadId`로 저장됐는지 먼저 본다. 저장됐으면 현재 결과를 반환한다. 임시 파일이 지워진 뒤의 재시도도 성공해야 한다.
2. 최종 경로로 복사한다.
3. `ArchiveRecorder.record(...)`를 호출한다.
4. 결과에 따라 정리한다. 삭제 실패는 `[ARCHIVE_IMAGE_DELETE_FAILED]` ERROR 로그만 남긴다.

| 결과 | 지울 파일 | 응답 |
|---|---|---|
| `CREATED` | 임시 | 201 |
| `REPLACED` | 임시, 교체 전 최종 파일 | 200 |
| `ALREADY_SAVED` (같은 `uploadId`) | 임시 | 200, 현재 결과 |
| `STALE` (발급 시각이 `savedAt`보다 이전) | 임시, 방금 복사한 파일 | 200, 현재 결과 |
| `ARCHIVE_FULL` 예외 | 임시, 방금 복사한 파일 | 409 |
| 그 밖의 예외 | 없음 | 그대로 전파 |

`ArchiveRecorder`는 `00-design.md`의 "동시 저장" 순서를 그대로 따른다.

- 빈 칸 조회: `generate_series(1, 100)`에서 사용하지 않는 가장 작은 번호. 없으면 빈 값
- INSERT는 네이티브 쿼리라 Auditing이 적용되지 않는다. `created_at`을 직접 넣는다
- INSERT 뒤 `archiveId`는 잠금 조회로 다시 읽는다
- 잠금 조회 전에 같은 행을 일반 조회로 읽지 않는다. 영속성 컨텍스트의 옛 값이 반환된다
- `themeName`은 공백이 아니고 80자 이하, `themeId`는 양수

## 먼저 작성할 테스트

- `UploadIdTest`, `ArchiveImageKeysTest`
- `ArchiveUploadServiceTest`: 100개일 때 신규 거절, 기존 작업 허용, 형식·크기 거부
- `ArchiveSaveServiceTest` (mock): 위 결과 표의 여섯 줄을 각각 검증. 특히 원인을 모르는 예외에서 파일을 지우지 않는지, 삭제 실패가 응답에 영향을 주지 않는지
- `ArchiveSaveIntegrationTest` (PostgreSQL, 저장소는 mock)
  - 빈 칸이 1, 3이면 1을 쓴다
  - 99개에서 서로 다른 작업 2개를 동시에 저장하면 하나만 성공하고 하나는 `ARCHIVE_FULL`
  - 90개에서 서로 다른 작업 5개를 동시에 저장하면 모두 성공하고 칸이 겹치지 않는다. 실패하면 반복 횟수를 늘려 넘기지 말고 원인을 찾는다
  - 같은 작업을 동시에 저장하면 한 행만 남고 더 늦은 발급 시각의 결과가 남는다
  - 100개에서 기존 작업 교체는 성공하고 칸 번호와 `archiveId`가 유지된다
- Controller: 201·200 구분, 400, 409, 401, 비회원 403

동시성 테스트는 형식을 기존 `ArchiveCapacityIntegrationTest`(`CyclicBarrier`)에 맞추고 시간 제한을 둔다.

## 검증

```bash
./gradlew :framey-application:archive-service:check
```

동시성 테스트는 추가로 10번 반복해 간헐적 실패가 없는지 확인한다.

## 완료 조건

- 검증과 반복 실행이 통과한다
- S3 호출이 트랜잭션 안에서 일어나지 않는다

커밋: `feat: 보관함 업로드 주소 발급 API 구현`, `feat: 보관함 저장·교체 API 구현`
