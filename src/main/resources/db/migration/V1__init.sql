-- V1: Flyway를 붙이기 전(ddl-auto: update)까지 쓰던 테이블 구조 그대로.
-- 운영 DB에는 이 테이블이 이미 있어서 V1을 건너뛰고(baseline) V2부터 실행한다.
-- 제약 이름(uk…, fk…)도 Hibernate가 붙인 이름을 그대로 써서, 새 DB와 원래 있던 DB의 구조가 똑같다.
-- 이미 실행된 파일은 고치지 않는다. 바꿀 것이 생기면 새 번호의 파일을 추가한다.

CREATE TABLE users (
    id                uuid         PRIMARY KEY,
    email             varchar(255) NOT NULL CONSTRAINT uk6dotkott2kjsp8vw4d0m25fb7 UNIQUE,
    password_hash     varchar(255) NOT NULL,
    nickname          varchar(100) NOT NULL CONSTRAINT uk2ty1xmrrgtn89xt7kyxx6ta7h UNIQUE,
    profile_image_url varchar(500),
    refresh_token     varchar(255),
    created_at        timestamp(6) NOT NULL,
    updated_at        timestamp(6) NOT NULL
);

CREATE TABLE restaurants (
    id             uuid             PRIMARY KEY,
    kakao_place_id varchar(255)     NOT NULL CONSTRAINT uk2v6yv0bbsw1gdu0ith0mtx004 UNIQUE,
    name           varchar(255)     NOT NULL,
    address        varchar(500),
    latitude       double precision NOT NULL,
    longitude      double precision NOT NULL,
    phone          varchar(50),
    created_at     timestamp(6)     NOT NULL
);

CREATE TABLE favorite_restaurants (
    id            uuid         PRIMARY KEY,
    user_id       uuid         NOT NULL CONSTRAINT fkd6fa5p8rrjdlmfv4xo28ivjfv REFERENCES users,
    restaurant_id uuid         NOT NULL CONSTRAINT fkn0fc6i0e6orio2tc152qj6w8i REFERENCES restaurants,
    created_at    timestamp(6) NOT NULL,
    CONSTRAINT uk_user_restaurant_favorite UNIQUE (user_id, restaurant_id)
);

-- 방문 인증 한 건 (가게에 들어온 순간부터 완료까지)
CREATE TABLE visit_verifications (
    id                    uuid         PRIMARY KEY,
    user_id               uuid         NOT NULL CONSTRAINT fko9ykpkqm090xjhari7dpy6hpg REFERENCES users,
    restaurant_id         uuid         NOT NULL CONSTRAINT fk6s35ve9cwfnj5iq5en7s97x7v REFERENCES restaurants,
    status                varchar(255) NOT NULL
        CONSTRAINT visit_verifications_status_check CHECK (status IN ('PENDING', 'VERIFIED', 'FAILED')),
    verification_type     varchar(50)  NOT NULL,
    entered_at            timestamp(6) NOT NULL,
    verified_at           timestamp(6),
    stay_duration_seconds integer,
    reviewed_at           timestamp(6),
    created_at            timestamp(6) NOT NULL,
    CONSTRAINT uk_user_restaurant_visit UNIQUE (user_id, restaurant_id, entered_at)
);

-- 사용자 × 가게마다 한 줄, 방문 횟수를 쌓는다
CREATE TABLE visit_history (
    id              uuid         PRIMARY KEY,
    user_id         uuid         NOT NULL CONSTRAINT fkjwvn6vgljuth87n2ko4hhmw2e REFERENCES users,
    restaurant_id   uuid         NOT NULL CONSTRAINT fktk7gi4n8rskoho6bhged4scm4 REFERENCES restaurants,
    verification_id uuid         NOT NULL CONSTRAINT fk29dby4gja3k4uru74d1e4npya REFERENCES visit_verifications,
    visit_count     integer      NOT NULL,
    last_visited_at timestamp(6) NOT NULL,
    created_at      timestamp(6) NOT NULL,
    CONSTRAINT uk_user_restaurant_history UNIQUE (user_id, restaurant_id)
);

CREATE TABLE reviews (
    id                uuid         PRIMARY KEY,
    user_id           uuid         NOT NULL CONSTRAINT fkcgy7qjc1r99dp117y9en6lxye REFERENCES users,
    restaurant_id     uuid         NOT NULL CONSTRAINT fksu8ow2q842enesfbqphjrfi5g REFERENCES restaurants,
    -- 방문 인증 한 번에 리뷰 하나
    verification_id   uuid         NOT NULL CONSTRAINT ukfuuajxwh6n103ncmdcbir0sbv UNIQUE
                                            CONSTRAINT fkbxsv27n43n8pbdp46kibqn85y REFERENCES visit_verifications,
    rating            integer      NOT NULL,
    content           text,
    revisit_intention boolean      NOT NULL,
    like_count        integer      NOT NULL,
    created_at        timestamp(6) NOT NULL,
    updated_at        timestamp(6)
);

CREATE TABLE review_photos (
    id          uuid         PRIMARY KEY,
    review_id   uuid         NOT NULL CONSTRAINT fkunrlxq8kevetatdevbd9xbp1 REFERENCES reviews,
    image_url   varchar(500) NOT NULL,
    order_index integer      NOT NULL,
    created_at  timestamp(6) NOT NULL
);

CREATE TABLE review_likes (
    id         uuid         PRIMARY KEY,
    review_id  uuid         NOT NULL CONSTRAINT fkm2uonfg8ky6jwtu6iugkilox8 REFERENCES reviews,
    user_id    uuid         NOT NULL CONSTRAINT fknual15vv88tiqnwmi60tb2l8d REFERENCES users,
    created_at timestamp(6) NOT NULL,
    CONSTRAINT uk_review_user UNIQUE (review_id, user_id)
);

CREATE TABLE review_comments (
    id         uuid         PRIMARY KEY,
    review_id  uuid         NOT NULL CONSTRAINT fk6s1ax51thsktjrv6tqawjua9s REFERENCES reviews,
    user_id    uuid         NOT NULL CONSTRAINT fki95yghroibnasfbjtv3vfd0tv REFERENCES users,
    content    varchar(255) NOT NULL,
    created_at timestamp(6) NOT NULL,
    updated_at timestamp(6)
);
