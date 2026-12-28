## Framey Server Repository

> 사진 선택만으로 인스타그램 스토리에 최적화된 콜라주를 자동으로 완성해 주는 서비스, FRAMEY의 서버 레포지토리입니다.

### 🛠️ Tech Stack

![Java](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-FF6600?logo=rabbitmq&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white)
![Nginx](https://img.shields.io/badge/Nginx-009639?logo=nginx&logoColor=white)
![GitHub Actions](https://img.shields.io/badge/GitHub%20Actions-2088FF?logo=githubactions&logoColor=white)
![AWS](https://img.shields.io/badge/AWS-EC2%20%7C%20RDS%20%7C%20S3%20%7C%20ECR-232F3E?logo=amazonwebservices&logoColor=white)
<br>
![Prometheus](https://img.shields.io/badge/Prometheus-E6522C?logo=prometheus&logoColor=white)
![Grafana](https://img.shields.io/badge/Grafana-F46800?logo=grafana&logoColor=white)
![k6](https://img.shields.io/badge/k6-7D64FF?logo=k6&logoColor=white)

### 🧑🏻‍💻 Contributors - Developers

| <a href="https://github.com/young0311"><img src="https://github.com/young0311.png" alt="양화영 GitHub 프로필" width="120" height="120"></a> | <a href="https://github.com/welikeWatermelon"><img src="https://github.com/welikeWatermelon.png" alt="김영준 GitHub 프로필" width="120" height="120"></a> |
|:---:|:---:|
| **양화영 (Lead)** | **김영준** |

### 🧱 Repository & Module Structure

```text
server/
├── .claude/
├── .githooks/
├── .github/
├── docs/
│   ├── guide-docs/
│   │   ├── common-docs/
│   │   └── infrastructure-docs/
│   └── claude-review-docs/
│       ├── plans/
│       └── solutions/
├── CLAUDE.md
├── COMPOUND_ENGINEERING.md
│
├── framey-common/
│   ├── framey-exception    # 오류 코드, 오류 종류, 업무 예외
│   ├── framey-web          # 공통 응답, 예외 처리, Swagger
│   ├── framey-jpa          # JPA 공통 기반
│   ├── framey-messaging    # RabbitMQ, Transactional Outbox
│   ├── framey-redis        # Redis 재시도 자동 구성
│   └── framey-security     # 토큰 검증, 세션 확인, 요청 제한
│
├── framey-monitoring/      # 모니터링 및 로깅
│
├── framey-application/
│   ├── member-service      # 회원, 약관, 세션, 비회원 토큰 (8081)
│   ├── collage-service     # 테마, 프레임, 사진 슬롯 (8082)
│   └── archive-service     # 콜라주 보관함 (8083)
│
└── framey-infrastructure/  # 인프라 및 배포 설정
```

#### Module Dependencies

```text
member-service  ──┐
collage-service ──┼──▶ framey-web, framey-jpa, framey-monitoring
archive-service ──┘

member-service ──▶ framey-messaging ──▶ framey-jpa
member-service ──▶ framey-redis
모든 서비스    ──▶ framey-security  ──▶ framey-web ──▶ framey-exception
```

* 각 서비스는 독립적으로 실행 및 배포합니다.
* 서비스 간 직접적인 모듈 의존성을 허용하지 않습니다.
* 공통 기능은 공유 모듈을 통해 제공합니다.
* `framey-web`은 웹 기술에 의존하지 않는 `framey-exception` 위에서 HTTP 응답을 만듭니다.
* 메시징 모듈은 `framey-web` 및 개별 서비스에 의존하지 않습니다.

#### Service Communication

| 통신 방식 | 기술 | 역할 |
| --- | --- | --- |
| 비동기 통신 | RabbitMQ | 서비스 간 이벤트 전달 |
| 동기 통신 | HTTP | 서비스 간 세션 확인, 외부 시스템 요청 |
| 내부 이벤트 | Spring ApplicationEvent | 동일 서비스 내부 이벤트 처리 |
| 이벤트 발행 보장 | Transactional Outbox | 트랜잭션과 이벤트 기록의 원자성 확보 및 재발행 |

### 🤖 Claude Architecture

> Claude Code를 단순 코드 생성 도구가 아닌 팀의 코드 품질 루프에 통합된 에이전트로 운영합니다.

<p align="center">
  <img
    src="https://github.com/user-attachments/assets/3b054703-8a7b-4af0-a14e-c01d24d44110"
    alt="framey-ai-workflow"
    width="100%"
  />
</p>

| Layer | Components | Description |
| --- | --- | --- |
| Rule Layer | `CLAUDE.md` | 프로젝트 컨벤션, 금지 패턴, 아키텍처 규칙 정의 |
| Execution Layer | Skills / Commands | API, 도메인, 영속성, 서비스 간 통신 설계 및 반복 작업 자동화 |
| Local Harness | Git Hooks | Checkstyle 및 빌드 검증을 통한 커밋·푸시 단계 품질 관리 |
| Remote Harness | GitHub Actions / CodeRabbit | 테스트, ArchUnit, JaCoCo, SonarCloud 및 PR 코드 리뷰 |
| Review-Feedback Loop | Claude Architecture Review | 병합 커밋 기반 아키텍처 사후 검증 및 개선 Issue 자동 생성 |
| Compounding Layer | `@claude compound` / `verify-compound.sh` | 문제 해결 기록 축적 및 재사용 가능한 규칙을 CLAUDE.md와 Skills에 반영 |

### 🚀 CI/CD

| Workflow | Trigger | Description |
| --- | --- | --- |
| `ci.yml` | PR → dev/main | 애플리케이션 검증(Checkstyle, 테스트, ArchUnit, SonarCloud), Docker 이미지 빌드, 인프라 회귀 테스트를 `CI Required`로 집계 |
| `cd-dev.yml` | Push → dev | `compile`(CI 재사용) 통과 후 `deploy`: 변경된 서비스만 SSH 배포, 결과를 Discord로 알림 |
| `ai-architecture-review.yml` | PR Merge → dev | 병합 커밋 기준 아키텍처 사후 검증 및 개선 Issue 생성 |
| `ai-compound.yml` / `ai-compound-badge.yml` | `@claude compound` / PR | 문제 해결 기록 생성 및 검증, 통과 시 배지 표시 |

#### Dev Deployment Flow

```text
Push to dev
    │
    ▼
변경 파일 분석 (마지막 성공 SHA 기준)
    │
    ▼
Docker Network 및 환경변수 검증
    │
    ▼
RabbitMQ 실행 상태 및 인증 검증
    │
    ▼
Redis 실행 상태 및 인증 검증
    │
    ▼
변경된 서비스만 Build & Deploy
    │
    ▼
Spring Boot Health Check
    │
    ▼
Nginx 설정 검증 및 Reload
    │
    ▼
HTTPS 및 OpenAPI 검증
    │
    ▼
배포 성공 SHA 기록
```

* 마지막 성공 배포 SHA를 기준으로 변경된 서비스만 선택적으로 배포합니다.
* 공통 모듈 변경 시 모든 애플리케이션 서비스를 배포합니다.
* RabbitMQ와 Redis는 애플리케이션과 분리된 독립 Compose로 관리합니다.
* 모든 헬스체크 및 외부 접속 검증을 통과한 경우에만 배포 성공 SHA를 기록합니다.

### Document
* [Development Environment Setup Guide](https://github.com/Team-Framey/Framey-Server/wiki/%EA%B0%9C%EB%B0%9C-%ED%99%98%EA%B2%BD-%EC%84%B8%ED%8C%85-%EA%B0%80%EC%9D%B4%EB%93%9C%EB%9D%BC%EC%9D%B8)
* [Git & Code Convention](https://github.com/Team-Framey/Framey-Server/wiki/Git-Convention-&-Code-Quality)
* [Framey Server AI Tool](https://github.com/Team-Framey/Framey-Server/wiki/Framey-Server-AI-Tool)
* [DEV 인프라·CI·배포 운영](docs/guide-docs/infrastructure-docs/DEV인프라구성.md)
* [Claude Project Instructions](CLAUDE.md)
* [Compound Engineering Guidelines](COMPOUND_ENGINEERING.md)
* [Compound Plans](docs/claude-review-docs/plans/)
* [Compound Solutions](docs/claude-review-docs/solutions/)
