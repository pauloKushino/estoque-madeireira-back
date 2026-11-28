package com.pi.estoquemadeireira.exception;

// Imagem acima do tamanho maximo permitido (vira HTTP 413 no GlobalExceptionHandler)
public class ImagemMuitoGrandeException extends RuntimeException {

    public ImagemMuitoGrandeException(String message) {
        super(message);
    }
}
