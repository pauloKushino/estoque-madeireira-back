package com.pi.estoquemadeireira.integration;

import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.entity.UnidadeMedida;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PIC-22: POST e GET /produtos/{id}/imagem (formato, tamanho, disco e banco).
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(roles = "ADMIN")
class ProdutoImagemUploadIntegrationTest {

    // Pasta temporaria so destes testes: os arquivos de teste nao vao para o ./uploads de verdade
    private static final Path PASTA_UPLOAD = criarPastaTemporaria();

    // Cabecalhos reais: todo PNG comeca com estes 8 bytes e todo JPEG com estes 3
    private static final byte[] CABECALHO_PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] CABECALHO_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    @DynamicPropertySource
    static void configurarPasta(DynamicPropertyRegistry registry) {
        registry.add("app.upload.dir", () -> PASTA_UPLOAD.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProdutoRepository produtoRepository;

    private static Path criarPastaTemporaria() {
        try {
            return Files.createTempDirectory("estoque-madeireira-uploads-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Produto salvarProduto() {
        return produtoRepository.save(new Produto("Tabua de teste", UnidadeMedida.M3,
                new BigDecimal("10"), new BigDecimal("50.00"), null));
    }

    private static byte[] comCabecalho(byte[] cabecalho, int tamanhoTotal) {
        byte[] bytes = new byte[tamanhoTotal];
        System.arraycopy(cabecalho, 0, bytes, 0, cabecalho.length);
        return bytes;
    }

    private static MockMultipartFile arquivo(String nome, String tipo, byte[] conteudo) {
        return new MockMultipartFile("arquivo", nome, tipo, conteudo);
    }

    private long arquivosNaPasta() throws IOException {
        try (Stream<Path> arquivos = Files.list(PASTA_UPLOAD)) {
            return arquivos.count();
        }
    }

    @Test
    @DisplayName("POST envia um PNG: grava no disco, guarda o nome no banco e o GET devolve os mesmos bytes")
    void enviaEBuscaPng() throws Exception {
        Produto produto = salvarProduto();
        byte[] png = comCabecalho(CABECALHO_PNG, 100);

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo("foto.png", "image/png", png)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(produto.getId()))
                .andExpect(jsonPath("$.imagem").value(org.hamcrest.Matchers.endsWith(".png")));

        String nomeNoBanco = produtoRepository.findById(produto.getId()).orElseThrow().getImagem();
        assertThat(nomeNoBanco).endsWith(".png");
        assertThat(Files.readAllBytes(PASTA_UPLOAD.resolve(nomeNoBanco))).isEqualTo(png);

        mockMvc.perform(get("/produtos/{id}/imagem", produto.getId()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(png));
    }

    @Test
    @DisplayName("POST aceita JPEG e o GET devolve image/jpeg")
    void enviaEBuscaJpeg() throws Exception {
        Produto produto = salvarProduto();
        byte[] jpeg = comCabecalho(CABECALHO_JPEG, 100);

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo("foto.jpeg", "image/jpeg", jpeg)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imagem").value(org.hamcrest.Matchers.endsWith(".jpg")));

        mockMvc.perform(get("/produtos/{id}/imagem", produto.getId()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(jpeg));
    }

    @Test
    @DisplayName("Arquivo que nao e JPG/PNG e recusado (400) mesmo com nome .png e Content-Type image/png")
    void formatoInvalido() throws Exception {
        Produto produto = salvarProduto();
        long antes = arquivosNaPasta();

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo("foto.png", "image/png", "isto nao e uma imagem".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("JPG ou PNG")));

        assertThat(produtoRepository.findById(produto.getId()).orElseThrow().getImagem()).isNull();
        assertThat(arquivosNaPasta()).isEqualTo(antes); // nada foi gravado
    }

    // Um mesmo teste roda 2 vezes, uma para cada linha do @CsvSource (PIC-32)
    @ParameterizedTest(name = "{0} e recusado com 400 e nao grava nada")
    @CsvSource({
            "GIF,  foto.gif,  image/gif,        GIF89a-conteudo",
            "PDF,  doc.pdf,   application/pdf,  %PDF-1.4-conteudo"
    })
    @DisplayName("Formatos reais mas nao permitidos (GIF, PDF) retornam 400")
    void outrosFormatosRecusados(String formato, String nome, String tipo, String conteudo) throws Exception {
        Produto produto = salvarProduto();
        long antes = arquivosNaPasta();

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo(nome, tipo, conteudo.getBytes())))
                .andExpect(status().isBadRequest());

        assertThat(produtoRepository.findById(produto.getId()).orElseThrow().getImagem()).isNull();
        assertThat(arquivosNaPasta()).isEqualTo(antes);
    }

    @Test
    @DisplayName("Imagem de exatamente 2 MB e aceita; acima de 2 MB retorna 413 e nao grava nada")
    void limiteDeTamanho() throws Exception {
        Produto produto = salvarProduto();
        int doisMb = 2 * 1024 * 1024;

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo("limite.png", "image/png", comCabecalho(CABECALHO_PNG, doisMb))))
                .andExpect(status().isOk());

        long antes = arquivosNaPasta();
        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo("grande.png", "image/png", comCabecalho(CABECALHO_PNG, doisMb + 1))))
                .andExpect(status().isContentTooLarge());
        assertThat(arquivosNaPasta()).isEqualTo(antes);
    }

    @Test
    @DisplayName("Trocar a imagem apaga o arquivo antigo da pasta")
    void trocaApagaArquivoAntigo() throws Exception {
        Produto produto = salvarProduto();

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                .file(arquivo("a.png", "image/png", comCabecalho(CABECALHO_PNG, 50)))).andExpect(status().isOk());
        String primeiro = produtoRepository.findById(produto.getId()).orElseThrow().getImagem();

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                .file(arquivo("b.jpg", "image/jpeg", comCabecalho(CABECALHO_JPEG, 50)))).andExpect(status().isOk());
        String segundo = produtoRepository.findById(produto.getId()).orElseThrow().getImagem();

        assertThat(segundo).isNotEqualTo(primeiro);
        assertThat(PASTA_UPLOAD.resolve(primeiro)).doesNotExist();
        assertThat(PASTA_UPLOAD.resolve(segundo)).exists();
    }

    @Test
    @DisplayName("POST sem o campo 'arquivo' retorna 400 (e nao 500)")
    void semArquivo() throws Exception {
        Produto produto = salvarProduto();

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST que nao e multipart (JSON) retorna 400 (e nao 500)")
    void naoMultipart() throws Exception {
        Produto produto = salvarProduto();

        mockMvc.perform(post("/produtos/{id}/imagem", produto.getId())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST em produto inexistente retorna 404")
    void produtoInexistente() throws Exception {
        mockMvc.perform(multipart("/produtos/{id}/imagem", 999999)
                        .file(arquivo("foto.png", "image/png", comCabecalho(CABECALHO_PNG, 50))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET de produto sem imagem retorna 404")
    void getSemImagem() throws Exception {
        Produto produto = salvarProduto();

        mockMvc.perform(get("/produtos/{id}/imagem", produto.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET de produto inexistente retorna 404")
    void getProdutoInexistente() throws Exception {
        mockMvc.perform(get("/produtos/{id}/imagem", 999999))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET retorna 404 se o arquivo sumiu da pasta mesmo com o nome no banco")
    void getArquivoSumiu() throws Exception {
        Produto produto = salvarProduto();
        produto.setImagem("nao-existe.png");
        produtoRepository.save(produto);

        mockMvc.perform(get("/produtos/{id}/imagem", produto.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("USER nao pode enviar imagem (403), mas pode ver (GET)")
    void userSoConsulta() throws Exception {
        Produto produto = salvarProduto();

        mockMvc.perform(multipart("/produtos/{id}/imagem", produto.getId())
                        .file(arquivo("foto.png", "image/png", comCabecalho(CABECALHO_PNG, 50))))
                .andExpect(status().isForbidden());

        // sem imagem ainda -> 404 (e nao 403): a rota GET esta liberada para qualquer usuario logado
        mockMvc.perform(get("/produtos/{id}/imagem", produto.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    @org.springframework.security.test.context.support.WithAnonymousUser
    @DisplayName("Sem token as duas rotas retornam 401")
    void semToken() throws Exception {
        mockMvc.perform(multipart("/produtos/{id}/imagem", 1)
                        .file(arquivo("foto.png", "image/png", comCabecalho(CABECALHO_PNG, 50))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/produtos/{id}/imagem", 1))
                .andExpect(status().isUnauthorized());
    }
}
