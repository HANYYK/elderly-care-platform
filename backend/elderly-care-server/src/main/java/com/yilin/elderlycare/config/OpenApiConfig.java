package com.yilin.elderlycare.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Springdoc OpenAPI / Knife4j 接口文档配置
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "BearerAuth";

    @Bean
    public OpenAPI elderlyCareOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("安颐云 · 社区养老服务管理系统 API 文档")
                        .description("基于 Spring Boot 3 + MyBatis-Plus + Spring Security + JWT 的社区养老服务管理系统后端接口文档")
                        .version("v1.0.0")
                        .contact(new Contact().name("安颐云研发团队")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("请输入登录后获得的 JWT Token（无需重复填写 Bearer 前缀）")));
    }
}
