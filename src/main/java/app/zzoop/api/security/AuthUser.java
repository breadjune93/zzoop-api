package app.zzoop.api.security;

import java.lang.annotation.*;

/**
 * 컨트롤러 파라미터에 현재 로그인 사용자를 주입한다.
 *
 * <pre>
 * &#64;GetMapping("/me")
 * public MeResponse me(&#64;AuthUser AuthPrincipal principal) { ... }
 * </pre>
 *
 * required=true(기본) 인데 토큰이 없으면 401 을 던진다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuthUser {
    boolean required() default true;
}
