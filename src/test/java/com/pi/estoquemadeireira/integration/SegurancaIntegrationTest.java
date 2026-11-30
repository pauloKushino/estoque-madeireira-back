package com.pi.estoquemadeireira.integration;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PIC-18: testes de seguranca (401/403) de ponta a ponta.
//
// Como ler os codigos:
//   401 Unauthorized = "nao sei quem e voce" (sem token, ou token invalido/expirado)
//   403 Forbidden    = "sei quem e voce, mas voce nao pode fazer isso" (USER tentando acao de ADMIN)
//   Qualquer outro codigo (200, 201, 204, 400, 404...) = a requisicao PASSOU pela seguranca
//   e chegou no controller. Ex.: ADMIN mandando {} em POST /produtos recebe 400 (validacao),
//   o que prova que ele tinha permissao.
//
// O que ja era testado antes (e nao repetimos aqui):
//   AuthIntegrationTest (login certo/errado, /auth/me, token adulterado),
//   AutorizacaoPerfilIntegrationTest (PIC-15: exemplos de 401/403 com token real),
//   CorsEndpointsPublicosIntegrationTest (CORS, Swagger, /health),
//   ProdutoImagemUploadIntegrationTest (permissoes do upload), TokenServiceTest, SecurityConfigTest.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SegurancaIntegrationTest {

    // Id que nao existe no banco: ADMIN recebe 404, o que mostra que passou pela seguranca
    private static final long ID_INEXISTENTE = 999_999L;

    // Tokens reais (login de verdade) guardados para nao repetir o BCrypt em cada linha da matriz
    private static final Map<String, String> TOKENS = new HashMap<>();

    @Autowired
    private MockMvc mockMvc;

    // O mesmo encoder que a API usa no login (assina com a chave de app.jwt.secret)
    @Autowired
    private JwtEncoder jwtEncoder;

    // Faz login em /auth/login e devolve "Bearer <token>"
    private String bearer(String username, String senha) throws Exception {
        if (!TOKENS.containsKey(username)) {
            String resposta = mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username": "%s", "senha": "%s"}
                                    """.formatted(username, senha)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            TOKENS.put(username, JsonPath.read(resposta, "$.token"));
        }
        return "Bearer " + TOKENS.get(username);
    }

    // Monta a requisicao a partir do texto da tabela (GET, POST, PUT, DELETE ou IMAGEM = upload multipart)
    private AbstractMockHttpServletRequestBuilder<?> requisicao(String metodo, String rota) {
        String uri = rota.replace("{id}", String.valueOf(ID_INEXISTENTE));
        return switch (metodo) {
            case "GET" -> get(uri);
            case "POST" -> post(uri).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "PUT" -> put(uri).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "DELETE" -> delete(uri);
            case "IMAGEM" -> multipart(uri).file(new MockMultipartFile("arquivo", "foto.png", "image/png",
                    new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0}));
            default -> throw new IllegalArgumentException("metodo desconhecido: " + metodo);
        };
    }

    // Gera um token assinado com o encoder informado, com as datas e roles que o teste quiser
    private String tokenAssinado(JwtEncoder encoder, Instant emitidoEm, Instant expiraEm, List<String> roles) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("estoque-madeireira-api")
                .subject("admin")
                .issuedAt(emitidoEm)
                .expiresAt(expiraEm);
        if (roles != null) {
            claims.claim("roles", roles);
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private String tokenValidoAdmin() {
        Instant agora = Instant.now();
        return tokenAssinado(jwtEncoder, agora, agora.plus(1, ChronoUnit.HOURS), List.of("ADMIN"));
    }

    private String tokenExpirado(String role) {
        Instant agora = Instant.now();
        return tokenAssinado(jwtEncoder, agora.minus(3, ChronoUnit.HOURS), agora.minus(1, ChronoUnit.HOURS),
                List.of(role));
    }

    // ------------------------------------------------------------------------------------------
    // 1) Matriz metodo x rota x perfil
    // ------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Matriz metodo x rota x perfil (token real do login)")
    class Matriz {

        // Colunas: metodo, rota, status esperado para USER, status esperado para ADMIN
        @ParameterizedTest(name = "{0} {1} -> sem token 401 | USER {2} | ADMIN {3}")
        @CsvSource({
                // ---- produtos: GET para os dois perfis; POST/PUT/DELETE/imagem so ADMIN ----
                "GET,    /produtos,               200, 200",
                "GET,    /produtos/{id},          404, 404",
                "GET,    /produtos/{id}/estoque,  404, 404",
                "GET,    /produtos/{id}/imagem,   404, 404",
                "POST,   /produtos,               403, 400",
                "PUT,    /produtos/{id},          403, 400",
                "DELETE, /produtos/{id},          403, 404",
                "IMAGEM, /produtos/{id}/imagem,   403, 404",
                // ---- clientes: GET para os dois perfis; POST/PUT/DELETE so ADMIN ----
                "GET,    /clientes,               200, 200",
                "GET,    /clientes/{id},          404, 404",
                "POST,   /clientes,               403, 400",
                "PUT,    /clientes/{id},          403, 400",
                "DELETE, /clientes/{id},          403, 404",
                // ---- vendas: qualquer usuario logado consulta e registra ----
                "GET,    /vendas,                 200, 200",
                "GET,    /vendas/{id},            404, 404",
                "POST,   /vendas,                 400, 400",
                // ---- dados de quem esta logado ----
                "GET,    /auth/me,                200, 200"
        })
        @DisplayName("Cada rota responde 401 sem token e o status certo para USER e ADMIN")
        void matrizDePermissoes(String metodo, String rota, int esperadoUser, int esperadoAdmin) throws Exception {
            // sem token -> 401 em TODAS as rotas de negocio
            mockMvc.perform(requisicao(metodo, rota))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(requisicao(metodo, rota)
                            .header(HttpHeaders.AUTHORIZATION, bearer("user", "user123")))
                    .andExpect(status().is(esperadoUser));

            mockMvc.perform(requisicao(metodo, rota)
                            .header(HttpHeaders.AUTHORIZATION, bearer("admin", "admin123")))
                    .andExpect(status().is(esperadoAdmin));
        }

        @Test
        @DisplayName("ADMIN faz o ciclo completo com token real: cria (201), edita (200) e exclui (204)")
        void adminCicloCompleto() throws Exception {
            String admin = bearer("admin", "admin123");

            String produtoCriado = mockMvc.perform(post("/produtos")
                            .header(HttpHeaders.AUTHORIZATION, admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"nome": "Tabua PIC-18", "unidadeMedida": "UNIDADE",
                                     "quantidadeEstoque": 10, "precoUnitario": 25.00}
                                    """))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            Number produtoId = JsonPath.read(produtoCriado, "$.id");

            mockMvc.perform(put("/produtos/{id}", produtoId)
                            .header(HttpHeaders.AUTHORIZATION, admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"nome": "Tabua PIC-18 editada", "unidadeMedida": "UNIDADE",
                                     "quantidadeEstoque": 12, "precoUnitario": 26.00}
                                    """))
                    .andExpect(status().isOk());

            mockMvc.perform(delete("/produtos/{id}", produtoId).header(HttpHeaders.AUTHORIZATION, admin))
                    .andExpect(status().isNoContent());

            String clienteCriado = mockMvc.perform(post("/clientes")
                            .header(HttpHeaders.AUTHORIZATION, admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"nome": "Cliente PIC-18"}
                                    """))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            Number clienteId = JsonPath.read(clienteCriado, "$.id");

            mockMvc.perform(put("/clientes/{id}", clienteId)
                            .header(HttpHeaders.AUTHORIZATION, admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"nome": "Cliente PIC-18 editado"}
                                    """))
                    .andExpect(status().isOk());

            mockMvc.perform(delete("/clientes/{id}", clienteId).header(HttpHeaders.AUTHORIZATION, admin))
                    .andExpect(status().isNoContent());
        }
    }

    // ------------------------------------------------------------------------------------------
    // 2) Token invalido -> 401
    // ------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Token invalido e recusado com 401")
    class TokenInvalido {

        @Test
        @DisplayName("Controle: token bem assinado e dentro da validade e aceito (200)")
        void tokenValidoEAceito() throws Exception {
            mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenValidoAdmin()))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("Token expirado (venceu ha 1 hora) devolve 401 com invalid_token")
        void tokenVencidoDa401() throws Exception {
            mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenExpirado("ADMIN")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                            startsWith("Bearer error=\"invalid_token\"")));
        }

        @Test
        @DisplayName("Token assinado com OUTRA chave (falsificado) devolve 401, mesmo dizendo ser ADMIN")
        void tokenDeOutraChave() throws Exception {
            SecretKeySpec outraChave = new SecretKeySpec(
                    "chave-de-um-atacante-com-mais-de-32-caracteres".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            JwtEncoder encoderFalso = new NimbusJwtEncoder(new ImmutableSecret<>(outraChave));
            Instant agora = Instant.now();
            String falsificado = tokenAssinado(encoderFalso, agora, agora.plus(1, ChronoUnit.HOURS), List.of("ADMIN"));

            mockMvc.perform(delete("/produtos/{id}", ID_INEXISTENTE)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + falsificado))
                    .andExpect(status().isUnauthorized());
        }

        @ParameterizedTest(name = "Bearer \"{0}\" -> 401")
        @ValueSource(strings = {"isso-nao-e-um-jwt", "abc.def.ghi", "eyJhbGciOiJIUzI1NiJ9.e30."})
        @DisplayName("Token malformado devolve 401")
        void tokenMalformado(String token) throws Exception {
            mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Token valido mas SEM o prefixo 'Bearer ' no header devolve 401")
        void headerSemPrefixoBearer() throws Exception {
            mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, tokenValidoAdmin()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Login por Basic (usuario:senha no header) nao vale na API: 401")
        void headerBasicNaoVale() throws Exception {
            mockMvc.perform(get("/produtos").with(httpBasic("admin", "admin123")))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Header 'Bearer ' vazio devolve 401")
        void bearerVazio() throws Exception {
            mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, "Bearer "))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Token valido sem a claim 'roles': consulta (200), mas nao exclui (403)")
        void tokenSemRoles() throws Exception {
            Instant agora = Instant.now();
            String semRoles = "Bearer " + tokenAssinado(jwtEncoder, agora, agora.plus(1, ChronoUnit.HOURS), null);

            mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, semRoles))
                    .andExpect(status().isOk());
            mockMvc.perform(delete("/produtos/{id}", ID_INEXISTENTE).header(HttpHeaders.AUTHORIZATION, semRoles))
                    .andExpect(status().isForbidden());
        }
    }

    // ------------------------------------------------------------------------------------------
    // 3) Formato da resposta de 401/403
    // ------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Formato da resposta de 401 e 403")
    class FormatoDaResposta {

        // Os 401/403 sao gerados pelo Spring Security ANTES de chegar no controller, entao
        // nao passam pelo GlobalExceptionHandler: o corpo vem vazio e o motivo vai no header
        // WWW-Authenticate (padrao RFC 6750). Quem usa o ApiError e so o login errado.
        @Test
        @DisplayName("401 sem token: corpo vazio e header WWW-Authenticate: Bearer")
        void corpoDo401() throws Exception {
            // No Spring Security 7 o header vem como: Bearer resource_metadata="http://.../oauth-protected-resource"
            mockMvc.perform(get("/produtos"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
                    .andExpect(content().string(emptyString()));
        }

        @Test
        @DisplayName("403 de USER: corpo vazio e header WWW-Authenticate com insufficient_scope")
        void corpoDo403() throws Exception {
            mockMvc.perform(delete("/produtos/{id}", ID_INEXISTENTE)
                            .header(HttpHeaders.AUTHORIZATION, bearer("user", "user123")))
                    .andExpect(status().isForbidden())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                            startsWith("Bearer error=\"insufficient_scope\"")))
                    .andExpect(content().string(emptyString()));
        }

        @Test
        @DisplayName("Login errado continua no formato ApiError (status, message, path)")
        void loginErradoEmApiError() throws Exception {
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username": "user", "senha": "errada"}
                                    """))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.path").value("/auth/login"));
        }
    }

    // ------------------------------------------------------------------------------------------
    // 4) Rotas publicas: so o que o CorsEndpointsPublicosIntegrationTest ainda nao cobre
    // ------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Rotas publicas")
    class RotasPublicas {

        @Test
        @DisplayName("So o GET /health e publico: POST /health sem token devolve 401")
        void soGetHealthEPublico() throws Exception {
            mockMvc.perform(post("/health"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("GET /enderecos/{cep} (ViaCEP) exige login: 401 sem token")
        void enderecosExigeLogin() throws Exception {
            mockMvc.perform(get("/enderecos/{cep}", "01001000"))
                    .andExpect(status().isUnauthorized());
        }

        // ATENCAO (comportamento documentado no PIC-18): o Spring confere QUALQUER token que chega
        // no header, mesmo em rota publica. Um token vencido no login gera 401 antes do permitAll.
        // Por isso o auth.interceptor.ts do front NAO manda o token no POST /auth/login.
        // Se alguem mudar o interceptor, este teste explica o 401.
        @Test
        @DisplayName("POST /auth/login COM token vencido no header devolve 401 (o front nao manda token no login)")
        void loginComTokenVencidoNoHeader() throws Exception {
            mockMvc.perform(post("/auth/login")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenExpirado("USER"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username": "user", "senha": "user123"}
                                    """))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                            startsWith("Bearer error=\"invalid_token\"")));

            // sem o header, o mesmo login funciona
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username": "user", "senha": "user123"}
                                    """))
                    .andExpect(status().isOk());
        }
    }

    // ------------------------------------------------------------------------------------------
    // 5) Mesma ideia da aula 04 com o jwt() do spring-security-test (sem fazer login)
    // ------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Com jwt() do spring-security-test (aula 04)")
    class ComJwtDoSpringSecurityTest {

        // jwt() coloca um token "de mentira" ja autenticado, com as authorities que pedirmos.
        // Serve para testar SO a regra de autorizacao, sem depender do login.
        @Test
        @DisplayName("jwt() com ROLE_USER: DELETE /produtos/{id} devolve 403")
        void userNaoExclui() throws Exception {
            mockMvc.perform(delete("/produtos/{id}", ID_INEXISTENTE)
                            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("jwt() com ROLE_ADMIN: DELETE /produtos/{id} passa pela seguranca (404 = id nao existe)")
        void adminPassa() throws Exception {
            mockMvc.perform(delete("/produtos/{id}", ID_INEXISTENTE)
                            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("jwt() com ROLE_USER: POST /vendas passa pela seguranca (400 = corpo vazio)")
        void userRegistraVenda() throws Exception {
            mockMvc.perform(post("/vendas")
                            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }
    }
}
