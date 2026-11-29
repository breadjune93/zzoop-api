# ZZOOP DB 셋업 가이드 (로컬 PostgreSQL)

> 이 작업은 **PostgreSQL이 설치된 사용자 PC에서** 실행해야 합니다.

## 0. 사전 확인

```powershell
pg_isready -h localhost -p 5432
psql -h localhost -p 5432 -U postgres -c "select version();"
```

PostgreSQL **13 이상**을 권장합니다(내장 `gen_random_uuid()` 사용). 12 이하라면 `pgcrypto` contrib가 필요합니다.

## 1. 역할(계정) + 데이터베이스 생성

superuser(`postgres`)로 접속해 실행합니다.

```powershell
psql -h localhost -p 5432 -U postgres
```

```sql
CREATE ROLE zzoop WITH LOGIN PASSWORD 'zzoop1993!?';
CREATE DATABASE zzoop OWNER zzoop;
GRANT ALL PRIVILEGES ON DATABASE zzoop TO zzoop;
\q
```

이미 만들어 두었다면 이 단계는 건너뜁니다.

## 2. 테이블 생성 — 방법 A: Spring Boot 실행 (권장)

`application.properties`에 datasource와 Flyway가 설정되어 있으므로, 앱을 실행하면 마이그레이션이 자동 적용됩니다.

```powershell
cd C:\projects\zzoop\zzoop-api
.\gradlew.bat bootRun
```

기동 로그에 `Migrating schema "public" to version 1 - init core` … `to version 4 - ops metrics` 가 출력되면 성공입니다.

> 참고: `spring.jpa.hibernate.ddl-auto=validate` 이므로 스키마는 Flyway가 단독 관리하며,
> 엔티티와 실제 테이블이 어긋나면 기동이 실패해 불일치를 조기에 잡습니다.
> (엔티티를 아직 만들지 않았다면 validate는 통과합니다.)

## 3. 테이블 생성 — 방법 B: psql로 직접 적용

Gradle 실행 없이 SQL만 적용하려면:

```powershell
cd C:\projects\zzoop\zzoop-api\src\main\resources\db\migration
psql -h localhost -p 5432 -U zzoop -d zzoop -v ON_ERROR_STOP=1 `
  -f V1__init_core.sql `
  -f V2__rewards_commerce.sql `
  -f V3__play_zones.sql `
  -f V4__ops_metrics.sql
```

> 이 방법으로 먼저 적용한 뒤 나중에 Spring Boot를 실행하면 Flyway 이력이 없어 충돌할 수 있습니다.
> 그 경우 `spring.flyway.baseline-on-migrate=true`(이미 설정됨) 상태에서
> `flyway_schema_history` 테이블을 정리하거나, 처음부터 방법 A만 사용하세요.

## 4. 검증

```powershell
psql -h localhost -p 5432 -U zzoop -d zzoop -c "\dt"
psql -h localhost -p 5432 -U zzoop -d zzoop -c "select count(*) from information_schema.tables where table_schema='public';"
```

테이블 **24개**(+ Flyway 사용 시 `flyway_schema_history`)가 보이면 정상입니다.

생성되는 테이블 목록:

```
ads, complaints, coupon_issues, coupons, drop_claims, drop_targets, drops,
error_logs, event_participations, events, game_hosts, game_participants,
games, gifticons, inquiries, metric_daily, notices, points_ledger,
refresh_tokens, sponsors, treasures, user_devices, user_social_accounts, users
```

## 5. 비밀번호 관리

`application.properties`에는 로컬 개발 기본값이 들어 있습니다. 공유 저장소에 커밋할 경우
환경변수로 덮어쓰는 것을 권장합니다.

```powershell
$env:DB_URL="jdbc:postgresql://localhost:5432/zzoop"
$env:DB_USER="zzoop"
$env:DB_PASSWORD="zzoop1993!?"
.\gradlew.bat bootRun
```

## 문제 해결

| 증상 | 원인/조치 |
|---|---|
| `password authentication failed` | 1단계 역할 생성 여부, `pg_hba.conf`의 `md5/scram` 설정 확인 |
| `database "zzoop" does not exist` | 1단계 `CREATE DATABASE zzoop` 실행 |
| `permission denied for schema public` | PG15+ 는 public 스키마 권한이 제한적. `GRANT ALL ON SCHEMA public TO zzoop;` 실행 |
| `extension "pgcrypto" is not available` | 무시 가능(내장 `gen_random_uuid()` 사용). PG12 이하라면 contrib 설치 필요 |
