package com.pi.estoquemadeireira.integration;

import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.entity.UnidadeMedida;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

// PIC-21: coluna "imagem" (migration V6) e pasta de upload vinda de configuracao.
@SpringBootTest
@ActiveProfiles("test")
@Transactional // desfaz o que o teste gravar no banco
class ProdutoImagemIntegrationTest {

    @Autowired
    private ProdutoRepository produtoRepository;

    @Autowired
    private EntityManager entityManager;

    @Value("${app.upload.dir}")
    private String uploadDir;

    @Test
    @DisplayName("Produto sem imagem fica com imagem nula")
    void produtoSemImagem() {
        Produto produto = produtoRepository.save(novoProduto());
        recarregarDoBanco();

        assertNull(produtoRepository.findById(produto.getId()).orElseThrow().getImagem());
    }

    @Test
    @DisplayName("O nome do arquivo da imagem e gravado e lido de volta")
    void gravaNomeDaImagem() {
        Produto produto = novoProduto();
        produto.setImagem("tabua-pinus.jpg");
        produto = produtoRepository.save(produto);
        recarregarDoBanco();

        assertEquals("tabua-pinus.jpg", produtoRepository.findById(produto.getId()).orElseThrow().getImagem());
    }

    @Test
    @DisplayName("A pasta de upload vem da configuracao app.upload.dir (variavel UPLOAD_DIR)")
    void pastaDeUploadConfigurada() {
        assertNotNull(uploadDir);
        assertEquals("./uploads", uploadDir); // padrao quando UPLOAD_DIR nao esta definida
    }

    private Produto novoProduto() {
        return new Produto("Tabua de teste", UnidadeMedida.M3, new BigDecimal("10"),
                new BigDecimal("50.00"), null);
    }

    // Envia o INSERT ao banco e limpa o cache do JPA: a proxima leitura vai de verdade ao banco
    private void recarregarDoBanco() {
        entityManager.flush();
        entityManager.clear();
    }
}
