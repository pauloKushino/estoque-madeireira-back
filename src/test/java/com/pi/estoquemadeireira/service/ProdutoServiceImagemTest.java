package com.pi.estoquemadeireira.service;

import com.pi.estoquemadeireira.dto.ImagemProdutoDTO;
import com.pi.estoquemadeireira.dto.ProdutoResponseDTO;
import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.entity.UnidadeMedida;
import com.pi.estoquemadeireira.exception.ImagemMuitoGrandeException;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import com.pi.estoquemadeireira.repository.VendaRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Testes UNITARIOS da regra de imagem do ProdutoService (PIC-32).
// Os 3 @Mock sao "dublês": objetos falsos que fingem ser o repositorio e a pasta de imagens.
// Assim testamos so a REGRA (formato, tamanho, trocar imagem), sem banco e sem disco.
@ExtendWith(MockitoExtension.class)
class ProdutoServiceImagemTest {

    private static final int DOIS_MB = 2 * 1024 * 1024;

    // Primeiros bytes reais de um PNG e de um JPEG (e o que o service confere para aceitar)
    private static final byte[] CABECALHO_PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] CABECALHO_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    @Mock
    private ProdutoRepository produtoRepository;

    @Mock
    private VendaRepository vendaRepository;

    @Mock
    private ImagemStorageService imagemStorage;

    @InjectMocks
    private ProdutoService produtoService;

    private static Produto produto(Long id, String imagem) {
        Produto p = new Produto("Tabua", UnidadeMedida.M3, new BigDecimal("10"),
                new BigDecimal("50.00"), null);
        ReflectionTestUtils.setField(p, "id", id);
        p.setImagem(imagem);
        return p;
    }

    // Cria um arquivo falso que comeca com o cabecalho e tem o tamanho total pedido
    private static byte[] comCabecalho(byte[] cabecalho, int tamanhoTotal) {
        byte[] bytes = new byte[tamanhoTotal];
        System.arraycopy(cabecalho, 0, bytes, 0, cabecalho.length);
        return bytes;
    }

    private static MockMultipartFile arquivo(byte[] conteudo) {
        return new MockMultipartFile("arquivo", "foto", "image/png", conteudo);
    }

    // ---------- salvarImagem: formatos validos ----------

    @Test
    @DisplayName("salvarImagem aceita PNG: grava com extensao png e guarda o nome no produto")
    void salvaPng() {
        byte[] png = comCabecalho(CABECALHO_PNG, 100);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        when(imagemStorage.salvar(png, "png")).thenReturn("abc.png");
        when(produtoRepository.save(any(Produto.class))).thenAnswer(inv -> inv.getArgument(0));

        ProdutoResponseDTO resposta = produtoService.salvarImagem(1L, arquivo(png));

        assertThat(resposta.imagem()).isEqualTo("abc.png");
        verify(imagemStorage).salvar(png, "png");
    }

    @Test
    @DisplayName("salvarImagem aceita JPEG: grava com extensao jpg")
    void salvaJpeg() {
        byte[] jpeg = comCabecalho(CABECALHO_JPEG, 100);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        when(imagemStorage.salvar(jpeg, "jpg")).thenReturn("abc.jpg");
        when(produtoRepository.save(any(Produto.class))).thenAnswer(inv -> inv.getArgument(0));

        ProdutoResponseDTO resposta = produtoService.salvarImagem(1L, arquivo(jpeg));

        assertThat(resposta.imagem()).isEqualTo("abc.jpg");
    }

    // ---------- salvarImagem: formatos invalidos ----------

    @Test
    @DisplayName("salvarImagem recusa texto disfarcado de imagem e nao grava nada")
    void recusaTexto() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        MockMultipartFile falso = arquivo("isto nao e uma imagem".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> produtoService.salvarImagem(1L, falso))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JPG ou PNG");

        verify(imagemStorage, never()).salvar(any(), anyString());
        verify(produtoRepository, never()).save(any());
    }

    @Test
    @DisplayName("salvarImagem recusa GIF (formato de imagem real, mas nao permitido)")
    void recusaGif() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        MockMultipartFile gif = arquivo("GIF89a-conteudo".getBytes(StandardCharsets.US_ASCII));

        assertThatThrownBy(() -> produtoService.salvarImagem(1L, gif))
                .isInstanceOf(IllegalArgumentException.class);

        verify(imagemStorage, never()).salvar(any(), anyString());
    }

    @Test
    @DisplayName("salvarImagem recusa arquivo menor que o cabecalho de PNG")
    void recusaArquivoCurtoDemais() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        MockMultipartFile curto = arquivo(new byte[]{(byte) 0x89, 'P'}); // comeca como PNG mas acaba cedo

        assertThatThrownBy(() -> produtoService.salvarImagem(1L, curto))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("salvarImagem recusa arquivo vazio")
    void recusaArquivoVazio() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));

        assertThatThrownBy(() -> produtoService.salvarImagem(1L, arquivo(new byte[0])))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Envie um arquivo");

        verify(imagemStorage, never()).salvar(any(), anyString());
    }

    // ---------- salvarImagem: tamanho ----------

    @Test
    @DisplayName("salvarImagem aceita imagem de exatamente 2 MB")
    void aceitaExatamenteDoisMb() {
        byte[] png = comCabecalho(CABECALHO_PNG, DOIS_MB);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        when(imagemStorage.salvar(png, "png")).thenReturn("limite.png");
        when(produtoRepository.save(any(Produto.class))).thenAnswer(inv -> inv.getArgument(0));

        ProdutoResponseDTO resposta = produtoService.salvarImagem(1L, arquivo(png));

        assertThat(resposta.imagem()).isEqualTo("limite.png");
    }

    @Test
    @DisplayName("salvarImagem recusa imagem de 2 MB + 1 byte (ImagemMuitoGrandeException) e nao grava")
    void recusaMaiorQueDoisMb() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        MockMultipartFile grande = arquivo(comCabecalho(CABECALHO_PNG, DOIS_MB + 1));

        assertThatThrownBy(() -> produtoService.salvarImagem(1L, grande))
                .isInstanceOf(ImagemMuitoGrandeException.class)
                .hasMessageContaining("2 MB");

        verify(imagemStorage, never()).salvar(any(), anyString());
        verify(produtoRepository, never()).save(any());
    }

    // ---------- salvarImagem: produto e troca de imagem ----------

    @Test
    @DisplayName("salvarImagem em produto inexistente lanca EntityNotFoundException")
    void produtoInexistente() {
        when(produtoRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> produtoService.salvarImagem(9L, arquivo(comCabecalho(CABECALHO_PNG, 50))))
                .isInstanceOf(EntityNotFoundException.class);

        verify(imagemStorage, never()).salvar(any(), anyString());
    }

    @Test
    @DisplayName("trocar a imagem apaga o arquivo antigo")
    void trocaApagaAntiga() {
        byte[] png = comCabecalho(CABECALHO_PNG, 50);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, "velha.png")));
        when(imagemStorage.salvar(png, "png")).thenReturn("nova.png");
        when(produtoRepository.save(any(Produto.class))).thenAnswer(inv -> inv.getArgument(0));

        produtoService.salvarImagem(1L, arquivo(png));

        verify(imagemStorage).apagar("velha.png");
    }

    @Test
    @DisplayName("primeira imagem do produto nao tenta apagar nada")
    void primeiraImagemNaoApaga() {
        byte[] png = comCabecalho(CABECALHO_PNG, 50);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));
        when(imagemStorage.salvar(png, "png")).thenReturn("nova.png");
        when(produtoRepository.save(any(Produto.class))).thenAnswer(inv -> inv.getArgument(0));

        produtoService.salvarImagem(1L, arquivo(png));

        verify(imagemStorage, never()).apagar(anyString());
    }

    // ---------- buscarImagem: recuperacao ----------

    @Test
    @DisplayName("buscarImagem devolve os bytes e image/png para arquivo .png")
    void buscaPng() {
        byte[] bytes = comCabecalho(CABECALHO_PNG, 20);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, "abc.png")));
        when(imagemStorage.ler("abc.png")).thenReturn(Optional.of(bytes));

        ImagemProdutoDTO imagem = produtoService.buscarImagem(1L);

        assertThat(imagem.contentType()).isEqualTo("image/png");
        assertThat(imagem.conteudo()).isEqualTo(bytes);
    }

    @Test
    @DisplayName("buscarImagem devolve image/jpeg para arquivo .jpg")
    void buscaJpeg() {
        byte[] bytes = comCabecalho(CABECALHO_JPEG, 20);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, "abc.jpg")));
        when(imagemStorage.ler("abc.jpg")).thenReturn(Optional.of(bytes));

        ImagemProdutoDTO imagem = produtoService.buscarImagem(1L);

        assertThat(imagem.contentType()).isEqualTo("image/jpeg");
        assertThat(imagem.conteudo()).isEqualTo(bytes);
    }

    @Test
    @DisplayName("buscarImagem de produto sem imagem lanca EntityNotFoundException")
    void buscaProdutoSemImagem() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, null)));

        assertThatThrownBy(() -> produtoService.buscarImagem(1L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("sem imagem");

        verify(imagemStorage, never()).ler(anyString());
    }

    @Test
    @DisplayName("buscarImagem lanca EntityNotFoundException se o arquivo sumiu da pasta")
    void buscaArquivoSumiu() {
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(produto(1L, "sumiu.png")));
        when(imagemStorage.ler("sumiu.png")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> produtoService.buscarImagem(1L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("Arquivo da imagem nao encontrado");
    }

    @Test
    @DisplayName("buscarImagem de produto inexistente lanca EntityNotFoundException")
    void buscaProdutoInexistente() {
        when(produtoRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> produtoService.buscarImagem(9L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("Produto nao encontrado");
    }
}
