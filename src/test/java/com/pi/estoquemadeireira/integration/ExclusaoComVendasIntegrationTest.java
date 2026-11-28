package com.pi.estoquemadeireira.integration;

import com.jayway.jsonpath.JsonPath;
import com.pi.estoquemadeireira.entity.Cliente;
import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.entity.UnidadeMedida;
import com.pi.estoquemadeireira.repository.ClienteRepository;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import org.junit.jupiter.api.BeforeEach;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Regra: produto ou cliente que ja tem vendas nao pode ser excluido (protege o historico).
// Antes desta correcao o banco recusava pela chave estrangeira e a API devolvia 500;
// agora a API verifica antes e devolve 409 Conflict com uma mensagem clara.
// Usa login real com admin/admin123, porque so o ADMIN pode excluir (PIC-15).
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExclusaoComVendasIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProdutoRepository produtoRepository;

    @Autowired
    private ClienteRepository clienteRepository;

    private String tokenAdmin;

    @BeforeEach
    void setUp() throws Exception {
        String resposta = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "admin", "senha": "admin123"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        tokenAdmin = "Bearer " + JsonPath.read(resposta, "$.token");
    }

    private Produto salvarProduto(String nome) {
        return produtoRepository.save(new Produto(nome, UnidadeMedida.UNIDADE, new BigDecimal("100"),
                new BigDecimal("10.00"), BigDecimal.ONE));
    }

    private Cliente salvarCliente(String nome) {
        return clienteRepository.save(new Cliente(nome, "529.982.247-25", null,
                null, null, null, null, null, null));
    }

    private void registrarVenda(Cliente cliente, Produto produto) throws Exception {
        mockMvc.perform(post("/vendas")
                        .header(HttpHeaders.AUTHORIZATION, tokenAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clienteId": %d, "itens": [{"produtoId": %d, "quantidade": 1}]}
                                """.formatted(cliente.getId(), produto.getId())))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("DELETE /produtos/{id} de produto que aparece em 2 vendas devolve 409 e nao apaga")
    void excluirProdutoComVendasDa409() throws Exception {
        Cliente cliente = salvarCliente("Cliente Exclusao Produto");
        Produto produto = salvarProduto("Produto Com Vendas");
        registrarVenda(cliente, produto);
        registrarVenda(cliente, produto);

        mockMvc.perform(delete("/produtos/{id}", produto.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokenAdmin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("Produto nao pode ser excluido: ele aparece em 2 venda(s)."))
                .andExpect(jsonPath("$.path").value("/produtos/" + produto.getId()));

        assertThat(produtoRepository.existsById(produto.getId())).isTrue();
    }

    @Test
    @DisplayName("DELETE /produtos/{id} de produto sem vendas devolve 204")
    void excluirProdutoSemVendasDa204() throws Exception {
        Produto produto = salvarProduto("Produto Sem Vendas");

        mockMvc.perform(delete("/produtos/{id}", produto.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokenAdmin))
                .andExpect(status().isNoContent());

        assertThat(produtoRepository.existsById(produto.getId())).isFalse();
    }

    @Test
    @DisplayName("DELETE /clientes/{id} de cliente com venda devolve 409 e nao apaga")
    void excluirClienteComVendasDa409() throws Exception {
        Cliente cliente = salvarCliente("Cliente Com Vendas");
        registrarVenda(cliente, salvarProduto("Produto Venda Cliente"));

        mockMvc.perform(delete("/clientes/{id}", cliente.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokenAdmin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message")
                        .value("Cliente nao pode ser excluido: ele possui venda(s) registrada(s)."));

        assertThat(clienteRepository.existsById(cliente.getId())).isTrue();
    }

    @Test
    @DisplayName("DELETE /clientes/{id} de cliente sem vendas devolve 204")
    void excluirClienteSemVendasDa204() throws Exception {
        Cliente cliente = salvarCliente("Cliente Sem Vendas");

        mockMvc.perform(delete("/clientes/{id}", cliente.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokenAdmin))
                .andExpect(status().isNoContent());

        assertThat(clienteRepository.existsById(cliente.getId())).isFalse();
    }
}
