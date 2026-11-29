package app.zzoop.api.security;

import app.zzoop.api.config.AuthProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Authorization: Bearer 헤더를 읽어 인증 주체를 요청 속성에 심는다.
 *
 * Spring Security 필터 체인을 쓰지 않는 이유:
 * 이 서비스의 인가 규칙은 "토큰이 있으면 주체를 붙이고, 필요한 엔드포인트에서
 * 직접 확인" 수준이라 전체 체인을 들이는 비용이 이득보다 크다.
 * 규칙이 복잡해지면(메서드 보안, 권한 표현식) 그때 Security 로 옮기면 된다.
 *
 * 이 필터는 토큰이 없거나 잘못돼도 요청을 막지 않는다. 접근 통제는
 * {@link AuthUserArgumentResolver} 와 각 컨트롤러가 담당한다.
 */
@Component
@Order(1)
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String ATTR_PRINCIPAL = "zzoop.auth.principal";
    /** 관리자 주체. 회원 주체와 별개 슬롯이라 서로 섞이지 않는다. */
    public static final String ATTR_ADMIN = "zzoop.auth.admin";
    private static final String BEARER = "Bearer ";

    private final JwtTokenProvider tokenProvider;
    private final AuthProperties props;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            String token = header.substring(BEARER.length()).trim();
            if (!token.isEmpty()) {
                AuthPrincipal principal = tokenProvider.resolveAccessToken(token);
                if (principal != null) {
                    request.setAttribute(ATTR_PRINCIPAL, principal);
                }
            }
        }
        // 관리자 세션은 httpOnly 쿠키로만 온다. Authorization 헤더를 쓰지 않으므로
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
}
