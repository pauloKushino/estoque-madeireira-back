package com.pi.estoquemadeireira.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.sql.SQLIntegrityConstraintViolationException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("Violacao de integridade do banco vira 409 com mensagem generica, e nao 500")
    void violacaoDeIntegridadeDa409() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/produtos/1");
        DataIntegrityViolationException ex = new DataIntegrityViolationException("could not execute statement",
                new SQLIntegrityConstraintViolationException(
                        "Cannot delete or update a parent row: fk_item_venda_produto"));

        ResponseEntity<ApiError> resposta = handler.handleDataIntegrity(ex, request);

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resposta.getBody()).isNotNull();
        assertThat(resposta.getBody().status()).isEqualTo(409);
        assertThat(resposta.getBody().path()).isEqualTo("/produtos/1");
        // A mensagem tecnica do banco (nome da FK) nao vaza para quem chama a API
        assertThat(resposta.getBody().message())
                .isEqualTo("Operacao nao permitida: o registro esta ligado a outros dados do sistema.")
                .doesNotContain("fk_");
    }
}
