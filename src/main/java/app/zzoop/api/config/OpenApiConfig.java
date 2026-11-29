package app.zzoop.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * OpenAPI 문서 메타데이터 설정.
 * 문서 JSON: /v3/api-docs, Scalar UI: /scalar
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI zzoopOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("ZZOOP API")
                        .description("위치기반 보물찾기 서비스 ZZOOP 백엔드 API 문서")
                        .version("v0.0.1")
                        .contact(new Contact().name("ZZOOP").email("dev@zzoop.app"))
                        .license(new License().name("Proprietary")))
                .servers(List.of(
                        new Server().url("http://localhost:8080").description("Local"),
                        new Server().url("https://api.zzoop.app").description("Production")
                ));
    }
}
