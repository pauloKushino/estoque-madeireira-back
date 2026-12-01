package com.pi.estoquemadeireira.integration;

import com.jayway.jsonpath.JsonPath;
import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.entity.UnidadeMedida;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Sobe a aplicacao inteira (controller -> service -> repository -> H2 com as migrations do Flyway)
// e exercita os endpoints via HTTP simulado. Cada requisicao roda na propria transacao, como em producao.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
// Os testes daqui focam na regra de negocio: rodam como um ADMIN logado (PIC-15).
// As regras de acesso por perfil (401/403) ficam no AutorizacaoPerfilIntegrationTest.
@WithMockUser(roles = "ADMIN")
class ProdutoIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProdutoRepository produtoRepository;

    private Produto salvarProduto(String nome, String estoque, String preco) {
        return produtoRepository.save(new Produto(nome, UnidadeMedida.M3, new BigDecimal(estoque),
                new BigDecimal(preco), BigDecimal.ONE));
    }

    @Test
    @DisplayName("POST /produtos persiste o produto no banco e retorna 201")
    void criarProduto() throws Exception {
        String json = """
                {"nome": "Caibro de Peroba", "unidadeMedida": "METRO_LINEAR",
                 "quantidadeEstoque": 80.5, "precoUnitario": 22.90, "estoqueMinimo": 10}
                """;

        MvcResult result = mockMvc.perform(post("/produtos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.nome").value("Caibro de Peroba"))
                .andExpect(jsonPath("$.unidadeMedida").value("METRO_LINEAR"))
                .andReturn();

        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        Produto salvo = produtoRepository.findById(id).orElseThrow();
        assertThat(salvo.getNome()).isEqualTo("Caibro de Peroba");
        assertThat(salvo.getQuantidadeEstoque()).isEqualByComparingTo("80.5");
        assertThat(salvo.getPrecoUnitario()).isEqualByComparingTo("22.90");
    }

    @Test
    @DisplayName("POST /produtos com dados invalidos retorna 400 e nao persiste nada")
    void criarProdutoInvalido() throws Exception {
        long totalAntes = produtoRepository.count();
        String json = """
                {"nome": "", "quantidadeEstoque": -1, "precoUnitario": 0}
                """;

        mockMvc.perform(post("/produtos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/produtos"))
                .andExpect(jsonPath("$.message", containsString("nome")))
                .andExpect(jsonPath("$.message", containsString("unidadeMedida")))
                .andExpect(jsonPath("$.message", containsString("quantidadeEstoque")))
                .andExpect(jsonPath("$.message", containsString("precoUnitario")));

        assertThat(produtoRepository.count()).isEqualTo(totalAntes);
    }

    @Test
    @DisplayName("GET /produtos/{id} retorna o produto salvo no banco")
    void buscarPorId() throws Exception {
        Produto produto = salvarProduto("Prancha de Ipe", "12", "1500.00");

        mockMvc.perform(get("/produtos/{id}", produto.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(produto.getId()))
                .andExpect(jsonPath("$.nome").value("Prancha de Ipe"))
                .andExpect(jsonPath("$.precoUnitario").value(1500.00));
    }

    @Test
    @DisplayName("GET /produtos/{id} inexistente retorna 404 no formato ApiError")
    void buscarPorIdInexistente() throws Exception {
        mockMvc.perform(get("/produtos/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Produto nao encontrado: id 999999"))
                .andExpect(jsonPath("$.path").value("/produtos/999999"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("GET /produtos?nome= filtra pelo nome ignorando maiusculas")
    void listarComFiltro() throws Exception {
        salvarProduto("Sarrafo Angelim Filtro", "5", "9.90");
        salvarProduto("Sarrafo Angelim Filtro Largo", "5", "11.90");

        mockMvc.perform(get("/produtos").param("nome", "angelim filtro"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].nome", containsString("Angelim Filtro")))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    @DisplayName("GET /produtos sem filtro inclui os dados de exemplo da migration V4")
    void listarTodos() throws Exception {
        // size=100 (o maximo) para o item de exemplo caber na primeira pagina
        mockMvc.perform(get("/produtos").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.nome == 'Tabua de Pinus 25cm')]").exists());
    }

    @Test
    @DisplayName("GET /produtos sem parametros usa 10 por pagina, pagina 0 e ordem por nome")
    void listarPaginaPadrao() throws Exception {
        mockMvc.perform(get("/produtos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(10))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").isNumber())
                .andExpect(jsonPath("$.page.totalPages").isNumber());
    }

    @Test
    @DisplayName("GET /produtos?page=&size= divide o resultado filtrado em paginas, em ordem de nome")
    void listarPaginado() throws Exception {
        salvarProduto("Paginado Ripa C", "1", "3.00");
        salvarProduto("Paginado Ripa A", "1", "1.00");
        salvarProduto("Paginado Ripa B", "1", "2.00");

        mockMvc.perform(get("/produtos").param("nome", "paginado ripa").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].nome").value("Paginado Ripa A"))
                .andExpect(jsonPath("$.content[1].nome").value("Paginado Ripa B"))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        mockMvc.perform(get("/produtos").param("nome", "paginado ripa").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].nome").value("Paginado Ripa C"));
    }

    @Test
    @DisplayName("GET /produtos?sort=precoUnitario,desc ordena pelo preco do maior para o menor")
    void listarOrdenadoPorPreco() throws Exception {
        salvarProduto("Ordenado Caibro Barato", "1", "5.00");
        salvarProduto("Ordenado Caibro Caro", "1", "50.00");

        mockMvc.perform(get("/produtos").param("nome", "ordenado caibro").param("sort", "precoUnitario,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].nome").value("Ordenado Caibro Caro"))
                .andExpect(jsonPath("$.content[1].nome").value("Ordenado Caibro Barato"));
    }

    @Test
    @DisplayName("GET /produtos?sort=campoQueNaoExiste retorna 400 com mensagem clara")
    void listarComOrdenacaoInvalida() throws Exception {
        mockMvc.perform(get("/produtos").param("sort", "preco,desc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Campo de ordenacao invalido: 'preco'"))
                .andExpect(jsonPath("$.path").value("/produtos"));
    }

    @Test
    @DisplayName("GET /produtos com page alem da ultima devolve content vazio e o total correto (PIC-24)")
    void listarPaginaAlemDaUltima() throws Exception {
        salvarProduto("Alem Ultima Tabua A", "1", "1.00");
        salvarProduto("Alem Ultima Tabua B", "1", "1.00");

        // 2 produtos com size=2 cabem na pagina 0; a pagina 5 nao tem nada
        mockMvc.perform(get("/produtos").param("nome", "alem ultima tabua")
                        .param("page", "5").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.page.number").value(5))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.totalPages").value(1));
    }

    @Test
    @DisplayName("GET /produtos devolve so content + page, sem os campos internos do Spring (PIC-24)")
    void listarFormatoEstavelDoJson() throws Exception {
        // serialization-mode: via-dto. Se alguem trocar a config, o JSON volta a ter
        // pageable, sort, totalElements na raiz etc., e o front quebra
        mockMvc.perform(get("/produtos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page.size").isNumber())
                .andExpect(jsonPath("$.page.number").isNumber())
                .andExpect(jsonPath("$.page.totalElements").isNumber())
                .andExpect(jsonPath("$.page.totalPages").isNumber())
                .andExpect(jsonPath("$.pageable").doesNotExist())
                .andExpect(jsonPath("$.totalElements").doesNotExist())
                .andExpect(jsonPath("$.totalPages").doesNotExist())
                .andExpect(jsonPath("$.last").doesNotExist())
                .andExpect(jsonPath("$.sort").doesNotExist());
    }

    @Test
    @DisplayName("GET /produtos?size=5000 e cortado para o limite de 100")
    void listarRespeitaTamanhoMaximo() throws Exception {
        mockMvc.perform(get("/produtos").param("size", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    @DisplayName("GET /produtos/{id}/estoque retorna a quantidade disponivel")
    void consultarEstoque() throws Exception {
        Produto produto = salvarProduto("Viga de Macaranduba", "42.250", "300.00");

        mockMvc.perform(get("/produtos/{id}/estoque", produto.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.produtoId").value(produto.getId()))
                .andExpect(jsonPath("$.nomeProduto").value("Viga de Macaranduba"))
                .andExpect(jsonPath("$.quantidadeDisponivel").value(42.25))
                .andExpect(jsonPath("$.unidadeMedida").value("M3"));
    }

    @Test
    @DisplayName("PUT /produtos/{id} atualiza o registro no banco")
    void atualizarProduto() throws Exception {
        Produto produto = salvarProduto("Tabua Antiga", "10", "50.00");
        String json = """
                {"nome": "Tabua Reformada", "unidadeMedida": "UNIDADE",
                 "quantidadeEstoque": 15, "precoUnitario": 55.00, "estoqueMinimo": 2}
                """;

        mockMvc.perform(put("/produtos/{id}", produto.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Tabua Reformada"));

        Produto atualizado = produtoRepository.findById(produto.getId()).orElseThrow();
        assertThat(atualizado.getNome()).isEqualTo("Tabua Reformada");
        assertThat(atualizado.getUnidadeMedida()).isEqualTo(UnidadeMedida.UNIDADE);
        assertThat(atualizado.getQuantidadeEstoque()).isEqualByComparingTo("15");
        assertThat(atualizado.getPrecoUnitario()).isEqualByComparingTo("55.00");
    }

    @Test
    @DisplayName("PUT /produtos/{id} inexistente retorna 404")
    void atualizarProdutoInexistente() throws Exception {
        String json = """
                {"nome": "Qualquer", "unidadeMedida": "UNIDADE",
                 "quantidadeEstoque": 1, "precoUnitario": 1.00}
                """;

        mockMvc.perform(put("/produtos/{id}", 999_999)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DELETE /produtos/{id} remove do banco e retorna 204")
    void excluirProduto() throws Exception {
        Produto produto = salvarProduto("Produto Descartavel", "1", "1.00");

        mockMvc.perform(delete("/produtos/{id}", produto.getId()))
                .andExpect(status().isNoContent());

        assertThat(produtoRepository.existsById(produto.getId())).isFalse();
        mockMvc.perform(get("/produtos/{id}", produto.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DELETE /produtos/{id} inexistente retorna 404")
    void excluirProdutoInexistente() throws Exception {
        mockMvc.perform(delete("/produtos/{id}", 999_999))
                .andExpect(status().isNotFound());
    }
}
