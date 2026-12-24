<h1 align="center">RamenLog</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4-6DB33F?style=flat&logo=springboot&logoColor=white" alt="Spring Boot 4" />
  <img src="https://img.shields.io/badge/JPA-Hibernate-59666C?style=flat&logo=hibernate&logoColor=white" alt="JPA Hibernate" />
  <img src="https://img.shields.io/badge/PostgreSQL-DB-4169E1?style=flat&logo=postgresql&logoColor=white" alt="PostgreSQL DB" />
  <img src="https://img.shields.io/badge/JWT-access%20%7C%20refresh-000000?style=flat&logo=jsonwebtokens&logoColor=white" alt="JWT access | refresh" />
  <a href="https://github.com/Mal-Mi-Jal/Ramen/actions/workflows/ci.yml"><img src="https://github.com/Mal-Mi-Jal/Ramen/actions/workflows/ci.yml/badge.svg" alt="ci" /></a>
  <img src="https://img.shields.io/badge/tests-40-2EA44F?style=flat" alt="tests 40" />
</p>

<p align="center">
  <strong>먹어 본 사람만 리뷰할 수 있다 — GPS 거리와 체류 시간으로 방문을 인증해야 리뷰를 쓰는 라멘 리뷰 서비스 (백엔드)</strong><br/>
  1인 개발 (2025 – 2026, 백엔드·프론트엔드·DB 설계·배포). 출시 뒤 찾은 N+1(쿼리 61 → 2), 스케줄러 중복 완료, JWT 종류 구분, 트랜잭션, 에러 응답 문제를 실패하는 테스트로 먼저 재현하고 PR로 고쳤습니다.
</p>

<h3 align="center"><a href="https://github.com/Mal-Mi-Jal/Ramen-frontend"><ins>프론트엔드 · 서비스 소개</ins></a></h3>

<p align="center">
  <sub>백엔드 서버(Railway)는 무료 이용 기간이 끝나 지금은 꺼져 있습니다. 화면은 프론트엔드 저장소에서 볼 수 있어요. 포트폴리오: https://mal-mi-jal.github.io</sub>
</p>

<p align="center">
  <a href="#왜-만들었나">왜 만들었나</a> ·
  <a href="#핵심-설계">핵심 설계</a> ·
  <a href="#테스트">테스트</a> ·
  <a href="#실행-방법">실행 방법</a> ·
  <a href="#개선-이력">개선 이력</a> ·
  <a href="#남은-한계와-개선-계획">한계</a>
</p>

## 왜 만들었나

라멘 맛집 정보는 인스타그램 공지와 출처가 불분명한 리뷰에 흩어져 있습니다. RamenLog는 **실제로 방문한 사람만** 리뷰를 남길 수 있게 해서 리뷰의 신뢰도를 높이는 것을 목표로 했습니다. 그래서 단순 CRUD 게시판이 아니라 **위치 기반 도메인 로직(방문 인증)** 을 핵심으로 설계했습니다.

<br>

## 기술 스택

| 구분 | 기술 |
|---|---|
| Language | Kotlin 2.2 (JDK 21) |
| Framework | Spring Boot 4, Spring Data JPA, Spring Security, Validation |
| 인증 | JWT (JJWT) Access / Refresh Token, BCrypt |
| DB | PostgreSQL (Supabase), Flyway |
| 외부 API | Kakao Local API (WebClient) |
| 테스트 | JUnit 5, Mockito, H2 (JPA·트랜잭션 통합 테스트) |
| 배포 | Docker 멀티스테이지 빌드, Railway (프론트엔드는 Vercel) |

<br>

## 아키텍처

```
[브라우저 (Vercel, Vanilla JS)]
        │  REST API + JWT (Authorization: Bearer)
        ▼
[Spring Boot 백엔드 (Railway)] ──── Kakao Local API (라멘집 검색)
        │  JPA
        ▼
[PostgreSQL (Supabase)]          리뷰 사진: 프론트가 Supabase Storage에 직접 업로드, 서버는 URL만 저장
```

**패키지 구조** (`src/main/kotlin/com/ramenlog/ramen/`)

```
api/
├── auth/            # 로그인·회원가입 컨트롤러, security/ (JwtProvider, JwtAuthenticationFilter, SecurityConfig)
├── shop/            # 라멘집 검색·상세 컨트롤러
├── verification/    # 방문 인증 컨트롤러
├── review/          # 리뷰·댓글·추천 컨트롤러
├── user/ favorite/ visit/
├── application/     # 서비스 계층 (도메인별 *Service, VerificationScheduler, VisitCompletion)
└── common/          # ErrorCode, BusinessException, GlobalExceptionHandler
domain/              # 엔티티 + JPA Repository (user, restaurant, visit, review, favorite)
util/LocationUtils   # 하버사인 거리 계산

src/main/resources/db/migration/   # 테이블 구조를 바꾸는 SQL (Flyway)
```

<br>

## 핵심 설계

### 1. 방문 인증 (GPS 거리 + 체류 시간)

```
POST /verifications/enter (위도·경도)
   │  하버사인 거리 ≤ 50m ?  ── 아니면 OUT_OF_RANGE
   ▼
 PENDING (진입 시각 저장)
   │
   ├─ POST /verifications/{id}/verify  : 위치를 다시 확인 + 20분 경과 → VERIFIED
   └─ VerificationScheduler (@Scheduled, 5초마다) : 20분 지난 PENDING → VERIFIED + 방문 기록 누적
                                                    (조건부 UPDATE로 서버가 여러 대여도 한 번만)
   ▼
 VERIFIED → 리뷰 작성 가능
```

- **하버사인 공식**: 위도가 높을수록 경도 1°의 길이가 줄어들어 평면 계산은 오차가 생깁니다. 구 위의 최단 거리로 계산했습니다 (`LocationUtils.calculateDistance`).
- **체류 시간은 서버 기준**: 진입 시각을 서버가 기록하고 그 기준으로 계산해서, 클라이언트 타이머를 조작해도 체류 시간이 줄지 않습니다.
- **기준값 외부화**: 반경 50m, 체류 1200초를 `application.yml`에서 환경 변수로 바꿀 수 있습니다 (`VERIFICATION_RADIUS_METERS`, `VERIFICATION_REQUIRED_STAY_SECONDS`).
- **한 번만 완료**: 자동 완료는 `VisitCompletion` 한 곳에서 `UPDATE … WHERE status = 'PENDING'` 조건부 업데이트로 처리하고, 바뀐 행이 1일 때만 방문 기록을 올립니다. 서버 두 대의 스케줄러가 같은 인증을 동시에 집어도 방문은 한 번만 기록됩니다.
- **트랜잭션 경계**: 새 인증 시작(`startVerification`)은 "끝난 예전 인증 정리 + 새 인증 저장"을 한 트랜잭션으로 묶어, 하나가 실패하면 둘 다 되돌립니다.

### 2. 라멘집만 골라내는 카카오 검색

- 카카오 로컬 API는 "라면"으로 검색하면 분식집·굿즈샵까지 섞여 나옵니다. 실제 응답의 카테고리를 확인해서 **카테고리 경로의 마지막 분류가 정확히 "일본식라면"** 이고 **가게 이름에 검색어가 포함된** 곳만 남깁니다.
- 검색어를 확장(`○○`, `○○ 라멘`, `○○ 일본라면`)해 조회하고, 마지막 페이지(`is_end`)면 더 부르지 않습니다.
- 찾은 가게는 DB에 저장해서, **주변 라멘집 조회는 외부 API 없이** DB만으로 처리합니다.
- 주변 가게 30곳의 리뷰 수·평균 별점은 `IN (...) GROUP BY` 집계 쿼리 한 번으로 가져옵니다 (가게마다 따로 조회하던 61번 → 2번).
- 주변 조회는 20km를 담는 위경도 네모 안의 가게만 DB에서 읽고, 정확한 거리는 하버사인으로 한 번 더 거릅니다. 네모의 동서 폭은 흔히 쓰는 `각도 / cos(위도)`로 구하면 실제보다 조금 좁아 경계의 가게가 빠질 수 있어, `asin(sin(각도) / cos(위도))`로 계산합니다.

### 3. 인증 · 보안

- Spring Security + JWT 필터(`OncePerRequestFilter`)로 세션 없이(stateless) 인증합니다. 조회 API만 공개하고 나머지는 인증이 필요합니다.
- 토큰에 종류(`type`: access / refresh)를 넣어, 필터는 access 토큰만, 재발급(`/auth/refresh`)은 refresh 토큰만 받습니다.
- Refresh Token은 DB에 저장하고 재발급할 때마다 교체합니다. 비밀번호는 BCrypt로 저장합니다.
- DB 접속 정보, JWT 비밀키, 카카오 키는 모두 환경 변수로 받고, 비밀값에는 기본값을 두지 않아 빠지면 시작부터 실패합니다.

### 4. 전역 예외 처리

- 서비스는 `BusinessException(ErrorCode.…)` 하나만 던지고, 상태 코드·에러 코드·기본 메시지는 `ErrorCode` enum 한곳에 모았습니다. `GlobalExceptionHandler`(`@RestControllerAdvice`)가 모든 에러를 `{ success: false, code, message }` 한 가지 모양으로 바꿉니다.
- 상태 코드의 뜻: **400** 입력이 잘못됨 · **401** 누구인지 확인 안 됨 · **403** 권한 없음 · **404** 없음 · **409** 이미 있음/이미 함 · **500** 예상 못 한 오류(원인은 로그에만 남기고 응답에는 싣지 않음).
- 로그인 확인은 컨트롤러보다 앞인 Security 필터에서 끝나 `@RestControllerAdvice`가 잡지 못합니다. 그래서 `SecurityErrorHandler`(`AuthenticationEntryPoint` + `AccessDeniedHandler`)를 따로 두었습니다.
- 로그인 실패는 비밀번호가 틀렸을 때와 계정이 없을 때의 응답이 완전히 같습니다.

### 5. DB 구조 관리

- 테이블은 Flyway SQL(`V1`, `V2`, …)로만 바꾸고, JPA는 `ddl-auto: validate`로 엔티티와 맞는지 **검사만** 합니다. 어긋나면 서버가 켜지지 않습니다.
- `V1`은 Flyway를 붙이기 전 구조 그대로입니다. 이미 테이블이 있는 DB는 `V1`을 건너뛰고(baseline) `V2`부터 실행합니다. 빈 DB와 데이터가 든 옛 DB에 각각 적용해, 최종 구조가 같고 데이터가 남는 것을 확인했습니다.
- 설정 파일은 하나이고 기본값이 운영에 안전한 값입니다. 프로필을 깜빡해도 테이블이 바뀌거나 SQL이 로그에 쌓이지 않습니다.

<br>

## 테스트

테스트 **40개**: 서비스 단위 테스트 11개(스프링·DB 없이 약 1초) + 문제를 재현하려고 추가한 테스트 29개.

| 테스트 | 개수 | 무엇을 확인하나 |
|---|---|---|
| `VerificationServiceTest` | 8 | 반경 **안(약 40m)·밖(약 60m)**, 체류 시간 **기준 1초 전후** 경계값, 완료 요청 시 위치 재확인 |
| `AuthServiceTest` | 3 | 로그인 성공, 비밀번호 오류, 없는 계정 |
| `NearbyQueryCountTest` | 1 | H2 + Hibernate 통계로 주변 가게 조회의 **실행된 SQL 수** (61 → 2)와 집계 값이 그대로인지 |
| `NearbySearchRangeTest` | 1 | 20km 경계 안팎·네모 모서리의 가게가 맞게 걸러지는지, 먼 가게를 DB에서 **아예 읽지 않는지** (60곳 → 6곳) |
| `BoundingBoxTest` | 2 | 네모가 모든 방향에서 반경 안을 빠짐없이 담는지 (고위도·날짜 변경선 포함) |
| `SchedulerDoubleCompleteTest` | 1 | 서버 2대의 스케줄러가 같은 인증을 완료해도 방문 기록은 1번 (실행 순서를 고정해 재현) |
| `JwtTokenTypeTest` | 4 | 진짜 `JwtProvider` + 필터로: refresh 토큰으로는 API 로그인 불가, 재발급에 access 토큰 불가, `type` 없는 옛 토큰 거부 |
| `StartVerificationTransactionTest` | 2 | 진짜 Spring 빈(트랜잭션 프록시)으로: 새 인증 저장이 실패하면 예전 인증 완료도 되돌림, 자동 완료 시 방문 기록 남김 |
| `ErrorResponseTest` | 17 | 진짜 서버(톰캣)를 띄우고 HTTP로 요청: 에러마다 상태 코드(400·401·403·404·405·409·500), `code`, 메시지, 내부 정보가 응답에 안 나오는지 |
| `ReceivedLikeCountTest` | 1 | 추천을 받거나 취소하면 프로필의 받은 추천 수도 같이 바뀌는지 |

> 경계값 테스트를 추가하다가, 기존 테스트(거리 0m만 검사)가 놓친 **설정값 누락 버그**(완료 단계에 하드코딩된 반경이 남아 있었음)를 찾아 고쳤습니다. 아래 개선 이력의 문제들도 모두 **고치기 전 코드에서 실패하는 테스트를 먼저 만든 뒤** 고쳤습니다.

```bash
./gradlew test --tests "*ServiceTest" --tests "*QueryCountTest" --tests "*DoubleCompleteTest" --tests "*TokenTypeTest" --tests "*TransactionTest" --tests "*ErrorResponseTest" --tests "*LikeCountTest" --tests "*RangeTest" --tests "*BoxTest"
```

주변 조회 속도는 `NearbySearchBenchmark`로 쟀습니다 (내 PC, 같은 PC의 PostgreSQL 17, 설정마다 101번 잰 중앙값). 평소에는 건너뛰고, 빈 DB에서 `NEARBY_BENCH=true`로만 실행됩니다.

(앱 전체를 켜 보는 `RamenApplicationTests`는 PostgreSQL이 필요해서 위 명령에서 뺐습니다. 나머지는 DB 없이 돌아갑니다.)

main에 푸시하거나 PR을 올리면 GitHub Actions가 빈 PostgreSQL을 띄우고 `RamenApplicationTests`까지 전부 돌립니다 ([ci.yml](.github/workflows/ci.yml)).

<br>

## 실행 방법

필요한 것: JDK 21, PostgreSQL, 카카오 REST API 키

```bash
export DB_URL=jdbc:postgresql://localhost:5432/ramenlog
export DB_USERNAME=...
export DB_PASSWORD=...
export JWT_SECRET=...          # HS256용 32바이트 이상
export KAKAO_API_KEY=...       # 카카오 REST API 키
./gradlew bootRun
```

테이블은 서버가 켜질 때 Flyway가 만듭니다. 실행되는 SQL을 보려면 `SPRING_JPA_SHOW_SQL=true`를 함께 넣습니다.

Docker:

```bash
docker build -t ramenlog .
docker run -p 8080:8080 -e DB_URL=... -e DB_USERNAME=... -e DB_PASSWORD=... -e JWT_SECRET=... -e KAKAO_API_KEY=... ramenlog
```

<br>

## API

| 기능 | 엔드포인트 |
|---|---|
| 인증 | `POST /auth/signup`, `/auth/login`, `/auth/refresh`, `/auth/logout` |
| 라멘집 | `GET /restaurants/nearby`, `/restaurants/search`, `/restaurants/{id}`, `/restaurants/{id}/reviews`, `POST /restaurants/{id}/favorite` |
| 방문 인증 | `POST /verifications/enter`, `POST /verifications/{id}/verify`, `GET /verifications/me`, `/verifications/current` |
| 리뷰 | `POST /reviews`, `GET·PATCH·DELETE /reviews/{id}`, `POST·DELETE /reviews/{id}/likes` |
| 댓글 | `POST·GET /reviews/{id}/comments`, `PATCH·DELETE /reviews/{id}/comments/{commentId}` |
| 사용자 | `GET·PATCH /users/me`, `GET /users/me/reviews`, `/me/visit-history`, `/me/favorites`, `/me/pending-review` |

구현 전에 먼저 작성한 상세 명세는 [docs/api-spec.md](docs/api-spec.md)에 있습니다. (구현하면서 달라진 부분을 문서 맨 위에 정리해 두었습니다.)

<br>

## 개선 이력

배포 뒤 코드를 다시 점검하며 찾은 문제를, 테스트로 먼저 재현하고 PR 하나씩 고쳤습니다.

| PR | 문제 | 해결 | 확인 |
|---|---|---|---|
| [#1](https://github.com/Mal-Mi-Jal/Ramen/pull/1) | 주변 가게 30곳마다 리뷰 수·평균을 따로 조회 (연관관계가 없어 Fetch Join으로는 안 되는 구조) | `IN (...) GROUP BY` 집계 한 번 | 쿼리 **61 → 2**, 값 동일 |
| [#2](https://github.com/Mal-Mi-Jal/Ramen/pull/2) | 서버 2대의 스케줄러가 같은 PENDING을 각자 완료 → 방문 기록 중복 | 조건부 UPDATE, 바뀐 행이 1일 때만 기록 | visitCount **2 → 1** |
| [#3](https://github.com/Mal-Mi-Jal/Ramen/pull/3) | access·refresh가 만료 시간만 달라 refresh 토큰으로도 API 통과 | `type` 클레임, 필터는 access만 / 재발급은 refresh만 | refresh로 로그인 → 거부 |
| [#4](https://github.com/Mal-Mi-Jal/Ramen/pull/4) | `@Transactional` 자기 호출로 예전 인증 정리와 새 인증 저장이 따로 커밋, 자동 완료 로직이 두 벌이라 한쪽은 방문 기록 누락 | 바깥 메서드에 트랜잭션, 완료 로직을 `VisitCompletion` 빈 하나로 통합 | 저장 실패 시 함께 롤백, 기록 누락 해결 |
| [#6](https://github.com/Mal-Mi-Jal/Ramen/pull/6) | 없는 가게·남의 리뷰·중복 가입이 모두 400. 가입 입력 오류나 서버 오류는 톰캣의 `/error` 재요청이 Security에 막혀 **본문 없는 403**이 되고, 화면에는 "서버에 연결할 수 없습니다"로 표시 | `ErrorCode` + `BusinessException` 하나로 통합, Spring·Security 예외도 같은 모양으로 응답 | 진짜 서버 테스트로 상태 코드 400~500 구분 확인 |
| [#7](https://github.com/Mal-Mi-Jal/Ramen/pull/7) | 프로필의 받은 추천 수가 늘 0 (추천은 `review_likes`에 저장하는데, 집계는 아무도 갱신하지 않는 `Review.likeCount`를 더함) | 추천 기록을 직접 세는 쿼리로 변경, 값을 한 곳에서만 관리 | 추천 2개를 받고 하나가 취소될 때 **0 → 2, 1** |
| [#8](https://github.com/Mal-Mi-Jal/Ramen/pull/8) | 운영에서도 `ddl-auto: update`라 테이블이 기록 없이 바뀌고, 지운 칸은 남음. 구조를 옮기다가 `refresh_token`이 255자라 **이메일이 34자 이상이면 로그인이 실패**하는 것도 발견 | Flyway + `validate`, 안 쓰는 칸 삭제(V2), 토큰 칸을 `text`로(V3) | 빈 DB·옛 DB의 최종 구조 동일, 긴 이메일 로그인 500 → 200 |
| [#9](https://github.com/Mal-Mi-Jal/Ramen/pull/9) | 주변 가게를 찾을 때마다 전국 가게를 모두 읽음 (`findAll()`) | 20km를 담는 위경도 범위만 DB에서 읽기. 인덱스는 재 보니 효과가 0.2ms 정도라 넣지 않음 | 가짜 가게 1만 곳에서 읽는 가게 **10,000 → 1,160**, 약 **13ms → 3ms**, 결과 동일 |

<br>

## 남은 한계와 개선 계획

| 문제 | 현재 동작 | 개선 방향 |
|---|---|---|
| 스케줄러 자동 완료가 위치를 확인하지 않음 | 진입 후 바로 떠나도 20분이 지나면 VERIFIED | 주기적 위치 확인 또는 완료 시점 재검증 필수화, 장기적으로 영수증 OCR 인증 |
| 진입 거리를 클라이언트가 보낸 좌표로 계산 | GPS 좌표를 조작하면 반경 검사를 통과할 수 있음 | 위치 이력 패턴 검사, 영수증 인증 |
| 가게가 한 지역에 몰리면 범위 조건의 효과가 줄어듦 | 1만 곳 중 절반이 서울이면 5,083곳을 읽음 (약 13ms → 7ms) | 좁은 반경부터 넓혀 가며 30곳을 채우면 멈추기, 또는 DB에서 거리순 30곳만 받기 |
| 로그아웃 후에도 access 토큰 유효 | 로그아웃은 DB의 refresh 토큰만 지움 | 짧은 access 만료 또는 Redis 블랙리스트 |
| 같은 가게 첫 방문 기록 동시 생성 | 서로 다른 인증 2건이 동시에 첫 기록을 만들면 유니크 제약으로 한쪽 실패 | 실패 시 재조회 후 증가, 또는 upsert |

<br>

## 참고

- [카카오 로컬 API](https://developers.kakao.com/docs/latest/ko/local/dev-guide)
- 개인 학습 및 포트폴리오 목적으로 제작했습니다.
