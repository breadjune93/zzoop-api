package app.zzoop.api.security;

import java.lang.annotation.*;

/**
 * 컨트롤러 파라미터에 현재 로그인 관리자를 주입한다.
 *
 * <pre>
 * &#64;GetMapping("/users")
 * public Page&lt;...&gt; list(&#64;AdminAuth AdminPrincipal admin) { ... }
 * </pre>
 *
 * required=true(기본) 인데 관리자 토큰이 없으면 401 을 던진다.
 * superOnly=true 면 SUPER_ADMIN 이 아닐 때 403 을 던진다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AdminAuth {
    boolean required() default true;

    boolean superOnly() default false;
}
