package com.pi.estoquemadeireira.exception;

// Regra de negocio: um registro com vendas ligadas nao pode ser excluido,
// para nao apagar o historico. Vira 409 Conflict no GlobalExceptionHandler.
public class ExclusaoNaoPermitidaException extends RuntimeException {

    public ExclusaoNaoPermitidaException(String message) {
        super(message);
    }
}
