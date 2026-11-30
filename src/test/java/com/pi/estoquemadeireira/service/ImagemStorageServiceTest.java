package com.pi.estoquemadeireira.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Teste UNITARIO: sem Spring e sem banco. Criamos o servico "na mao" (new) e usamos uma pasta
// temporaria de verdade. O @TempDir faz o JUnit criar a pasta antes do teste e apagar depois.
class ImagemStorageServiceTest {

    @TempDir
    Path pasta;

    private ImagemStorageService storage;

    private final byte[] conteudo = {1, 2, 3, 4, 5};

    @BeforeEach
    void criarServico() {
        storage = new ImagemStorageService(pasta.toString());
    }

    @Test
    @DisplayName("salvar grava os bytes na pasta e devolve um nome gerado com a extensao pedida")
    void salvarGravaArquivo() throws IOException {
        String nome = storage.salvar(conteudo, "png");

        assertThat(nome).endsWith(".png");
        assertThat(Files.readAllBytes(pasta.resolve(nome))).isEqualTo(conteudo);
    }

    @Test
    @DisplayName("salvar gera um nome diferente a cada chamada (nao sobrescreve imagens)")
    void salvarGeraNomesUnicos() {
        String primeiro = storage.salvar(conteudo, "jpg");
        String segundo = storage.salvar(conteudo, "jpg");

        assertThat(primeiro).isNotEqualTo(segundo);
    }

    @Test
    @DisplayName("salvar cria a pasta de upload se ela ainda nao existir")
    void salvarCriaPasta() {
        Path pastaNova = pasta.resolve("ainda/nao/existe");
        ImagemStorageService outro = new ImagemStorageService(pastaNova.toString());

        String nome = outro.salvar(conteudo, "png");

        assertThat(pastaNova.resolve(nome)).exists();
    }

    @Test
    @DisplayName("ler devolve os mesmos bytes que foram salvos")
    void lerDevolveBytes() {
        String nome = storage.salvar(conteudo, "png");

        Optional<byte[]> lido = storage.ler(nome);

        assertThat(lido).isPresent();
        assertThat(lido.get()).isEqualTo(conteudo);
    }

    @Test
    @DisplayName("ler arquivo que nao existe devolve vazio (e nao erro)")
    void lerInexistente() {
        assertThat(storage.ler("nao-existe.png")).isEmpty();
    }

    @Test
    @DisplayName("ler recusa nome com '../' que tentaria sair da pasta (path traversal)")
    void lerRecusaPathTraversal() {
        assertThatThrownBy(() -> storage.ler("../fora.png"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("apagar remove o arquivo da pasta")
    void apagarRemoveArquivo() {
        String nome = storage.salvar(conteudo, "png");

        storage.apagar(nome);

        assertThat(pasta.resolve(nome)).doesNotExist();
    }

    @Test
    @DisplayName("apagar arquivo que nao existe nao lanca erro")
    void apagarInexistente() {
        assertThatCode(() -> storage.apagar("nao-existe.png")).doesNotThrowAnyException();
    }
}
