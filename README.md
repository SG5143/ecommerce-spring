# Mingler | 이커머스 도메인 학습

[![CI 빌드 및 테스트](https://github.com/SG5143/ecommerce-spring/actions/workflows/ci.yml/badge.svg)](https://github.com/SG5143/ecommerce-spring/actions/workflows/ci.yml)
[![데모 배포 상태](https://img.shields.io/website?url=https%3A%2F%2Fdemo1.sg5260.com%2Factuator%2Fhealth&label=%EB%8D%B0%EB%AA%A8%20%EB%B0%B0%ED%8F%AC&up_message=online&down_message=offline&up_color=brightgreen&down_color=red)](https://demo1.sg5260.com/)

Java와 Spring Boot를 사용해 이커머스의 주요 비즈니스 로직을 구현한 학습 프로젝트입니다.<br>
회원 · 인증, 상품 조회, 장바구니, 주문 · 결제, 관리자 상품관리를 구현했으며, 
주문·결제·재고 처리에 중점을 두었습니다.<br>
소셜 로그인, 고객 서비스 등 구현 범위에 포함되지 않은 기능은 이용 시 안내 모달을 표시합니다.

[배포 사이트 바로가기 (https://demo1.sg5260.com/)](https://demo1.sg5260.com/)

---

## 주요 화면

<img src="assets/screenshots/home.png" alt="메인 화면" width="800" />

<details>
<summary>전체 화면 보기</summary>

#### 상품 목록

<img src="assets/screenshots/product-list.png" alt="상품 목록 화면" width="800" />

#### 상품 상세

<img src="assets/screenshots/product-detail.png" alt="상품 상세 화면" width="800" />

#### 회원가입

<img src="assets/screenshots/signup.png" alt="회원가입 화면" width="800" />

#### 로그인

<img src="assets/screenshots/login.png" alt="로그인 화면" width="800" />

#### 장바구니

<img src="assets/screenshots/cart.png" alt="장바구니 화면" width="800" />

#### 주문서

<img src="assets/screenshots/checkout.png" alt="주문서 화면" width="800" />

#### 결제 수단 선택

<img src="assets/screenshots/payment.png" alt="결제 수단 선택 화면" width="800" />

#### 토스 테스트 결제창

<img src="assets/screenshots/toss-payment.png" alt="토스 테스트 결제창 화면" width="600" />

#### 가상 결제 완료

<img src="assets/screenshots/payment-success.png" alt="가상 결제 완료 화면" width="800" />

#### 주문 내역

<img src="assets/screenshots/order-history.png" alt="주문 내역 화면" width="800" />

</details>

---

## 구현 기능

- JWT 기반 로그인, 토큰 재발급 및 로그아웃
- 회원가입, 조회, 수정, 탈퇴, Argon2id 비밀번호 해싱
- 카테고리별 상품 목록 및 상품 상세 조회
- 회원 · 비회원 장바구니, 로그인 후 장바구니 병합
- 주문 스냅샷, 옵션 재고 예약 · 복구와 결제 멱등 처리
- 토스페이먼츠 V2 Standard Payment Window 테스트 결제와 결과 재조정
- Flyway 기반 MySQL 스키마 형상 관리, JPA 스키마 검증
- GitHub Actions: MySQL 8.0 Service Container 기반 자동 테스트

---

## 기술 스택

| 구분 | 기술                                                    |
| --- |-------------------------------------------------------|
| Backend | Java 25, Spring Boot 4.1, Spring MVC, Spring Data JPA |
| Database | MySQL 8.0, Flyway, Hibernate                          |
| Security | Spring Security, JWT, Argon2id                        |
| Cache | Caffeine                                              |
| View | Thymeleaf, Vanilla JS, CSS                            |
| Test & Build | JUnit 5, Mockito, Gradle                              |
| CI/CD | GitHub Actions, Docker, Docker Compose                  |

---

## 시스템 구조

### Architecture

<img src="assets/diagrams/commerce-system-architecture.png" alt="커머스 시스템 아키텍처" width="1440" />

### Database ERD

```mermaid
erDiagram
    member o|--o| cart : owns
    member ||--o{ member_address : has
    member ||--o{ refresh_token : issues
    member o|--o{ orders : places
    member o|--o{ payment : attempts
    category o|--o{ category : parent_of
    category ||--o{ product : contains
    product ||--o{ product_image : has
    product ||--o{ product_option : has
    cart ||--o{ cart_item : contains
    product ||--o{ cart_item : referenced_by
    product_option ||--o{ cart_item : selected_in
    orders ||--o{ order_item : contains
    product ||--o{ order_item : referenced_by
    product_option o|--o{ order_item : selected_in
    orders ||--o{ payment : has_attempts

    member {
        bigint id PK
        varchar username UK
        varchar password
        varchar role
        varchar status
    }
    member_address {
        bigint id PK
        bigint member_id FK
        varchar receiver_name
        varchar address
    }
    refresh_token {
        bigint id PK
        bigint member_id FK
        char token_hash UK
        datetime expires_at
    }
    category {
        bigint id PK
        bigint parent_id FK "최상위는 NULL"
        varchar name
    }
    product {
        bigint id PK
        bigint category_id FK
        varchar name
        int price
        varchar status
    }
    product_image {
        bigint id PK
        bigint product_id FK
        varchar image_url
        int display_order
    }
    product_option {
        bigint id PK
        bigint product_id FK
        varchar name
        int stock_quantity
        boolean is_default
    }
    cart {
        bigint id PK
        bigint member_id FK,UK "회원만 사용"
        char guest_token_hash UK "비회원만 사용"
        datetime expires_at
    }
    cart_item {
        bigint id PK
        bigint cart_id FK
        bigint product_id FK
        bigint product_option_id FK
        int quantity
    }
    orders {
        bigint id PK
        varchar order_number UK
        bigint member_id FK "비회원이면 NULL"
        char guest_token_hash UK
        int total_amount
        varchar status
        datetime expired_at
    }
    order_item {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        bigint product_option_id FK "과거 주문은 NULL 허용"
        bigint source_cart_item_id "원본 식별값 · FK 없음"
        varchar product_name
        int unit_price
        int quantity
    }
    payment {
        bigint id PK
        bigint order_id FK
        bigint member_id FK "비회원이면 NULL"
        varchar idempotency_key
        varchar pg_order_id UK
        varchar pg_payment_key UK
        int amount
        varchar status
    }
```

스키마 정보: [Flyway 마이그레이션](src/main/resources/db/migration)

---

## 설계 정책

주문·결제 도메인에는 다음 정책을 적용했습니다.

- **상품 스냅샷:** 주문서가 생성될 때 상품명, 단가, 카테고리를 저장하고 결제 요청 금액을 서버에서 다시 검증
- **재고 차감:** 주문 단계에서는 차감하지 않고 승인 준비 트랜잭션에서 예약한 뒤 확정 실패 시 복구
- **중복 결제 방지:** DB 유니크 제약과 Caffeine을 사용해 동일 결제 요청을 처리
- **상태 전이:** 정의된 주문·결제 상태 전이만 허용하며 배송 시작 이후의 주문 취소를 차단
- **실패 복구:** 결제 실패 시 재고를 원상 복구하고 장바구니 상품은 미삭제
- **외부 승인 분리:** PG HTTP 호출은 DB 트랜잭션 밖에서 실행하고 불명확한 결과는 PROCESSING으로 재조정


---

## 테스트 및 검증

### 단위·통합 테스트

<!-- 작성할 내용: 주요 검증 시나리오, 실행 환경, 기준 커밋과 테스트 결과 -->

```shell
./gradlew test
./gradlew build
```

### CI 검증

<!-- 작성할 내용: MySQL 연동 빌드·테스트, Docker 이미지 구성, Compose 기동·헬스·Flyway 검증 -->
Workflow : [CI 빌드 및 테스트](.github/workflows/ci.yml)

---

## 실행 방법

### 토스 가상 결제 설정

결제 화면은 임의 즉시 결제가 기본이며,
`test_ck_` 클라이언트 키와 `test_sk_` 시크릿 키가 설정되면 토스 테스트 결제도 함께 표시합니다.

```shell
PAYMENT_PROVIDER=toss
TOSS_CLIENT_KEY=발급받은_테스트_클라이언트_키
TOSS_SECRET_KEY=발급받은_테스트_시크릿_키
```

토스 키가 없거나 라이브 키가 설정되면 가상 즉시결제만 표시됩니다.
현재 라이브 결제는 비활성화되어 있으며, `PAYMENT_PROVIDER=toss`에 테스트 키가 아닌 값을 사용하면 애플리케이션 시작이 거부됩니다.
승인 오류를 재현할 때만 local 프로필에서 `TOSS_TEST_CODE`를 추가합니다.

### 로컬 Docker Compose 실행

Java 25 애플리케이션과 MySQL 8.0.43을 독립된 로컬 환경에서 실행합니다.
MySQL은 호스트의 `127.0.0.1:3307`, 애플리케이션은 `8080`에 연결됩니다.

```shell
cp .env.example .env
docker compose -f compose.local.yml up --build --wait
curl -fsS http://127.0.0.1:8080/actuator/health
```

로그는 파일이 아닌 stdout으로 출력됩니다.
개발 데이터를 포함한 볼륨까지 제거할 때는 다음 명령을 사용합니다.

```shell
docker compose -f compose.local.yml down -v
```

운영 설정은 별도 디비를 사용하므로
`compose.prod.yml`에 데이터베이스 서비스가 없습니다.

---

## 정리

### 구현 범위 제외

- 토스 라이브 키 실결제, 환불 API와 부분 취소
- 실제 가상계좌 입금과 웹훅 처리
- 택배사 및 파일 스토리지 외부 연동
