package com.pi.estoquemadeireira.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;

// Cuida so da PASTA de imagens (app.upload.dir / variavel UPLOAD_DIR): grava, le e apaga arquivos.
// As regras (formato, tamanho, qual produto) ficam no ProdutoService.
@Service
public class ImagemStorageService {

    private static final Logger log = LoggerFactory.getLogger(ImagemStorageService.class);

    private final Path pasta;

    public ImagemStorageService(@Value("${app.upload.dir}") String diretorio) {
        // Caminho absoluto e limpo (sem "./" ou ".."), para comparar com seguranca depois
        this.pasta = Paths.get(diretorio).toAbsolutePath().normalize();
    }

    // Grava os bytes com um nome GERADO POR NOS e devolve esse nome (e ele que vai para o banco).
    // Nunca usamos o nome que o cliente enviou: ele poderia conter "../" e gravar fora da pasta.
    public String salvar(byte[] conteudo, String extensao) {
        String nome = UUID.randomUUID() + "." + extensao;
        try {
            Files.createDirectories(pasta); // cria a pasta se ainda nao existir
            Files.write(pasta.resolve(nome), conteudo);
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel gravar a imagem em " + pasta, e);
        }
        return nome;
    }

    // Devolve os bytes do arquivo, ou vazio se ele nao estiver na pasta
    public Optional<byte[]> ler(String nome) {
        Path arquivo = caminhoSeguro(nome);
        try {
            if (!Files.isRegularFile(arquivo)) {
                return Optional.empty();
            }
            return Optional.of(Files.readAllBytes(arquivo));
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel ler a imagem " + nome, e);
        }
    }

    // Apaga o arquivo (usado ao trocar a imagem). Falhar aqui nao deve derrubar a requisicao:
    // so registramos o aviso, pois o banco ja aponta para o arquivo novo.
    public void apagar(String nome) {
        try {
            Files.deleteIfExists(caminhoSeguro(nome));
        } catch (IOException e) {
            log.warn("Nao foi possivel apagar a imagem antiga {}: {}", nome, e.getMessage());
        }
    }

    // Garante que o nome resolve para DENTRO da pasta de uploads (defesa extra contra path traversal)
    private Path caminhoSeguro(String nome) {
        Path arquivo = pasta.resolve(nome).normalize();
        if (!arquivo.startsWith(pasta)) {
            throw new IllegalArgumentException("Nome de arquivo invalido");
        }
        return arquivo;
    }
}
