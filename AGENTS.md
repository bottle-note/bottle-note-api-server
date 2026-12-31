# AGENTS.md

This file provides shared project instructions for Codex and Claude Code.

> Also read your tool's personal instructions file if it exists in the same directory. Use `AGENTS.personal.md` for Codex and `CLAUDE.personal.md` for Claude Code.
> **Team instructions take priority over personal instructions when they conflict.**

## User Instructions

- Always respond in Korean regardless of question language.
- If the user asks in English and there are grammar errors, provide grammar feedback in the response.
- For complex or ambiguous questions, include a summary of your understanding in the response.
- Keep answers clear and concise (3-5 lines recommended).
- When code examples are needed, show only the relevant scope; use step-by-step presentation when requested.
- When writing code, keep comments to a single brief line.
- When modifying existing code, always follow the project's existing patterns and conventions.
- When multiple files need changes, list the files to be modified upfront.
- For error resolution, present a step-by-step approach.
- When multiple solutions exist, recommend the one most fitting the project context first.

## Project Overview

- **Stack**: Spring Boot 3.4.11, Java 21, MySQL, Redis, QueryDSL
- **Architecture**: DDD-based multi-module structure
- **Core Domains**: alcohols, user, review, rating, support, history, picks, like

## 모듈 구조

현재 `settings.gradle`에는 16개 모듈이 있다. `bottlenote-mono`의 소스와 build 설정은 제거했다. Gradle 프로젝트명에는 `bottlenote-` 접두사를 붙인다.

| 모듈 | 소유하는 코드 |
|---|---|
| api / batch | 실행 앱 2개. api(모듈 `bottlenote-api`, 옛 `bottlenote-product-api`)는 admin API(`/admin/api/**`, Kotlin)를 흡수한 통합 앱이며 Product·Admin의 화면별 복합 조회와 응답 조합도 소유한다. admin-api 모듈은 제거했다 |
| foundation | 업무 타입과 업무 테이블을 모르는 공통 기반, 공통 예외·페이징·JPA 설정·외부 연동 |
| user | 사용자·인증·약관·차단·감사자·마스킹 |
| alcohol | 주류·속성·기존 큐레이션(AdminCurationService)·수입 정보와 주류 병합 계약 |
| storage | 파일·이미지·리소스 기록 |
| community | 리뷰·별점·좋아요·찜과 관련 웹 변환 설정 |
| history | 활동 이력과 Redis 주류 조회 이력 |
| support | 문의와 일일 리포트 |
| notification | 알림과 수신 설정 |
| analytics | 방문·통계 |
| content | 배너·캠페인·스펙 기반 큐레이션(AdminSpecBasedCurationService) |
| access-control | IP 접근 제어 |
| vision | 라벨 사진 분석 파이프라인(전처리·판독·매칭)과 분석 기록·등록 요청 |
| observability | 관측 공통 기능 |
| test-support | 업무를 모르는 컨테이너 설정·데이터 정리·webhook 테스트 대역 |

실행 앱 2개는 루트에 둔다. 업무 모듈 11개는 `module-domains/{이름}`, foundation·observability·test-support는 `module-shared/{이름}`에 둔다. `settings.gradle`에서 각 폴더를 기존 Gradle 프로젝트명에 `projectDir`로 연결한다.

모듈명은 패키지명과 같지 않을 수 있다. 파일 위치와 build 의존을 함께 확인한다. `query`와 `web-support` 모듈은 만들지 않았다. 조회는 사용하는 앱에 두고, 인증과 마스킹은 user에, 별점 규칙과 웹 변환 설정은 community에 두었다.

운영 코드의 허용 방향은 다음과 같다. 화살표는 왼쪽이 오른쪽 타입을 사용한다는 뜻이며 업무의 중요도와 무관하다. 모든 업무 라이브러리는 foundation을 `api`로 공개하고, 그 밖의 업무 간 의존은 `implementation`으로 선언한다.

- foundation → observability
- user, alcohol, analytics → foundation
- storage → foundation, user
- community → foundation, user, alcohol, storage, observability
- history → foundation, user, alcohol, community, observability
- support → foundation, user, community
- notification → foundation, user, community, support
- content → foundation, user, alcohol, community, analytics
- access-control → foundation, user
- vision → foundation, alcohol, storage

Product는 필요한 업무 라이브러리를 직접 선언하며, 흡수한 admin API도 같은 선언을 쓴다. Product와 Batch는 서로를 의존하지 않는다. Batch main은 foundation, alcohol, community, support를 직접 선언하고 test에서는 user도 직접 쓴다.

공개 계약, 앱 복합 조회, 이벤트는 [협력 ADR](<adr/2026.11.17 모듈 간 협력은 공개 계약과 단방향 의존으로 구성한다.md>)을 따른다. Gradle 의존으로 업무 내부의 public 클래스까지 숨길 수는 없다. api의 `ModuleBoundaryRules`는 모듈 의존 방향, 서비스 허용 목록, 다른 모듈의 `.repository` 패키지에 있는 일부 쓰기 메서드 호출을 검사한다. 도메인 포트와 JPA 변경 감지에서 발생하는 쓰기는 코드 리뷰에서 확인한다.

업무 모듈 분리는 실행 앱과 DB 구성을 유지한다. Admin 앱의 배포 단위를 통합한 결정은 [Admin 흡수 ADR](<adr/2026.11.19 admin API를 product 배포 단위로 흡수하고 섀도우 검증 뒤 admin 앱을 제거한다.md>)을 따른다.

## 빌드 및 실행

```bash
# 서브모듈 초기화 (최초 클론 후 필수)
git submodule update --init --checkout --recursive

./gradlew build                 # 전체 빌드
./gradlew test                  # 기본 테스트 (integration, admin_integration 제외)
./gradlew unit_test             # 단위 테스트 (@Tag("unit"))
./gradlew integration_test      # 통합 테스트 (@Tag("integration"))
./gradlew check_rule_test       # 아키텍처 규칙 테스트 (@Tag("rule"))
./gradlew admin_integration_test # admin API 통합 테스트 (@Tag("admin_integration"), api 모듈)
./gradlew bootRun               # 애플리케이션 실행

# api 모듈 (product·admin API 통합 앱)
./gradlew :bottlenote-api:build                   # 통합 앱 빌드
./gradlew :bottlenote-api:admin_integration_test  # admin API 통합 테스트만 실행
./gradlew :bottlenote-api:bootRun                 # 통합 앱 실행 (/api/**, /admin/api/**)
```

### 서브모듈

- **git.schema**: 공용 Flyway 마이그레이션을 관리하는 서브모듈. 빌드와 통합 테스트 실행 전에 초기화한다.
- **git.environment-variables**: 환경 설정과 배포 서명 입력을 담은 비공개 서브모듈.
- 두 서브모듈은 상위 저장소에 기록된 커밋으로 체크아웃한다. API와 관련 테스트는 `git.schema`의 체크아웃과 SQL 파일을 포인터가 가리키는 Git 트리와 대조한다.
- CI의 비공개 서브모듈 체크아웃은 저장소 내부 브랜치의 PR과 이 저장소에서 실행한 push·수동 CI에 허용한다. 외부 포크 PR은 비공개 입력이 필요한 필수 검사를 통과할 수 없다.

## 배포 및 실행 인프라

- 운영·개발 모두 Kubernetes에서 돌아가고 GitOps로 배포한다. k8s 매니페스트는 이 저장소가 아니라 별도 저장소에 있다.
- **애플리케이션 인스턴스는 다중이다.** 요청 카운팅, 분산 잠금, 중복 억제, 스케줄 단일 실행 같은 것을 JVM 로컬 상태(static 필드, 인메모리 캐시)로 구현하면 안 된다. Redis 등 공유 저장소를 쓴다.
- 앞단 게이트웨이가 클라이언트를 통해 들어온 `X-Forwarded-For`를 제거하고 실제 접속 주소로 다시 채운다. 따라서 앱이 받는 XFF는 신뢰할 수 있다.

### 배포 방법

배포는 모두 GitHub Actions로 수행한다. **로컬에서 이미지 빌드·푸시·매니페스트 수정을 직접 하지 않는다.**

| 대상 | 워크플로 | 트리거 |
|------|---------|--------|
| api (운영·Release PR) | `release_pr_create.yml` → `release_pr_merged.yml` → `deploy_release_applications.yml` | `releases/**` 대상 Release PR 생성·병합 후 검증 통과 (표준 경로) |
| api (운영·핫픽스) | `release_pr_create.yml`(release_type=hotfix) → `hotfix_pr_merged.yml` → `deploy_release_applications.yml` | `hotfixes/**` 대상 핫픽스 PR 병합 후 검증 통과 |
| api (개발, 통합 이미지 `bottlenote-api`) | `deploy_development_applications.yml` | main CI 성공 시 자동, 또는 수동 dispatch |
| batch | `deploy_batch.yml` | 수동 dispatch (`environment`, `version` 입력) |

운영과 개발 모두 통합 `api` Deployment 하나로 돌고, `product-api`·`admin-api` Service는 api Pod를 가리킨다. 운영 배포 단위는 `api` 하나이며(2026.11.21), Release PR 생성 워크플로에는 배포 단위 입력이 없으며 PR 마커에는 `api`가 고정으로 들어간다. 운영 이미지는 `bottlenote-api`(`api_<YYYY.MM.DD.N>`, 채널 `api_latest_production`), 배포 태그는 `deployed/api/<키>`다. 예전 `deployed/product`·`deployed/admin` 태그는 이력으로만 남고, api 단위의 첫 배포 태그가 생기기 전에는 핫픽스를 시작할 수 없다. 배포 워크플로는 소스에 있는 모듈(`bottlenote-api` 또는 이름을 바꾸기 전 `bottlenote-product-api`)을 찾아 빌드한다. 개발은 api 모듈 jar를 `bottlenote-api` 이미지(`api_<short sha>`, 채널 태그 `api_latest_development`)로 만들어 개발 `api` Deployment에 배포한다. 제약과 영향은 [릴리즈 지침](<릴리즈 지침.md>)을 따른다.

Release PR 경로는 검증된 `source_sha`, `release_key`, `deployment_mode`를 배포 워크플로에 전달한다. 병합 자체와 검증 통과를 구분하고, 배포 대상은 전달된 `source_sha`를 기준으로 확인한다.

`releases/**`와 `hotfixes/**` 브랜치는 수동으로 만들지 않고 `release_pr_create.yml`로만 생성한다. 핫픽스 브랜치는 main이 아니라 해당 배포 단위의 최신 `deployed/<단위>/<키>` 태그가 가리키는 커밋에서 잘린다. 생성된 PR의 실제 source 또는 동일 tree인 부모 SHA의 CI 성공을 병합 전에 확인한다. 일반 Release PR의 workflow 검증이 CI 성공까지 자동 보장하지는 않는다.

이미지는 `immutable 태그 push → Cosign 서명 → 검증 → 채널 태그 승격 → digest·서명 재검증` 순서로 공개한다. 배포에 성공하면 릴리즈 브랜치를 지우기 전에 배포 소스에 `deployed/<단위>/<YYYY-MM-DD>/<N>` annotated 태그를 찍는다. 이 태그가 배포 이력의 단일 기준이며 릴리즈 키 재사용의 최종 방어선이다. 근거는 [ADR](<adr/2026.09.10 배포 소스는 브랜치가 아니라 deployed 태그로 보관한다.md>)을 따른다. 승격 전 실패하면 채널의 기존 digest를 유지한다. 서비스별 핫픽스 지원 범위, source와 action 출처, 실패 대응은 [릴리즈 지침](<릴리즈 지침.md>)을 따른다.

```bash
# batch 배포 — version은 정확한 X.Y.Z, production은 main에서만 허용
gh workflow run deploy_batch.yml -f environment=production -f version=1.2.3

# 개발 환경 수동 배포
gh workflow run deploy_development_applications.yml
```

## 이슈 관리

이슈의 SSOT는 [bottle-note/workspace](https://github.com/bottle-note/workspace) 레포지토리다. 이슈를 등록할 때는 이 레포가 아니라 workspace를 사용한다. 연결된 이슈가 있거나 이슈 기반 구현을 수행할 때 해당 이슈를 먼저 확인한다. 이슈와 무관한 국소적인 수정에는 이슈 조회를 선행 절차로 강제하지 않는다. PR 본문에는 관련 이슈가 있을 때 `bottle-note/workspace#N` 형식으로 링크한다.

## Skills (Development Workflow)

사용자가 스킬을 지정하면 그 스킬을 먼저 적용한다. 요청에 맞는 절차가 분명하면 해당 스킬에서 바로 시작한다. 적용할 절차가 분명하지 않고 그 선택에 따라 변경 범위나 검증 방법이 달라지면 에이전트가 `workflow`를 참고한다. 사용자는 평소처럼 작업을 요청하거나 스킬을 직접 지정해도 된다.

| Command | Purpose | When to Use |
|---------|---------|-------------|
| `/workflow` | 개발 작업 절차 선택 | 직접 호출했거나, 어느 절차를 택하느냐에 따라 변경 범위나 검증 방법이 달라지고 적용할 절차가 불분명할 때 |
| `/define` | 요구사항 정리 | 명세 작성 요청, 기대 동작이나 공개 계약에 중요한 미결정 사항이 있을 때 |
| `/plan` | Task breakdown | 계획 요청, 복잡한 변경의 의존 관계 정리 |
| `/implement` | Implementation | 명확한 기능 구현·수정, 필요한 테스트 작성 |
| `/test` | Test creation | Unit, integration, OpenAPI quality tests |
| `/verify` | GitHub Actions verification | 기본은 CI 결과 확인, 로컬 검증은 명시 요청 시 |
| `/debug` | Systematic debugging | 원인 진단, 수정 요청이 있으면 수정·회귀 확인 |
| `/self-review` | Evidence-based review | 리뷰 요청, 허가된 변경의 자체 검토와 커밋 전 검토 |

구현에 필요한 테스트 작성과 자체 검토는 같은 요청 안에서 수행한다. 스킬 전환은 새로운 권한을 부여하지 않으며, 커밋·푸시·PR 및 로컬 전체 검증을 필수 후속 단계로 붙이지 않는다.

**Detailed patterns** for api implementation (including the absorbed admin API) are in skill reference files:
- `.agents/skills/implement/references/languages/java-spring.md` — Java/Spring 구현 패턴
- `.agents/skills/implement/references/languages/bottlenote-patterns.md` — 프로젝트 특화 패턴 (InMemory 갱신 체크리스트 등)
- `.agents/skills/test/references/testing/java.md` — Java 테스트 패턴

## 에이전트 지침과 스킬

Codex와 Claude Code는 이 파일을 프로젝트 공통 지침으로 사용한다. Claude Code 2.1.277 이상은 기본 설정에서 작업 디렉터리나 상위 경로에 `CLAUDE.md`, `.claude/CLAUDE.md`, `CLAUDE.local.md`가 없을 때 이 파일을 자동으로 읽는다. [Claude Code 공식 문서](https://code.claude.com/docs/en/memory#agentsmd)

Codex는 `.agents/skills`에서 스킬을 찾고 Claude Code는 `.claude/skills`에서 스킬을 찾는다. 스킬을 수정할 때는 두 디렉터리에 함께 반영한다.

- 두 skills 디렉터리의 배포 파일은 바이트 단위로 같아야 한다. `diff -r -x .DS_Store .agents/skills .claude/skills`로 확인하고, 스킬 파일 안에 특정 런타임의 디렉터리 경로를 하드코딩하지 않는다. 각 런타임의 로컬 설정과 OS 메타데이터는 비교 대상이 아니다.
- Skills 표에 적은 슬래시 커맨드는 실제 스킬 디렉터리로 존재해야 한다. 스킬을 제거하면 표에서도 지운다.
- 훅을 다시 도입한다면 머신 고유 절대경로와 런타임 전용 환경변수를 넣지 않는다. 저장소 루트는 `$(git rev-parse --show-toplevel)`로 구한다.

## 기술 지침과 명세 작성

- 프로젝트 지침, 스킬 절차, 기술 문서에는 ASD-STE100의 문장 원칙을 적용한다. 행위자와 적용 조건을 밝힌다. 한 문장에는 요구나 지시를 하나씩 적는다. 한 개념에는 같은 용어를 쓴다. [ASD-STE100](https://www.asd-ste100.org/about_STE.html)
- 기능 명세, API 계약, 도메인 규칙, 아키텍처 제약에는 RFC 2119·8174를 적용한다. 문서 앞에서 적용 기준을 밝힌다. `MUST`, `MUST NOT`, `SHOULD`, `SHOULD NOT`, `MAY`의 의미를 구분한다. 기존 계약의 요구 수준을 유지한다. 근거가 부족하면 미결로 적는다. [BCP 14](https://www.rfc-editor.org/info/bcp14/)
- 수용 기준에는 대상, 입력이나 상태, 관찰할 결과를 적는다. 경계값에는 단위와 포함 여부를 밝힌다. 오류를 검증할 때는 응답 상태와 함께 오류가 발생해야 하는 조건도 확인한다.

## 코드 작성 규칙

### 아키텍처 패턴

- **호출 구조**: Controller → 공개 진입점(Facade·command/query 서비스) → Service·Repository·Domain. 앱 복합 조회와 SPI는 협력 ADR을 따른다.
- **도메인별 패키지**: constant, controller, domain, dto, repository, service, facade, exception, event

업무 사이의 호출은 명시한 공개 계약으로 모은다. Facade는 그 방식 중 하나다. 앱의 공개 command/query 서비스와 복합 조회, 좁은 서비스 계약과 SPI도 실제 소유와 협력 ADR을 따른다. 단순히 호출을 전달하는 interface나 Facade를 모든 클래스에 추가하지 않는다. Gradle 의존과 ArchUnit은 각자 검사하는 범위가 다르며, 공개 계약의 의미는 코드 리뷰에서도 확인한다.

### 레이어 표준 15 (2026.11.17 모듈 구조 반영)

기존 레이어 원칙을 현재 모듈 소유와 공개 계약에 맞춰 적용한다. 규칙 검사는 실제 테스트에 적힌 범위를 강제한다.

1. 도메인 모델 != `@Entity`가 원칙이나, 구현 중복 제거를 위해 도메인 엔티티(JPA 엔티티)를 허용한다. 의도된 트레이드오프다.
2. 레포지토리는 2형으로 분리한다: 순수 자바 인터페이스인 도메인 레포지토리(포트) + 구현 레포지토리(JPA, QueryDSL, Redis).
3. 도메인 레포지토리 시그니처에 Spring Data 타입(`Page`, `Pageable`, `Slice`, `Sort`) 노출 금지. 페이징은 자체 타입(`KeysetPageResponse`, cursor criteria)을 쓴다.
4. 기술 세부사항(QueryDSL, EntityManager, Redis)은 구현 레포지토리 안에 격리하고 포트 밖으로 새지 않는다.
5. 소유는 물리 모듈과 source set으로 판단한다. 기존 패키지명과 FQN은 보존할 수 있으며 모듈명과 일치할 의무는 없다. 업무 코드는 소유 모듈에, 앱 복합 조회는 사용하는 앱에 둔다.
6. 다른 업무의 기능이 필요하면 해당 업무의 공개 계약을 호출한다. 앱 복합 조회의 읽기 전용 조인과 `storage`의 좁은 서비스 계약은 협력 ADR의 허용 범위를 따른다. 다른 업무의 저장소에 직접 쓰지 않는다. 기존에 사용하는 도메인 포트의 공개 여부가 명시돼 있지 않으면 계약 근거를 확인한다.
7. Facade interface와 별도 구현체는 기존 패턴으로 유지하되 일률적으로 강제하지 않는다. Product FollowQueryService처럼 서비스가 공개 Facade를 구현할 수 있다. 대체가 필요한 포트와 계약은 유지하며 모든 서비스에 전달용 interface를 만들지 않는다.
8. Controller는 해당 앱이 사용하는 공개 진입점을 호출한다. 공개 command/query 서비스 클래스와 앱 조회 서비스도 직접 주입할 수 있다. 업무 검증·VO 생성·트랜잭션 책임은 서비스에 두고 Controller에 옮기지 않는다.
9. 트랜잭션 경계와 업무 VO 생성·검증은 서비스가 소유한다. 여러 업무를 묶는 화면 응답은 사용하는 앱의 서비스와 조회 구현이 소유한다.
10. 테스트 더블은 Mockito가 아니라 포트와 공개 계약의 Fake/InMemory 구현을 쓴다.
11. 업무를 모르는 공통 예외·페이징·어노테이션은 foundation에 둔다. global/common이라는 패키지명만으로 공통 기반이라고 판단하지 않는다.
12. foundation은 업무 타입과 업무 테이블을 참조하지 않는다. user의 global.security, community의 global.rating과 WebConfig는 해당 업무 모듈 소유다. 패키지명에 global이 있다는 이유로 업무 참조를 금지하지 않는다.
13. 같은 트랜잭션에서 필요한 검증·잠금은 Facade·좁은 공개 서비스·SPI 등 정한 계약을 직접 호출한다. 이력·알림은 소유 업무의 이벤트로 전달하되 모든 리스너를 비동기로 만들지 않는다. 변환·저장 시점은 기존 트랜잭션 계약을 지킨다.
14. 업무 예외는 소유 업무 모듈에, 업무를 모르는 공통 예외 베이스는 foundation에 둔다.
15. 운영 코드는 테스트 코드를 모른다. 중립 테스트 인프라는 test-support, 업무 Factory·Fake·InMemory는 소유 모듈의 src/testFixtures, 앱 조합 fixture는 해당 앱의 src/test가 소유한다.

### 네이밍 컨벤션

- **클래스**: `{도메인명}Controller`, `Default{도메인명}Facade`, `Jpa{도메인명}Repository`, `{도메인명}Exception`
- **메서드**: get/find/search (조회), create/register (생성), update/modify/change (수정), delete/remove (삭제)

### 프로젝트 특화 어노테이션

| 어노테이션 | 위치 | 포함 | 용도 |
|---|---|---|---|
| `@FacadeService` | 구현체 `Default{도메인명}Facade`는 `{domain}.service`, 인터페이스는 `{domain}.facade`(공개 계약) | `@Service` | Facade 공개 계약의 기존 구현 패턴. 다른 공개 진입점과 SPI는 협력 ADR을 따른다 |
| `@DomainRepository` | `{domain}.domain` | 없음 (마커) | Spring/JPA 비의존 도메인 레포지토리 인터페이스 |
| `@JpaRepositoryImpl` | `{domain}.repository` | `@Repository` | 도메인 레포지토리의 JPA 구현체, 영속성 예외 변환 |
| `@DomainEventListener` | `{domain}.event` | `@Component` | 도메인 이벤트 리스너, `ProcessingType`으로 동기/비동기 지정 |
| `@ThirdPartyService` | `app.external` | `@Service` | AWS·외부 API 등 써드파티 연동 계층 |

> 코드 예시: `.agents/skills/implement/references/languages/java-spring.md`

### 예외 처리

- 도메인별 예외: `{도메인명}Exception`, `{도메인명}ExceptionCode`
- 전역 예외 핸들러: `@RestControllerAdvice`
- 통일된 응답: `GlobalResponse`

### 코드 스타일

- Lombok: `@Getter`, `@Builder`, `@RequiredArgsConstructor`
- 불변성: `record` 사용 (DTO), `final` 필드 선호
- 페이징: 현재 공통 구현인 `KeysetPageRequest`, `KeysetPageResponse`, `KeysetPagination`과 대상 API의 계약을 따른다.

## 테스트 작성 규칙

### 테스트 분류 및 네이밍

- `@Tag("unit")`: 단위 테스트, `@Tag("integration")`: 통합 테스트, `@Tag("rule")`: 아키텍처 규칙
- 클래스명: `{기능명}ServiceTest`, 메서드명: `{기능명}할_수_있다`
- `@DisplayName`: 한글로 테스트 목적 명시 (형식: `~할 때 ~한다`)

### 테스트 구조

- Given-When-Then 패턴 사용
- Fixture 클래스를 통한 테스트 데이터 관리
- TestContainers 사용 (실제 DB 환경)
- 테스트 데이터: 소유 업무 모듈 fixture의 `{도메인명}TestFactory`로 생성하고 test-support의 `DataInitializer`로 정리

### 단위 테스트 패턴

- **Fake/Stub 패턴 선호**: Mock 대신 InMemory 구현체 사용
- **네이밍**: `InMemory{도메인명}Repository`, `Fake{서비스명}`
- **위치**: 소유 업무 모듈의 `src/testFixtures/java`에 둔다. 필요한 fixture를 `testImplementation(testFixtures(project(":소유모듈")))`로 선택하며 앱 전용 헬퍼는 해당 앱 test에 둔다

### 통합 테스트 패턴

- **베이스 클래스**: `IntegrationTestSupport` 상속
- **API 테스트**: `MockMvcTester` 사용
- **테스트 데이터 생성**: `{도메인명}TestFactory` 사용

> 테스트 인프라·픽스처·테스트 예시는 `/test`의 `references/testing/java.md`를 참조한다.

### 이벤트 기반 아키텍처

- **이벤트 발행**: `ApplicationEventPublisher.publishEvent()`
- **이벤트 수신**: 동기 변환과 커밋 후 비동기 저장을 구분하며 모든 리스너에 `@Async`를 붙이지 않는다
- **이력 경로**: `HistoryRegistryListener`가 원래 트랜잭션에서 동기로 받아 `HistoryEventPublisher`를 통해 이력 metadata를 만든다. `HistoryListener`가 `AFTER_COMMIT`·`@Async`·`REQUIRES_NEW`로 저장한다
- **트랜잭션 분리**: 별도 저장 트랜잭션이 필요한 리스너에 `@Transactional(propagation = Propagation.REQUIRES_NEW)`를 사용한다
- **이벤트 클래스**: `{도메인명}{동작}Event` record로 정의

## 데이터베이스 설계

### 스키마 마이그레이션 (Flyway)

스키마는 Flyway가 애플리케이션 기동 시점에 적용한다. `ddl-auto`는 `validate`이며 Hibernate가 스키마를 생성하거나 변경하지 않는다. 엔티티를 바꾸면 마이그레이션도 함께 작성해야 하고, 그러지 않으면 기동 시 validate에서 실패한다.

- 마이그레이션 원본은 `git.schema/storage/db/migration/`에 둔다. api 모듈의 `processResources`는 고정 커밋의 SQL을 확인한 뒤 `classpath:db/migration`으로 복사한다.
- 설정은 `enabled: ${FLYWAY_ENABLED:true}`, `baseline-on-migrate: false`, `locations: classpath:db/migration`이다. 기존 스키마에 임의로 baseline을 잡지 않는다.
- batch 모듈은 `flyway.enabled=false`이며 배치 SQL은 Java 코드 안에 둔다(2026.09.22 ADR). Batch 테스트는 V14·V20, Vision 매핑 테스트는 V33·V34를 `git.schema`에서 읽는다.
- 통합 테스트도 `flyway.enabled=true`로 동작한다. TestContainers 스키마 역시 Flyway가 만들며, 별도 init 스크립트를 쓰지 않는다.
- 전환을 마칠 때까지 새 마이그레이션 작성을 멈춘다. 전환이 끝나면 새 마이그레이션은 `bottle-note/schema`에 작성하고 `main`에 반영한다. 작성 절차는 [schema의 최신 main 지침](https://github.com/bottle-note/schema/blob/main/AGENTS.md)을 따른다. 검증을 마친 커밋으로 API 저장소의 `git.schema` 포인터를 갱신한다.

### JPA 엔티티

- `BaseEntity` 상속 (공통 필드)
- 복합 키: `@Embeddable` 사용
- 엔티티 필터링: Hibernate `@Filter` 활용

### 레포지토리 계층 구조

레이어 표준 2·4가 원칙이다: 포트(순수 인터페이스)와 구현을 분리하고, 기술 세부사항은 구현 안에 격리한다.

1. **도메인 레포지토리** (필수): `{도메인명}Repository`, `{domain}.domain` 위치, `@DomainRepository`는 선택. Spring/JPA 비의존 순수 인터페이스이며 Service는 여기에만 의존한다.
2. **JPA 레포지토리** (필수): `Jpa{도메인명}Repository`, `{domain}.repository` 위치, `@JpaRepositoryImpl` 필수. `JpaRepository<T, ID>` 상속 + 도메인 레포지토리 구현. 단순 조회는 메서드 쿼리 또는 `@Query` JPQL로 해결한다.
3. **QueryDSL 레포지토리** (복잡한 쿼리만): `Custom{도메인명}Repository` / `Custom{도메인명}RepositoryImpl` / `{도메인명}QuerySupporter`(`@Component`), 전부 repository 패키지. 동적 조건 조합·다중 조인·복잡한 Projection에만 쓰고, 단순 CRUD나 단일 조건 조회에는 쓰지 않는다.
4. **JDBC 레포지토리** (집계 전용): `Jdbc{도메인명}Repository`, `{domain}.repository` 위치, `@Repository`. 엔티티 매핑이 필요 없는 통계·집계 SQL에만 쓰며 `NamedParameterJdbcTemplate`과 바인딩 파라미터로 작성한다. 도메인 레포지토리 포트를 구현하고 SQL은 이 클래스 밖으로 새지 않는다.

> 구현 예시: `.agents/skills/implement/references/languages/java-spring.md`

## 보안 및 인증

- JWT 토큰: 현재 액세스 토큰 48시간, 리프레시 토큰 14일이다. 근거는 [JwtTokenProvider](module-domains/user/src/main/java/app/bottlenote/global/security/jwt/JwtTokenProvider.java)의 `ACCESS_TOKEN_EXPIRE_TIME`, `REFRESH_TOKEN_EXPIRE_TIME`과 발급 메서드이며, 변경 시 해당 코드를 기준으로 확인한다.
- 토큰 검증: `JwtTokenProvider`, 보안 설정: `SecurityConfig`
- API 보안: `@PreAuthorize` 또는 `@Secured`, CORS: `WebConfig`

## 외부 서비스 연동

- OpenFeign: `@FeignClient`, 설정 분리 `FeignConfig`, 에러 처리 `ErrorDecoder`
- AWS S3: PreSigned URL 생성 (SDK v2 `S3Client`/`S3Presigner`)

## 스킬 실행 원칙

요청에 필요한 절차와 스킬을 선택한다. 사용자가 지정한 작업 범위와 종료 조건을 지킨다. 사용자의 최신 명시 지시와 대화에서 승인한 범위가 스킬 및 계획 문서보다 우선한다.

### 요청과 권한

- 분석·진단·리뷰는 기본 읽기 전용이다. 발견 사항과 수정안을 보고하며, 파일 수정·자동 포맷·stash로 넘어가지 않는다.
- 수정·구현 요청은 범위가 명확하면 관련 탐색, 필요한 계획, 구현, 테스트 작성, 최소 관련 검사와 자체 검토까지 이어서 수행한다. 스킬을 참고한다는 이유로 단계마다 다시 승인받지 않는다.
- 요구사항 정리나 계획만 요청받았다면 해당 산출물에서 끝낸다. 사용자에게 구현까지 위임받지 않았으면 구현하지 않는다.
- commit, push, merge, PR 생성, history 변경은 각각 사용자의 명시적인 요청이나 승인이 있어야 한다. 구현 승인이나 계획 문서의 자동 생성된 scope를 Git 쓰기 권한으로 해석하지 않는다.
- 배포, 공유 환경 변경, 외부 데이터 전송, 새 비용·권한, 파괴적 작업은 명시적으로 허가된 범위에서만 수행한다. 이전에 허가받은 같은 행동은 반복 확인하지 않는다.
- 사용자가 단계별 진행을 선택하면 해당 경계를 지킨다. 그 외에는 승인된 요청의 완료까지 진행한다. "계속"은 직전 요청과 합의한 범위 안에서 해석하며 새로운 Git·운영 권한을 만들지 않는다.

### 계획과 중단

- 계획은 불확실성, 공개 계약·스키마 영향, 의존 관계와 작업 위험에 따라 작성한다. 파일 수나 코드 줄 수만으로 계획 승인, Task 분할, 컴파일 주기를 강제하지 않는다.
- 진행 상태·수용 기준·검증 근거는 저장소 문서가 아니라 workspace 이슈와 PR 본문에 남긴다. 저장소에는 계획서를 두지 않는다(`plan/`은 2026.09.07 폐지).
- 코드와 Git 이력에서 복원할 수 없는 설계 결정은 ADR로 기록한다. 파일명, 양식, 기존 결정의 대체 방법은 [ADR 작성 규칙](adr/README.md)을 따른다.
- 이전 계획 문서의 `Execution Mode` 같은 과거 기록은 최신 지시보다 우선하지 않으며, 오래된 문서만으로 새 권한을 추론하지 않는다.
- 코드로 확인 가능한 가정은 조사해서 해결한다. 발견 때문에 성공 기준·공개 계약·데이터 호환성이나 허가 범위가 실질적으로 달라지면 근거와 선택지를 제시하고 해당 작업을 멈춘다.
- 실패 시 같은 명령을 근거 없이 반복하지 않는다. 로그와 재현 조건으로 원인을 좁히고, 새 권한이나 정보가 필요할 때 구체적인 장애 요인을 보고한다.

### 검증 기본값: GitHub Actions

- `/verify`와 일반적인 검증 요청은 GitHub Actions 결과 확인을 기본으로 한다. 로컬 전체 빌드·전체 테스트는 사용자가 명시적으로 요청한 경우에만 실행한다.
- 구현 중 새 동작·수정한 오류·변경한 테스트에 필요한 최소 검사는 허용한다. 이미 통과한 검사를 새 변경이나 실패 근거 없이 반복하거나 전체 검증으로 확대하지 않는다.
- 로컬 검증 요청의 범위와 명령은 `verify` 스킬을 따른다. `compileJava`는 일부 모듈에서 `spotlessApply`를 실행하므로 읽기 전용 확인으로 취급하지 않는다.
- 허가된 push·PR 후에는 대상 커밋과 관련 Actions 실행을 대응시키고 상태·실패 로그를 확인한다. 로컬 commit만으로는 Actions가 시작되지 않으며, 검증을 만들기 위해 push·PR·워크플로 dispatch·재실행을 자동으로 수행하지 않는다.
- CI의 저장소·워크플로·이벤트·대상 SHA·run URL과 결과를 확인한다. PR merge 커밋으로 검사했다면 PR head와의 관계를 명시한다. 다른 SHA의 성공이나 과거 성공을 현재 변경의 근거로 쓰지 않는다.
- 실행 없음, 대기, 진행 중, 실패, 취소, 건너뜀을 성공과 구분한다. 필요한 검사가 빠졌으면 전체 통과로 보고하지 않는다. 로컬 미커밋 변경은 원격 CI가 검증한 내용에 포함되지 않는다.
- 완료 보고에는 변경 결과, 수행한 검증과 증거, 실행하지 않은 검사와 남은 상태를 간결하게 적는다. PR 본문은 체인지로그를 겸하므로 변경 배경·동작·검증을 포함한다.
