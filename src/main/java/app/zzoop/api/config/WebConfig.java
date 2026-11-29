package app.zzoop.api.config;

import app.zzoop.api.security.AdminAuthArgumentResolver;
import app.zzoop.api.security.AuthUserArgumentResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 웹 계층 공통 설정 — 인자 리졸버, CORS, 공용 빈.
 */
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(AuthProperties.class)
public class WebConfig implements WebMvcConfigurer {

    private final AuthUserArgumentResolver authUserArgumentResolver;
    private final AdminAuthArgumentResolver adminAuthArgumentResolver;

    @Value("${zzoop.cors.allowed-origins:}")
    private List<String> allowedOrigins;

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(authUserArgumentResolver);
        resolvers.add(adminAuthArgumentResolver);
    }

    /**
     * 웹은 Next rewrites 프록시로 동일 출처에서 호출하므로 평소엔 CORS 가 필요 없다.
     * 모바일 웹뷰·직접 호출 디버깅을 위해 지정된 오리진만 열어 둔다.
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins == null || allowedOrigins.isEmpty()) return;
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)  // 리프레시 쿠키 전달용
                .maxAge(3600);
    }

    /** BCrypt. 비밀번호 해싱에만 Spring Security 를 쓴다. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** 소셜 프로바이더 토큰 검증용 HTTP 클라이언트 */
    @Bean
    public RestClient socialRestClient() {
        return RestClient.builder().build();
    }
}
