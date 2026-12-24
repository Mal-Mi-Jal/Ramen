-- 추천 수는 review_likes를 세서 구한다. 아무도 갱신하지 않던 이 칸을 지운다 (PR #7에서 읽는 코드를 먼저 없앴음).
ALTER TABLE reviews DROP COLUMN like_count;
