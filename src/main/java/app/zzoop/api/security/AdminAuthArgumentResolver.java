package app.zzoop.api.security;

import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * {@link AdminAuth} 가 붙은 파라미터에 {@link AdminPrincipal} 을 주입한다.
 *
 * 관리자 인가는 이 한 곳에서만 판단한다. 컨트롤러마다 if 문을 흩뿌리면
 * 새 엔드포인트를 추가할 때 검사를 빠뜨리기 쉽기 때문이다.
 */
@Component
@RequiredArgsConstructor
public class AdminAuthArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(AdminAuth.class)
                && AdminPrincipal.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        Object attr = request == null ? null : request.getAttribute(JwtAuthenticationFilter.ATTR_ADMIN);

        AdminAuth annotation = parameter.getParameterAnnotation(AdminAuth.class);
        boolean required = annotation == null || annotation.required();
        boolean superOnly = annotation != null && annotation.superOnly();

        if (attr == null) {
            if (required) {
                throw new ApiException(ErrorCode.UNAUTHORIZED, "관리자 로그인이 필요합니다.");
            }
            return null;
        }

        AdminPrincipal principal = (AdminPrincipal) attr;
        if (superOnly && !principal.isSuperAdmin()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "최고 관리자만 사용할 수 있는 기능입니다.");
        }
        return principal;
    }
}
