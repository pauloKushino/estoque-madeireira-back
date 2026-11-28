package com.pi.estoquemadeireira.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Tag(name = "Health", description = "Verifica se a aplicacao esta no ar")
public class HealthController {

    // Publico (liberado no SecurityConfig): quem monitora a API nao tem token
    @GetMapping("/health")
    @Operation(summary = "Informa se a aplicacao esta disponivel")
    @ApiResponse(responseCode = "200", description = "Aplicacao saudavel")
    public Map<String, String> health() {
        // O Spring transforma o Map em JSON: {"status":"UP"}
        return Map.of("status", "UP");
    }
}
