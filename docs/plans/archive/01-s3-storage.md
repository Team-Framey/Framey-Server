# 1단계: S3 연동

목표: 업로드 주소 발급, 파일 확인, 복사, 조회 주소 발급, 삭제를 `ArchiveImageStorage` 포트 뒤에 둔다. 실제 버킷이 없어도 완료할 수 있다.

먼저 읽기: `.claude/skills/inter-service-communication/SKILL.md` 3절(HTTP), `.claude/skills/persistence/SKILL.md`

## 만들 파일

패키지 루트는 `framey.archive`.

| 파일 | 내용 |
|---|---|
| `application/port/out/ArchiveImageStorage` | 아래 메서드. AWS 타입을 노출하지 않는다 |
| `application/dto/ImageFile` | `contentType`, `contentLength` |
| `application/dto/PresignedUrl` | `url`, `expiresAt` |
| `infrastructure/storage/S3StorageProperties` | `framey.archive.s3` — `bucket`, `region`, `uploadUrlTtl`(10m), `viewUrlTtl`(1h), `connectTimeout`(2s), `readTimeout`(5s) |
| `infrastructure/storage/S3Configuration` | `S3Client`, `S3Presigner` 빈. 자격 증명은 SDK 기본 순서를 쓰고 키를 설정에 두지 않는다 |
| `infrastructure/storage/S3ArchiveImageStorage` | 포트 구현 |

```java
public interface ArchiveImageStorage {
    PresignedUrl createUploadUrl(String key, ImageFile file);
    PresignedUrl createViewUrl(String key);
    Optional<ImageFile> find(String key);
    void copy(String sourceKey, String targetKey);
    void delete(Collection<String> keys);
    void deleteByPrefix(String prefix);
}
```

## 의존성 (`archive-service/build.gradle`)

```groovy
implementation platform('software.amazon.awssdk:bom:2.61.7')
implementation('software.amazon.awssdk:s3') {
    exclude group: 'software.amazon.awssdk', module: 'netty-nio-client'
    exclude group: 'software.amazon.awssdk', module: 'apache-client'
}
implementation 'software.amazon.awssdk:url-connection-client'
```

제외한 모듈 이름은 `dependencies` 태스크로 실제 이름을 확인한다. 이름이 다르면 맞춘다.

## 구현 기준

- 업로드 주소에는 `Content-Type`과 `Content-Length`를 서명에 넣어, 신고한 것과 다른 파일을 올리지 못하게 한다.
- SDK가 체크섬 헤더를 서명에 추가하면 앱 업로드가 실패한다. 서명된 헤더 목록을 테스트로 고정한다.
- `find`: 없으면(404) `Optional.empty()`.
- `deleteByPrefix`: 1,000개씩 나눠 조회·삭제한다. 접두어가 비어 있거나 `/`로 끝나지 않으면 `IllegalArgumentException`. `archives/1`이 `archives/10/`까지 지우는 사고를 막는다.
- `delete`, `deleteByPrefix`: S3가 200으로 응답해도 본문에 개별 오류가 있을 수 있으므로 `errors()`를 확인한다.
- 연결 실패, 시간 초과, 5xx는 `BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE)`로 바꾸고 원인을 로그로 남긴다. 403 같은 설정 오류는 바꾸지 않고 그대로 던진다.
- presigned URL은 로그에 남기지 않는다.

## 환경 설정

| 파일 | 변경 |
|---|---|
| archive `application-local.yaml` | `framey.archive.s3.bucket: ${LOCAL_S3_BUCKET}`, `region: ${LOCAL_S3_REGION}` |
| archive `application-dev.yaml` | `DEV_S3_BUCKET`, `DEV_S3_REGION` |
| archive `application-test.yaml` | `framey-archive-test`, `ap-northeast-2`를 직접 적는다 |
| `framey-env/local.env.example`, `dev.env.example` | 키 2개씩 추가 |
| dev Compose의 `archive-dev.environment` | `${DEV_S3_BUCKET:?DEV_S3_BUCKET is required}` 형식. 공통 앵커에는 넣지 않는다 |
| dev 배포 workflow | `env`에 `vars.DEV_S3_BUCKET`, `vars.DEV_S3_REGION`, `envs` 목록에도 추가 |
| `deploy-dev.sh`의 `require_environment` | 앱 배포 블록에 2개 추가 |
| `framey-infrastructure/tests/test_deploy_workflow.py` | `deploy()`의 기본 환경에 2개 추가, 누락 시 중단되는 테스트 추가 |

롤백 스냅샷이나 문서가 필수 변수 목록을 따로 들고 있는지 `DEV_JWT_PUBLIC_KEY`로 검색해 같은 자리를 모두 맞춘다. `CLAUDE.md`는 고치지 말고 바꿀 문장을 보고에 제안한다.

## 먼저 작성할 테스트

- `S3ArchiveImageStorageTest` (네트워크 없음, `S3Client`는 mock, 서명은 가짜 자격 증명)
  - 업로드 주소의 경로, 만료 시간, 서명된 헤더
  - 조회 주소의 경로와 만료 시간
  - 없는 파일은 빈 값, 연결 실패는 `CM-007`, 403은 그대로 전파
  - 삭제 응답에 개별 오류가 있으면 실패로 처리
  - 접두어 삭제의 페이지 넘김, 잘못된 접두어 거부
- `S3StoragePropertiesTest`: 버킷이 비어 있으면 기동 실패

## 검증

```bash
./gradlew :framey-application:archive-service:check
python -m unittest discover -s framey-infrastructure/tests -p "test_*.py"
```

Python 테스트가 Windows에서 실행되지 않으면 CI에서 확인할 항목으로 보고한다.

## 완료 조건

- 위 검증이 통과한다
- `application` 패키지에 `software.amazon` import가 없다

커밋: `feat: 보관함 이미지 S3 저장소 연동`, `ci: 보관함 S3 환경 변수를 DEV 배포에 추가`
