# 4단계: 삭제 API

목표: 상세 화면에서 항목을 지우고 빈 칸을 다시 쓸 수 있게 한다. 노션 ARCHIVE-04. 복구 기능은 없다.

## 만들 파일

| 파일 | 내용 |
|---|---|
| `application/service/ArchiveDeleteService` | 트랜잭션 없음. DB 삭제 뒤 파일 삭제 |
| `application/service/ArchiveRecorder` | `delete(memberId, archiveId)` 추가. 지운 항목의 파일 키를 반환 |
| Repository 포트와 구현 | `findByIdAndMemberIdForUpdate`, `delete` |
| Controller·ApiDocs | `DELETE /api/v1/archives/{archiveId}` → `success(SuccessCode.DELETED)` |

## 구현 기준

- DB를 먼저 지우고 커밋한 뒤 S3를 지운다. S3 실패는 로그만 남기고 200으로 응답한다.
- 없거나 다른 회원의 항목이면 `ARCHIVE_NOT_FOUND`. 이미 지운 항목을 다시 지워도 같다.

## 먼저 작성할 테스트

- `ArchiveDeleteServiceTest`: DB 삭제 후 파일 삭제 순서, DB 실패 시 파일을 지우지 않음, S3 실패해도 성공
- 통합: 100개에서 하나를 지우면 그 칸 번호로 새 작업이 저장된다. 삭제와 교체가 동시에 일어나도 오류 없이 하나의 결과로 끝난다
- Controller: 200, 404, 다른 회원 404, 401, 비회원 403

## 검증

```bash
./gradlew :framey-application:archive-service:check
```

커밋: `feat: 보관함 삭제 API 구현`
