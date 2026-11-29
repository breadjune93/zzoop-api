# -*- coding: utf-8 -*-
"""
관리자 분리 작업의 기존 파일 수정 + 신규 파일 배치.

멱등하다. 이미 적용된 부분은 건너뛴다.
실행: python3 <이 파일>
"""
import io, os, shutil, sys

HOME = os.environ["HOME"]
API = os.path.join(HOME, "mnt", "zzoop", "zzoop-api")
SRC = os.path.join(API, "src", "main", "java", "app", "zzoop", "api")
RES = os.path.join(API, "src", "main", "resources")
INCOMING = os.path.join(API, "_to_delete", "incoming", "java")

changed, skipped = [], []


def read(p):
    return io.open(p, encoding="utf-8").read()


def write(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)


def patch(rel, marker, old, new, base=None):
    """marker 가 이미 있으면 건너뛴다."""
    p = os.path.join(base or SRC, rel)
    s = read(p)
    if marker in s:
        skipped.append(rel)
        return
    if old not in s:
        raise SystemExit("!! anchor not found in %s\n---\n%s\n---" % (rel, old[:200]))
    write(p, s.replace(old, new, 1))
    changed.append(rel)


# ══════════════════════════════════════════════════════════════════
# 0. 신규 파일 배치
# ══════════════════════════════════════════════════════════════════
if os.path.isdir(INCOMING):
    for root, _dirs, files in os.walk(INCOMING):
        for fn in files:
            if not fn.endswith(".java"):
                continue
            srcp = os.path.join(root, fn)
            rel = os.path.relpath(srcp, INCOMING)
            dstp = os.path.join(SRC, rel)
            os.makedirs(os.path.dirname(dstp), exist_ok=True)
            shutil.copyfile(srcp, dstp)
            changed.append("new: " + rel.replace(os.sep, "/"))
else:
    print("!! incoming 디렉터리가 없습니다: %s" % INCOMING)
    sys.exit(1)

# 0-b. 마이그레이션 배치
INCOMING_SQL = os.path.join(API, "_to_delete", "incoming", "sql")
if os.path.isdir(INCOMING_SQL):
    dst_dir = os.path.join(RES, "db", "migration", "mysql")
    os.makedirs(dst_dir, exist_ok=True)
    for fn in sorted(os.listdir(INCOMING_SQL)):
        if fn.endswith(".sql"):
            shutil.copyfile(os.path.join(INCOMING_SQL, fn), os.path.join(dst_dir, fn))
            changed.append("new: db/migration/mysql/" + fn)


# ══════════════════════════════════════════════════════════════════
# 1. TokenType — 관리자 토큰 종류 추가
# ══════════════════════════════════════════════════════════════════
patch("security/TokenType.java", "ADMIN_ACCESS",
      """    /** 소셜 인증은 끝났지만 휴대폰 인증이 남은 상태를 이어 주는 토큰 */
    REGISTRATION
}""",
      """    /** 소셜 인증은 끝났지만 휴대폰 인증이 남은 상태를 이어 주는 토큰 */
    REGISTRATION,
    /**
     * 관리자 세션 토큰. 회원 토큰과 typ 이 달라 서로 바꿔 쓸 수 없다 —
     * 회원 액세스 토큰으로 관리자 API 를 부르면 파싱 단계에서 걸린다.
     */
    ADMIN_ACCESS
}""")


# ══════════════════════════════════════════════════════════════════
# 2. JwtTokenProvider — 관리자 토큰 발급/검증
# ══════════════════════════════════════════════════════════════════
patch("security/JwtTokenProvider.java", "createAdminToken",
      "import app.zzoop.api.config.AuthProperties;",
      "import app.zzoop.api.config.AuthProperties;\n"
      "import app.zzoop.api.domain.admin.Admin;\n"
      "import app.zzoop.api.domain.admin.AdminRole;")

patch("security/JwtTokenProvider.java", "CLAIM_USERNAME",
      '    private static final String CLAIM_NAME = "name";',
      '    private static final String CLAIM_NAME = "name";\n'
      '    private static final String CLAIM_USERNAME = "username";')

patch("security/JwtTokenProvider.java", "resolveAdminToken",
      "    // ── 유틸 ────────────────────────────────────────────────────────",
      """    // ── 관리자 ──────────────────────────────────────────────────────

    /**
     * 관리자 세션 토큰. httpOnly 쿠키로만 오간다.
     *
     * 회원 쪽과 달리 리프레시 회전이 없다. 대신 수명이 길고(기본 8시간),
     * 등급·차단 여부는 매 요청 DB 로 되짚는다(AdminAuthService.require).
     */
    public String createAdminToken(Admin admin) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(props.getIssuer())
                .subject(admin.getUuid().toString())
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, TokenType.ADMIN_ACCESS.name())
                .claim(CLAIM_ROLE, admin.getRole().name())
                .claim(CLAIM_USERNAME, admin.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.getAdminTokenTtl())))
                .signWith(key)
                .compact();
    }

    /** 관리자 토큰에서 주체를 뽑는다. 유효하지 않으면 null. */
    public AdminPrincipal resolveAdminToken(String token) {
        try {
            Claims claims = parse(token, TokenType.ADMIN_ACCESS);
            return new AdminPrincipal(
                    UUID.fromString(claims.getSubject()),
                    AdminRole.valueOf(claims.get(CLAIM_ROLE, String.class)),
                    claims.get(CLAIM_USERNAME, String.class));
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("관리자 토큰 검증 실패: {}", e.getMessage());
            return null;
        }
    }

    // ── 유틸 ────────────────────────────────────────────────────────""")


# ══════════════════════════════════════════════════════════════════
# 3. JwtAuthenticationFilter — 관리자 쿠키 읽기
# ══════════════════════════════════════════════════════════════════
patch("security/JwtAuthenticationFilter.java", "ATTR_ADMIN",
      """import jakarta.servlet.FilterChain;""",
      """import app.zzoop.api.config.AuthProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;""")

patch("security/JwtAuthenticationFilter.java", 'zzoop.auth.admin"',
      """    public static final String ATTR_PRINCIPAL = "zzoop.auth.principal";
    private static final String BEARER = "Bearer ";

    private final JwtTokenProvider tokenProvider;""",
      """    public static final String ATTR_PRINCIPAL = "zzoop.auth.principal";
    /** 관리자 주체. 회원 주체와 별개 슬롯이라 서로 섞이지 않는다. */
    public static final String ATTR_ADMIN = "zzoop.auth.admin";
    private static final String BEARER = "Bearer ";

    private final JwtTokenProvider tokenProvider;
    private final AuthProperties props;""")

patch("security/JwtAuthenticationFilter.java", "resolveAdminToken",
      """        chain.doFilter(request, response);
    }
}""",
      """        // 관리자 세션은 httpOnly 쿠키로만 온다. Authorization 헤더를 쓰지 않으므로
        // 회원 토큰을 헤더에 담아 관리자 API 를 호출하는 경로 자체가 없다.
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (!props.getAdminCookieName().equals(cookie.getName())) continue;
                AdminPrincipal admin = tokenProvider.resolveAdminToken(cookie.getValue());
                if (admin != null) {
                    request.setAttribute(ATTR_ADMIN, admin);
                }
                break;
            }
        }

        chain.doFilter(request, response);
    }
}""")


# ══════════════════════════════════════════════════════════════════
# 4. AuthPrincipal — isAdmin 제거 (ADMIN 은 더 이상 회원 권한이 아니다)
# ══════════════════════════════════════════════════════════════════
patch("security/AuthPrincipal.java", "관리자는 admins",
      """public record AuthPrincipal(UUID uuid, Role role, String handle) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isPartner() {""",
      """public record AuthPrincipal(UUID uuid, Role role, String handle) {

    // 관리자는 admins 테이블로 분리되었다(V7). 관리자 주체는
    // app.zzoop.api.security.AdminPrincipal 이며 여기에는 등장하지 않는다.

    public boolean isPartner() {""")


# ══════════════════════════════════════════════════════════════════
# 5. AuthProperties — 관리자 세션 설정
# ══════════════════════════════════════════════════════════════════
patch("config/AuthProperties.java", "adminCookieName",
      "    // ── 휴대폰 인증 ──────────────────────────────────────────────────",
      """    // ── 관리자 세션 ──────────────────────────────────────────────────

    /**
     * 관리자 세션 토큰 수명.
     * 관리자는 리프레시 회전을 쓰지 않고 이 토큰 하나로 버틴다.
     * 만료되면 다시 로그인한다. (근거는 AdminAuthService 클래스 주석)
     */
    private Duration adminTokenTtl = Duration.ofHours(8);

    /** 관리자 세션 쿠키 이름. 회원 리프레시 쿠키(zzoop_rt)와 다르다. */
    private String adminCookieName = "zzoop_at";

    /** 관리자 API 에만 실려 나가도록 Path 를 좁힌다. */
    private String adminCookiePath = "/api/v1/admin";

    // ── 휴대폰 인증 ──────────────────────────────────────────────────""")


# ══════════════════════════════════════════════════════════════════
# 6. CookieFactory — 관리자 세션 쿠키
# ══════════════════════════════════════════════════════════════════
patch("auth/CookieFactory.java", "createAdminSession",
      """    public String cookieName() {
        return props.getRefreshCookieName();
    }""",
      """    public String cookieName() {
        return props.getRefreshCookieName();
    }

    // ── 관리자 세션 ─────────────────────────────────────────────────
    //
    // 회원 리프레시 쿠키와 이름·Path 가 다르다. 관리자 콘솔은 토큰을 JS 에
    // 두지 않고 이 쿠키 하나로만 인증한다(새로고침해도 세션이 유지된다).

    public ResponseCookie createAdminSession(String token) {
        return adminBase(token)
                .maxAge(props.getAdminTokenTtl())
                .build();
    }

    public ResponseCookie expireAdminSession() {
        return adminBase("")
                .maxAge(Duration.ZERO)
                .build();
    }

    private ResponseCookie.ResponseCookieBuilder adminBase(String value) {
        return ResponseCookie.from(props.getAdminCookieName(), value)
                .httpOnly(true)
                .secure(props.isRefreshCookieSecure())
                .path(props.getAdminCookiePath())
                .sameSite(props.getRefreshCookieSameSite());
    }""")


# ══════════════════════════════════════════════════════════════════
# 7. WebConfig — 관리자 인자 리졸버 등록
# ══════════════════════════════════════════════════════════════════
patch("config/WebConfig.java", "AdminAuthArgumentResolver",
      "import app.zzoop.api.security.AuthUserArgumentResolver;",
      "import app.zzoop.api.security.AdminAuthArgumentResolver;\n"
      "import app.zzoop.api.security.AuthUserArgumentResolver;")

patch("config/WebConfig.java", "adminAuthArgumentResolver",
      """    private final AuthUserArgumentResolver authUserArgumentResolver;""",
      """    private final AuthUserArgumentResolver authUserArgumentResolver;
    private final AdminAuthArgumentResolver adminAuthArgumentResolver;""")

patch("config/WebConfig.java", "resolvers.add(adminAuthArgumentResolver)",
      """        resolvers.add(authUserArgumentResolver);""",
      """        resolvers.add(authUserArgumentResolver);
        resolvers.add(adminAuthArgumentResolver);""")


# ══════════════════════════════════════════════════════════════════
# 8. Role — ADMIN 제거
# ══════════════════════════════════════════════════════════════════
patch("domain/member/Role.java", "V7 에서",
      """/**
 * 회원 권한.
 * 웹 헤더가 등급별로 다른 진입 버튼(파트너 센터 / 관리자 콘솔)을 노출하므로
 * PARTNER 를 포함한다. 프런트의 zzoop-web/src/app/lib/session.ts 의 Role 과
 * 값이 정확히 일치해야 한다.
 */
public enum Role {
    /** 일반 회원 */
    USER,
    /** 제휴사·광고주 */
    PARTNER,
    /** 운영자 */
    ADMIN
}""",
      """/**
 * 회원 권한.
 *
 * ⚠️ ADMIN 은 V7 에서 빠졌다. 운영자는 users 가 아니라 admins 테이블로
 * 분리되었고 등급은 {@link app.zzoop.api.domain.admin.AdminRole} 이 갖는다.
 * DB 에도 ck_users_role CHECK (role IN ('USER','PARTNER')) 가 걸려 있으므로
 * 여기에 ADMIN 을 되살리면 INSERT 가 실패한다.
 *
 * 프런트의 zzoop-web/src/app/lib/session.ts 의 Role 과 값이 정확히 일치해야 한다.
 */
public enum Role {
    /** 일반 회원 */
    USER,
    /** 제휴사·광고주 */
    PARTNER
}""")


# ══════════════════════════════════════════════════════════════════
# 9. User — isAdmin 제거, changeStatus 추가
# ══════════════════════════════════════════════════════════════════
patch("domain/member/User.java", "changeStatus",
      """    public boolean isAdmin() {
        return this.role == Role.ADMIN;
    }

    public boolean isDeleted() {""",
      """    /**
     * 관리자 콘솔의 상태 변경(정상 / 차단 / 휴면).
     * block()/unblock() 은 두 상태만 다루므로 DORMANT 까지 필요한 곳에서 쓴다.
     */
    public void changeStatus(UserStatus status) {
        if (status != null) this.status = status;
    }

    public boolean isDeleted() {""")

patch("domain/member/User.java", "관리자(role=ADMIN)는 더 이상",
      """ * 회원(users). 관리자(role=ADMIN), 파트너(role=PARTNER)도 이 테이블로 관리한다.""",
      """ * 회원(users). 파트너(role=PARTNER)도 이 테이블로 관리한다.
 * 관리자(role=ADMIN)는 더 이상 여기 없다 — V7 에서 admins 테이블로 분리했다.""")


# ══════════════════════════════════════════════════════════════════
# 10. UserRepository — 관리자 콘솔용 검색
# ══════════════════════════════════════════════════════════════════
patch("domain/member/UserRepository.java", "searchForAdmin",
      """import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;""",
      """import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;""")

patch("domain/member/UserRepository.java", "관리자 콘솔의 사용자 목록",
      """    boolean existsByPhone(String phone);
}""",
      """    boolean existsByPhone(String phone);

    /**
     * 관리자 콘솔의 사용자 목록.
     *
     * keyword 는 아이디·이름·이메일·휴대폰을 부분 일치로 찾는다.
     * 탈퇴한 계정(deletedAt != null)은 제외한다 — 목록의 기본 관심사는
     * 현재 사용자이고, 탈퇴 계정은 상세 조회로 여전히 확인할 수 있다.
     */
    @Query(\"\"\"
           select u from User u
            where u.deletedAt is null
              and (:keyword is null
                   or u.handle like concat('%', :keyword, '%')
                   or u.name   like concat('%', :keyword, '%')
                   or u.email  like concat('%', :keyword, '%')
                   or u.phone  like concat('%', :keyword, '%'))
              and (:status is null or u.status = :status)
           \"\"\")
    Page<User> searchForAdmin(@Param(\"keyword\") String keyword,
                              @Param(\"status\") UserStatus status,
                              Pageable pageable);
}""")


# ══════════════════════════════════════════════════════════════════
# 11. application.properties — 관리자 세션 설정
# ══════════════════════════════════════════════════════════════════
props_path = os.path.join(RES, "application.properties")
p = read(props_path)
if "admin-cookie-name" in p:
    skipped.append("application.properties")
else:
    anchor = "zzoop.auth.refresh-cookie-secure=${AUTH_COOKIE_SECURE:false}"
    if anchor not in p:
        raise SystemExit("!! anchor not found in application.properties")
    p = p.replace(anchor, anchor + """

# ── 관리자 세션 ─────────────────────────────────────────────────────────
# 관리자는 회원과 저장소(admins)도, 로그인 경로도 다르다.
# 토큰은 httpOnly 쿠키 하나로만 오가며 리프레시 회전이 없다. 만료되면 재로그인.
zzoop.auth.admin-token-ttl=PT8H
zzoop.auth.admin-cookie-name=zzoop_at
zzoop.auth.admin-cookie-path=/api/v1/admin""", 1)
    write(props_path, p)
    changed.append("application.properties")


# ══════════════════════════════════════════════════════════════════
print("=== changed ===")
for c in changed:
    print("  " + c)
print("=== skipped (already applied) ===")
for s in skipped:
    print("  " + s)
