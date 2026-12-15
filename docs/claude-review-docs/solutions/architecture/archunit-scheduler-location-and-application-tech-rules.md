---
title: @Scheduled 위치와 application 계층 기술 비의존을 ArchUnit으로 강제
category: architecture
tags: [archunit, scheduler, layering, application]
issue: 14
pr: 16
applied_to:
  - CLAUDE.md
---

# @Scheduled 위치와 application 계층 기술 비의존을 ArchUnit으로 강제

## 증상

- `@Scheduled`를 어느 패키지에 둘지 규칙이 문서에만 있고 자동 검증이 없었다.
- application 계층이 JPA, Spring Data, AMQP 같은 기술 타입에 의존해도 빌드가 막지 않았다.

## 원인

- 팀 공통 ArchUnit 규칙이 서비스 간 의존, Controller·Handler 의존, `framey.jpa` 독립성까지만 다뤘다.

## 해결

- 3개 서비스의 `TeamArchitectureRulesTest`와 `MessagingArchitectureTest`에 두 규칙을 추가했다.
  - `@Scheduled`·`@Schedules` 메서드는 `..infrastructure.scheduler..`에만 둔다.
  - `..application..`은 `jakarta/javax.persistence`, Hibernate, Spring ORM JPA, Spring Data, Spring AMQP, RabbitMQ Client에 의존하지 않는다. Spring 트랜잭션 추상화는 허용한다.
- 아직 클래스가 없는 패키지가 있어 `.allowEmptyShould(true)`를 쓴다.

## 재발 방지

- 팀 공통 검증 대상 목록과 구현 위치를 `CLAUDE.md`의 Architecture Rules에 갱신했다.
- 공통 규칙의 추가·수정은 팀 합의 후 테스트와 문서를 함께 갱신한다. 새 서비스를 추가하면 `TeamArchitectureRulesTest`에 같은 규칙을 포함한다.
- ArchUnit은 정적 의존만 본다. 트랜잭션 경계의 의미와 이벤트 계약 호환성은 리뷰와 Claude 검증에 남긴다.
