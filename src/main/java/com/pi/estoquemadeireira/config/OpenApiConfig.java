
package com.pi.estoquemadeireira.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "bearerAuth";

    @Bean
    public OpenAPI estoqueMadeireiraOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Estoque Madeireira API")
                        .description("API REST para gestao de estoque e vendas de uma madeireira. "
                                + "Modulos: Produtos (controle de estoque), Vendas (baixa automatica "
                                + "de estoque em transacao atomica), Clientes e consulta de endereco "
                                + "via integracao externa com a API ViaCEP (Spring Cloud OpenFeign).")
                        .version("1.0.0")
                        .contact(new Contact().name("Projeto Final - Back-end Spring Boot")))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("Informe o token JWT obtido no endpoint /auth/login.")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }
}
