package com.pi.estoquemadeireira.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PIC-16: CORS configurado no SecurityConfig (origens de CORS_ORIGINS) e rotas publicas.
// O caso da origem liberada (localhost:4200) ja esta no AuthIntegrationTest.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CorsEndpointsPublicosIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Preflight de uma origem fora de CORS_ORIGINS e recusado (403) e sem header de liberacao")
    void origemNaoListadaRecusada() throws Exception {
        mockMvc.perform(options("/produtos")
                        .header(HttpHeaders.ORIGIN, "http://site-desconhecido.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    @DisplayName("Documentacao Swagger (JSON da API) abre sem token")
    void swaggerPublico() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /health abre sem token e devolve {\"status\":\"UP\"}")
    void healthPublico() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}"));
    }

    @Test
    @DisplayName("Rota que nao e publica continua exigindo token (401)")
    void rotaProtegidaSemToken() throws Exception {
        mockMvc.perform(get("/produtos"))
                .andExpect(status().isUnauthorized());
    }
}
