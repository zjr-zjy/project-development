package com.fjut.jw.shared.internal.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 文档入口:Swagger UI /swagger-ui.html,JSON /v3/api-docs。
 * 各业务模块的 Controller 由 springdoc 自动扫描,无需手写文档。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI jwOpenApi() {
        return new OpenAPI().info(new Info()
                .title("学校教务管理系统 API")
                .description("模块化单体(Spring Modulith),统一返回 { code, message, data };"
                        + "认证采用 Session + CSRF,详见 docs/接口规范.md。")
                .version("0.1.0")
                .license(new License().name("课程项目")));
    }
}
