package com.pi.estoquemadeireira.integration;

import com.jayway.jsonpath.JsonPath;
import com.pi.estoquemadeireira.entity.Cliente;
import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.entity.UnidadeMedida;
import com.pi.estoquemadeireira.repository.ClienteRepository;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PIC-15: autorizacao por perfil com token REAL (login de verdade em /auth/login,
// com os usuarios da migration V5: admin/admin123 = ADMIN e user/user123 = USER).
// ADMIN cadastra, edita e exclui produtos e clientes; USER consulta e registra vendas.
// Sem token -> 401; com token, mas sem permissao -> 403.
// A matriz completa de rotas x perfil fica no PIC-18.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AutorizacaoPerfilIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProdutoRepository produtoRepository;

    @Autowired
    private ClienteRepository clienteRepository;

    // Faz login e devolve o header "Bearer <token>" pronto para usar
    private String bearer(String username, String senha) throws Exception {
        String resposta = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "senha": "%s"}
                                """.formatted(username, senha)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(resposta, "$.token");
    }

    private Produto salvarProduto(String nome) {
        return produtoRepository.save(new Produto(nome, UnidadeMedida.UNIDADE, new BigDecimal("20"),
                new BigDecimal("10.00"), BigDecimal.ONE));
    }

    @Test
    @DisplayName("GET /produtos sem token devolve 401")
    void consultaSemTokenDa401() throws Exception {
        mockMvc.perform(get("/produtos"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("USER consulta produtos: GET /produtos com token de user devolve 200")
    void userConsultaProdutos() throws Exception {
        mockMvc.perform(get("/produtos").header(HttpHeaders.AUTHORIZATION, bearer("user", "user123")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("USER nao exclui produto: DELETE /produtos/{id} com token de user devolve 403 e nao apaga")
    void userNaoExcluiProduto() throws Exception {
        Produto produto = salvarProduto("Produto Protegido PIC-15");

        mockMvc.perform(delete("/produtos/{id}", produto.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer("user", "user123")))
                .andExpect(status().isForbidden());

        assertThat(produtoRepository.existsById(produto.getId())).isTrue();
    }

    @Test
    @DisplayName("ADMIN exclui produto: DELETE /produtos/{id} com token de admin devolve 204")
    void adminExcluiProduto() throws Exception {
        Produto produto = salvarProduto("Produto Excluido PIC-15");

        mockMvc.perform(delete("/produtos/{id}", produto.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer("admin", "admin123")))
                .andExpect(status().isNoContent());

        assertThat(produtoRepository.existsById(produto.getId())).isFalse();
    }

    @Test
    @DisplayName("USER nao cadastra cliente: POST /clientes com token de user devolve 403 e nao grava")
    void userNaoCadastraCliente() throws Exception {
        long totalAntes = clienteRepository.count();

        mockMvc.perform(post("/clientes")
                        .header(HttpHeaders.AUTHORIZATION, bearer("user", "user123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nome": "Cliente do User", "cpfCnpj": "529.982.247-25"}
                                """))
                .andExpect(status().isForbidden());

        assertThat(clienteRepository.count()).isEqualTo(totalAntes);
    }

    @Test
    @DisplayName("USER registra venda: POST /vendas com token de user devolve 201")
    void userRegistraVenda() throws Exception {
        Cliente cliente = clienteRepository.save(new Cliente("Cliente Venda PIC-15", "529.982.247-25",
                null, null, null, null, null, null, null));
        Produto produto = salvarProduto("Produto Venda PIC-15");

        mockMvc.perform(post("/vendas")
                        .header(HttpHeaders.AUTHORIZATION, bearer("user", "user123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clienteId": %d, "itens": [{"produtoId": %d, "quantidade": 2}]}
                                """.formatted(cliente.getId(), produto.getId())))
                .andExpect(status().isCreated());
    }
}
