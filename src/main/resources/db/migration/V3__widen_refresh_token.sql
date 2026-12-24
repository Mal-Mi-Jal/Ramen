-- refresh 토큰 안에 이메일이 들어가서, 이메일이 34자 이상이면 토큰이 255자를 넘어 로그인할 때 저장에 실패했다.
ALTER TABLE users ALTER COLUMN refresh_token TYPE text;
