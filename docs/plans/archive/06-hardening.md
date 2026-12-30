# 6단계: 장애·남용 대비 보강

2026-12-27 점검에서 찾은 문제 세 가지를 고친다. 결정 배경과 대안은 `docs/guide-docs/archive-docs/보관함설계결정문서.md`에 남긴다.
범위는 `archive-service`와 그 접속 설정(dev Compose, env 예시, 인프라 문서)이다. 공유 모듈, 다른 서비스, V1~V5는 바꾸지 않는다. push하지 않는다.

- [x] ③ 이미지 삭제 보장
- [x] ① S3 제한 시간, 동시 저장 수 제한
- [x] ② 업로드 주소 발급 제한
- [x] 문서, 전체 검증, 전후 비교

## ③ 이미지 삭제 보장

- `V6__create_image_deletion.sql`: `archive_image_deletion`(deletion_id, member_id, work_id, image_key, thumbnail_key, attempts, next_attempt_at, created_at). `next_attempt_at` 인덱스.
- 저장·교체·삭제와 같은 트랜잭션에서 지울 파일을 기록한다. 요청 처리 중에는 S3 삭제를 호출하지 않는다.

| 상황 | 지울 파일 |
|---|---|
| 새로 저장 | 임시 |
| 교체 | 임시, 교체 전 파일 |
| 이미 저장된 업로드(기록 중 발견) | 방금 복사한 파일 |
| 이전 업로드라 반영하지 않음 | 임시, 방금 복사한 파일 |
| 가득 참 | 임시, 방금 복사한 파일(별도 트랜잭션) |
| 복사·기록 중 다른 오류 | 방금 복사한 파일(별도 트랜잭션) |
| 삭제 | 그 항목의 파일 |

- 복사할 때마다 새 경로를 쓴다: `archives/{memberId}/{workId}/{uploadId}/{copyId}/{image,thumbnail}`. 한 번 지울 대상이 된 경로는 다시 쓰이지 않는다.
- 정리 작업(10초 간격, 한 번에 최대 500건): 한 건 선점(`FOR UPDATE SKIP LOCKED`, 다음 시도 시각을 미리 미룸) → 사용 중인 경로면 건너뜀 → S3 삭제 → 기록 삭제. 실패하면 그 회차를 멈춘다. 간격은 1분부터 두 배씩, 최대 1시간. 10번째부터 `[ARCHIVE_IMAGE_DELETE_FAILED]` ERROR 로그.

## ① S3 제한 시간, 동시 저장 수 제한

- `callTimeout` 5초(재시도 포함), `attemptTimeout` 2초, `connectTimeout` 1초, `readTimeout` 2초.
- 저장은 서버 한 대에서 동시에 20개까지. 넘으면 기다리지 않고 503 `CM-007`.

## ② 업로드 주소 발급 제한

- 회원당 1분 10번, 하루 100번. 넘으면 429 `CM-008`과 `Retry-After`.
- `framey-security`의 `RedisRateLimiter`를 그대로 쓴다. Redis 장애 때는 제한 없이 발급하고 로그를 남긴다. Redis 상태는 archive 헬스 체크에 넣지 않는다.
