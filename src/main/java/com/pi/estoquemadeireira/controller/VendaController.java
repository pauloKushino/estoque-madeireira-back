package com.pi.estoquemadeireira.controller;

import com.pi.estoquemadeireira.dto.VendaRequestDTO;
import com.pi.estoquemadeireira.dto.VendaResponseDTO;
import com.pi.estoquemadeireira.service.VendaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/vendas")
@Tag(name = "Vendas", description = "Registro e consulta de vendas com baixa de estoque")
public class VendaController {

    private final VendaService vendaService;

    public VendaController(VendaService vendaService) {
        this.vendaService = vendaService;
    }

    @GetMapping
    @Operation(summary = "Lista as vendas em paginas, das mais recentes para as mais antigas",
            description = "Padrao: 10 por pagina, ordenado por dataVenda decrescente. Ex.: ?page=0&size=5")
    public Page<VendaResponseDTO> listar(
            // Desempate pelo id: duas vendas no mesmo instante sempre saem na mesma ordem
            @ParameterObject @PageableDefault(size = 10)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = "dataVenda", direction = Sort.Direction.DESC),
                    @SortDefault(sort = "id", direction = Sort.Direction.DESC)
            }) Pageable pageable) {
        return vendaService.listar(pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca uma venda pelo id")
    @ApiResponse(responseCode = "404", description = "Venda nao encontrada")
    public VendaResponseDTO buscarPorId(@PathVariable Long id) {
        return vendaService.buscarPorId(id);
    }

    @PostMapping
    @Operation(summary = "Registra uma venda, debitando o estoque dos produtos na mesma transacao")
    @ApiResponse(responseCode = "201", description = "Venda criada com sucesso")
    @ApiResponse(responseCode = "400", description = "Dados invalidos")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado")
    @ApiResponse(responseCode = "422", description = "Estoque insuficiente para um ou mais itens")
    public ResponseEntity<VendaResponseDTO> criar(@Valid @RequestBody VendaRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(vendaService.criar(dto));
    }
}
