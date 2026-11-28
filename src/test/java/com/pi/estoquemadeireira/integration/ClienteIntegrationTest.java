package com.pi.estoquemadeireira.integration;

import com.jayway.jsonpath.JsonPath;
import com.pi.estoquemadeireira.entity.Cliente;
import com.pi.estoquemadeireira.repository.ClienteRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
// Os testes daqui focam na regra de negocio: rodam como um ADMIN logado (PIC-15).
// As regras de acesso por perfil (401/403) ficam no AutorizacaoPerfilIntegrationTest.
@WithMockUser(roles = "ADMIN")
class ClienteIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClienteRepository clienteRepository;

    private Cliente salvarCliente(String nome) {
        return clienteRepository.save(new Cliente(nome, "529.982.247-25", "11999990000",
                "cliente@email.com", "01001-000", "Praca da Se", "Se", "Sao Paulo", "SP"));
    }

    @Test
    @DisplayName("POST /clientes com CNPJ valido persiste no banco e retorna 201")
    void criarCliente() throws Exception {
        String json = """
                {"nome": "Serraria Boa Madeira LTDA", "cpfCnpj": "11.444.777/0001-61",
                 "telefone": "4730301010", "email": "compras@boamadeira.com",
                 "cep": "89010-000", "logradouro": "Rua XV de Novembro", "bairro": "Centro",
                 "cidade": "Blumenau", "uf": "SC"}
                """;

        MvcResult result = mockMvc.perform(post("/clientes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.nome").value("Serraria Boa Madeira LTDA"))
                .andExpect(jsonPath("$.cidade").value("Blumenau"))
                .andReturn();

        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        Cliente salvo = clienteRepository.findById(id).orElseThrow();
        assertThat(salvo.getCpfCnpj()).isEqualTo("11.444.777/0001-61");
        assertThat(salvo.getEmail()).isEqualTo("compras@boamadeira.com");
        assertThat(salvo.getUf()).isEqualTo("SC");
    }

    @Test
    @DisplayName("POST /clientes com CPF, email, CEP e UF invalidos retorna 400 e nao persiste")
    void criarClienteInvalido() throws Exception {
        long totalAntes = clienteRepository.count();
        String json = """
                {"nome": "Cliente Invalido", "cpfCnpj": "123.456.789-00",
                 "email": "nao-e-email", "cep": "123", "uf": "SPX"}
                """;

        mockMvc.perform(post("/clientes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("cpfCnpj")))
                .andExpect(jsonPath("$.message", containsString("email")))
                .andExpect(jsonPath("$.message", containsString("cep")))
                .andExpect(jsonPath("$.message", containsString("uf")));

        assertThat(clienteRepository.count()).isEqualTo(totalAntes);
    }

    @Test
    @DisplayName("GET /clientes/{id} retorna o cliente salvo")
    void buscarPorId() throws Exception {
        Cliente cliente = salvarCliente("Carpintaria Busca Id");

        mockMvc.perform(get("/clientes/{id}", cliente.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cliente.getId()))
                .andExpect(jsonPath("$.nome").value("Carpintaria Busca Id"))
                .andExpect(jsonPath("$.cpfCnpj").value("529.982.247-25"));
    }

    @Test
    @DisplayName("GET /clientes/{id} inexistente retorna 404")
    void buscarPorIdInexistente() throws Exception {
        mockMvc.perform(get("/clientes/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Cliente nao encontrado: id 999999"));
    }

    @Test
    @DisplayName("GET /clientes?nome= filtra pelo nome ignorando maiusculas")
    void listarComFiltro() throws Exception {
        salvarCliente("Moveis Rusticos Filtro");

        mockMvc.perform(get("/clientes").param("nome", "RUSTICOS FILTRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].nome").value("Moveis Rusticos Filtro"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @DisplayName("GET /clientes sem filtro inclui os dados de exemplo da migration V4")
    void listarTodos() throws Exception {
        // size=100 (o maximo) para o cliente de exemplo caber na primeira pagina
        mockMvc.perform(get("/clientes").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.nome == 'Construtora Horizonte LTDA')]").exists());
    }

    @Test
    @DisplayName("GET /clientes?page=&size= divide o resultado filtrado em paginas, em ordem de nome")
    void listarPaginado() throws Exception {
        salvarCliente("Paginado Marcenaria B");
        salvarCliente("Paginado Marcenaria A");
        salvarCliente("Paginado Marcenaria C");

        mockMvc.perform(get("/clientes").param("nome", "paginado marcenaria").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].nome").value("Paginado Marcenaria A"))
                .andExpect(jsonPath("$.content[1].nome").value("Paginado Marcenaria B"))
                .andExpect(jsonPath("$.page.size").value(2))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        mockMvc.perform(get("/clientes").param("nome", "paginado marcenaria")
                        .param("page", "0").param("size", "2").param("sort", "nome,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].nome").value("Paginado Marcenaria C"));
    }

    @Test
    @DisplayName("GET /clientes sem page, size e sort usa 10 por pagina, pagina 0 e ordem por nome (PIC-24)")
    void listarPaginaPadrao() throws Exception {
        salvarCliente("Padrao Serraria Z");
        salvarCliente("Padrao Serraria A");

        // So o filtro: o resto vem do @PageableDefault(size = 10, sort = "nome")
        mockMvc.perform(get("/clientes").param("nome", "padrao serraria"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(10))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].nome").value("Padrao Serraria A"))
                .andExpect(jsonPath("$.content[1].nome").value("Padrao Serraria Z"));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("USER tambem lista clientes com paginacao: GET /clientes?page=&size= devolve 200 (PIC-24)")
    void userListaClientesPaginado() throws Exception {
        salvarCliente("Usuario Comum Lista A");
        salvarCliente("Usuario Comum Lista B");

        mockMvc.perform(get("/clientes").param("nome", "usuario comum lista")
                        .param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].nome").value("Usuario Comum Lista B"))
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    @DisplayName("GET /clientes?sort=campoQueNaoExiste retorna 400 com mensagem clara (PIC-24)")
    void listarComOrdenacaoInvalida() throws Exception {
        mockMvc.perform(get("/clientes").param("sort", "razaoSocial"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Campo de ordenacao invalido: 'razaoSocial'"))
                .andExpect(jsonPath("$.path").value("/clientes"));
    }

    @Test
    @DisplayName("PUT /clientes/{id} atualiza o registro no banco")
    void atualizarCliente() throws Exception {
        Cliente cliente = salvarCliente("Nome Antigo");
        String json = """
                {"nome": "Nome Novo", "cpfCnpj": "529.982.247-25", "telefone": "4133224455",
                 "email": "novo@email.com", "cep": "80010000", "logradouro": "Rua Nova",
                 "bairro": "Centro", "cidade": "Curitiba", "uf": "PR"}
                """;

        mockMvc.perform(put("/clientes/{id}", cliente.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Nome Novo"));

        Cliente atualizado = clienteRepository.findById(cliente.getId()).orElseThrow();
        assertThat(atualizado.getNome()).isEqualTo("Nome Novo");
        assertThat(atualizado.getEmail()).isEqualTo("novo@email.com");
        assertThat(atualizado.getCidade()).isEqualTo("Curitiba");
    }

    @Test
    @DisplayName("PUT /clientes/{id} inexistente retorna 404")
    void atualizarClienteInexistente() throws Exception {
        mockMvc.perform(put("/clientes/{id}", 999_999)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\": \"Qualquer\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DELETE /clientes/{id} remove do banco e retorna 204")
    void excluirCliente() throws Exception {
        Cliente cliente = salvarCliente("Cliente Descartavel");

        mockMvc.perform(delete("/clientes/{id}", cliente.getId()))
                .andExpect(status().isNoContent());

        assertThat(clienteRepository.existsById(cliente.getId())).isFalse();
    }

    @Test
    @DisplayName("DELETE /clientes/{id} inexistente retorna 404")
    void excluirClienteInexistente() throws Exception {
        mockMvc.perform(delete("/clientes/{id}", 999_999))
                .andExpect(status().isNotFound());
    }
}
