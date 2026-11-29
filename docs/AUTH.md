# 인증 구조 (zzoop-api ↔ zzoop-web)

## 한눈에

| 항목 | 값 |
|---|---|
| 액세스 토큰 | JWT(HS256), **30분**, 응답 본문 → 웹은 **메모리**에만 보관 |
| 리프레시 토큰 | JWT(HS256), **1년**, **httpOnly 쿠키** (`zzoop_rt`) |
| 갱신 | `/auth/refresh` 호출 시 **액세스·리프레시 둘 다 재발급**, 기존 리프레시는 폐기 |
| 가입 경로 | 이메일 / 구글 / 페이스북 — **전부 휴대폰 인증 필수** |
| 소셜 검증 | 클라이언트가 받은 ID·액세스 토큰을 서버가 프로바이더에 확인 |

액세스 토큰을 localStorage 에 두지 않는 이유는 XSS 한 번이면 그대로 털리기 때문이다.
메모리에 두면 새로고침 시 사라지지만, httpOnly 리프레시 쿠키가 있어 첫 렌더에
`/auth/refresh` 로 즉시 복구된다. 쿠키는 JS 가 읽을 수 없어 XSS 로 빠져나가지 않는다.

## 엔드포인트

```
POST /api/v1/auth/phone/send      인증번호 발송  → { expiresAt, expiresInSeconds, devCode }
POST /api/v1/auth/phone/verify    인증번호 확인  → { verificationToken }
POST /api/v1/auth/signup          이메일 가입   (verificationToken 필수)
POST /api/v1/auth/login           이메일 로그인
POST /api/v1/auth/login/social    구글/페이스북 로그인
POST /api/v1/auth/signup/social   소셜 가입     (registrationToken + verificationToken)
POST /api/v1/auth/refresh         토큰 회전     (쿠키 기반)
POST /api/v1/auth/logout          현재 기기 로그아웃
POST /api/v1/auth/logout/all      모든 기기 로그아웃
GET  /api/v1/auth/me              내 정보
POST /api/v1/auth/find-id         아이디 찾기   (FIND_ID 인증 토큰)
POST /api/v1/auth/reset-password  비밀번호 재설정 (RESET_PASSWORD 인증 토큰)

GET  /api/v1/dev/verification-codes   ⚠️ 개발 전용 — 최근 인증번호 조회
```

## 소셜 로그인 흐름

```
[웹] Google/Facebook SDK → 토큰 획득
  → POST /auth/login/social { provider, token }
      ├─ 연동된 계정 + 휴대폰 인증됨 → 200 AuthResponse (로그인 완료)
      └─ 미연동 or 휴대폰 미인증    → 200 { phoneVerificationRequired: true, registrationToken }
                                        → 웹이 /verify-phone 으로 이동
                                        → 휴대폰 인증 후
                                          POST /auth/signup/social { registrationToken, verificationToken }
```

`registrationToken` 만으로는 계정이 생기지 않는다. 반드시 휴대폰 인증에서 나온
`verificationToken` 이 함께 있어야 한다 — 이것이 "모든 가입은 휴대폰 인증을 거친다"를
서버에서 강제하는 지점이다.

## 토큰 회전과 탈취 대응

리프레시 토큰 원문은 저장하지 않고 SHA-256 해시만 `refresh_tokens` 에 남긴다.
`/auth/refresh` 는 기존 토큰을 폐기(revoked)하고 새 쌍을 발급한다.

**이미 폐기된 토큰이 다시 들어오면** 탈취로 보고 해당 사용자의 모든 리프레시 토큰을
무효화한다. 정상 클라이언트는 폐기된 토큰을 재사용할 일이 없기 때문이다.

> 구현 주의: 이 경로는 `@Transactional(noRollbackFor = ApiException.class)` 다.
> 기본 설정이면 "전체 폐기 → 예외" 순서에서 롤백이 일어나 폐기가 취소된다.
> 같은 이유로 인증번호 시도 횟수 증가(`verifyCode`)도 noRollbackFor 를 쓴다.

## SMS 미연동 단계

`zzoop.auth.expose-verification-code=true` 인 동안:
- `/auth/phone/send` 응답에 `devCode` 가 포함되고, 웹이 노란 박스로 보여 준다
- `/api/v1/dev/verification-codes` 로 최근 20건을 조회할 수 있다
- 서버 로그에 `[DEV] SMS 미연동 — 인증번호를 응답/로그로 노출합니다` 경고가 남는다

**운영 배포 전 체크리스트**
1. `EXPOSE_VERIFICATION_CODE=false`
2. `PhoneVerificationService.dispatch()` 에 실제 SMS 사업자 연동
3. `phone_verifications.code` 를 평문 → 해시로 변경
4. `DevVerificationController.java` 삭제

## 설정 (환경변수)

| 변수 | 설명 |
|---|---|
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | MySQL 접속 정보 |
| `JWT_SECRET` | **필수**. HS256 서명 키, 최소 32바이트 |
| `GOOGLE_CLIENT_IDS` | 허용할 Google client ID (쉼표 구분, 웹·iOS·Android) |
| `FACEBOOK_APP_ID` / `FACEBOOK_APP_SECRET` | Facebook 앱 자격 증명 |
| `EXPOSE_VERIFICATION_CODE` | 인증번호 노출 스위치 (기본 true, 운영 false) |
| `AUTH_COOKIE_SECURE` | HTTPS 배포 시 true |
| `JPA_DDL_AUTO` | 기본 none. 스키마 신뢰 후 validate 권장 |

웹은 `.env.local` 에 `API_ORIGIN`, `NEXT_PUBLIC_GOOGLE_CLIENT_ID`,
`NEXT_PUBLIC_FACEBOOK_APP_ID` 를 넣는다 (`.env.local.example` 참고).

## DB 마이그레이션

Flyway 위치가 `classpath:db/migration/{vendor}` 로 바뀌었다.
- `db/migration/postgresql/` — 기존 V1~V4 (그대로 보존)
- `db/migration/mysql/V2__auth_core.sql` — 인증 코어 (신규)

MySQL 쪽은 공유 DB에 테이블이 이미 있을 수 있어 전부 조건부로 작성했다.
`CREATE TABLE IF NOT EXISTS` + `information_schema` 확인 후 동적 `ALTER` 라서
빈 스키마에서도, 데이터가 있는 스키마에서도 안전하게 돈다.
