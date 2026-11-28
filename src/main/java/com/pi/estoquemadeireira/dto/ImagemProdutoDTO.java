package com.pi.estoquemadeireira.dto;

// O que o GET /produtos/{id}/imagem devolve: os bytes da imagem e o tipo ("image/png" ou "image/jpeg")
public record ImagemProdutoDTO(byte[] conteudo, String contentType) {
}
