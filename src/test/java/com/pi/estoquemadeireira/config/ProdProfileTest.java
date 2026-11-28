package com.pi.estoquemadeireira.config;

import com.pi.estoquemadeireira.EstoqueMadeireiraApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

// PIC-34: garante que o perfil "prod" (application-prod.yml) le tudo que e sensivel
// de variavel de ambiente, SEM valor padrao, e que sem JWT_SECRET a API nao sobe.
class ProdProfileTest {

    // Em producao estas chaves NAO podem ter valor padrao (o "${NOME}" puro, sem ":padrao")
    private static final Map<String, String> SEM_PADRAO = Map.of(
            "spring.datasource.url", "${DB_URL}",
            "spring.datasource.username", "${DB_USERNAME}",
            "spring.datasource.password", "${DB_PASSWORD}",
            "app.jwt.secret", "${JWT_SECRET}",
            "app.cors.origins", "${CORS_ORIGINS}",
            "app.upload.dir", "${UPLOAD_DIR}");

    private static final String SEGREDO_TESTE = "segredo-de-teste-com-mais-de-32-caracteres!!";

    @Test
    void prodYmlNaoTemValorPadraoParaVariaveisSensiveis() throws Exception {
        List<PropertySource<?>> fontes = new YamlPropertySourceLoader()
                .load("prod", new ClassPathResource("application-prod.yml"));
        PropertySource<?> prod = fontes.get(0);

        SEM_PADRAO.forEach((chave, esperado) ->
                assertThat(String.valueOf(prod.getProperty(chave)))
                        .as("%s deve vir de variavel de ambiente sem padrao", chave)
                        .isEqualTo(esperado));

        assertThat(String.valueOf(prod.getProperty("spring.jpa.hibernate.ddl-auto"))).isEqualTo("validate");
        assertThat(String.valueOf(prod.getProperty("spring.flyway.enabled"))).isEqualTo("true");
        assertThat(String.valueOf(prod.getProperty("springdoc.swagger-ui.enabled"))).isEqualTo("true");
    }

    @Test
    void perfilProdSobeQuandoTodasAsVariaveisEstaoDefinidas() {
        List<String> args = argumentosDeProd();
        args.add("--JWT_SECRET=" + SEGREDO_TESTE);

        try (ConfigurableApplicationContext ctx = subirComPerfilProd(args)) {
            Environment env = ctx.getEnvironment();
            assertThat(env.getActiveProfiles()).contains("prod");
            assertThat(env.getProperty("app.jwt.secret")).isEqualTo(SEGREDO_TESTE);
            assertThat(env.getProperty("app.cors.origins")).isEqualTo("http://203.0.113.10");
            assertThat(env.getProperty("app.upload.dir")).isEqualTo("target/uploads-prod-test");
            assertThat(env.getProperty("app.jwt.expiracao-minutos")).isEqualTo("120");
        }
    }

    @Test
    void perfilProdNaoSobeSemJwtSecret() {
        // Se a maquina tiver JWT_SECRET de verdade no ambiente, este cenario nao da para simular
        assumeTrue(System.getenv("JWT_SECRET") == null, "JWT_SECRET definido no ambiente da maquina");

        assertThatThrownBy(() -> subirComPerfilProd(argumentosDeProd()).close())
                .hasStackTraceContaining("JWT_SECRET");
    }

    // Simula as variaveis da EC2, mas apontando para o H2 em memoria (nao precisa de MySQL).
    // Vao como argumentos de linha de comando, que tem prioridade sobre o application-prod.yml.
    private static List<String> argumentosDeProd() {
        List<String> args = new ArrayList<>();
        args.add("--DB_URL=jdbc:h2:mem:prod_profile_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        args.add("--DB_USERNAME=sa");
        args.add("--DB_PASSWORD=");
        args.add("--CORS_ORIGINS=http://203.0.113.10");
        args.add("--UPLOAD_DIR=target/uploads-prod-test");
        // Porta aleatoria para nao brigar com uma API rodando na 8080
        args.add("--PORT=0");
        // No H2 o "validate" acusaria diferencas de tipo irrelevantes (mesmo motivo do application-test.yml)
        args.add("--spring.jpa.hibernate.ddl-auto=none");
        return args;
    }

    private static ConfigurableApplicationContext subirComPerfilProd(List<String> args) {
        return new SpringApplicationBuilder(EstoqueMadeireiraApplication.class)
                .profiles("prod")
                .run(args.toArray(String[]::new));
    }
}
