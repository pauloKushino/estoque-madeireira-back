package com.pi.estoquemadeireira.controller;

import com.pi.estoquemadeireira.dto.EstoqueResponseDTO;
import com.pi.estoquemadeireira.dto.ImagemProdutoDTO;
import com.pi.estoquemadeireira.dto.ProdutoRequestDTO;
import com.pi.estoquemadeireira.dto.ProdutoResponseDTO;
import com.pi.estoquemadeireira.service.ProdutoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/produtos")
@Tag(name = "Produtos", description = "Cadastro e consulta de produtos da madeireira")
public class ProdutoController {

    private final ProdutoService produtoService;

    public ProdutoController(ProdutoService produtoService) {
        this.produtoService = produtoService;
    }

    @GetMapping
    @Operation(summary = "Lista os produtos em paginas, com filtro opcional por nome",
            description = "Padrao: 10 por pagina, ordenado por nome. Ex.: ?page=0&size=5&sort=precoUnitario,desc")
    public Page<ProdutoResponseDTO> listar(
            @RequestParam(required = false) String nome,
            @ParameterObject @PageableDefault(size = 10, sort = "nome") Pageable pageable) {
        return produtoService.listar(nome, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca um produto pelo id")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado")
    public ProdutoResponseDTO buscarPorId(@PathVariable Long id) {
        return produtoService.buscarPorId(id);
    }

    @GetMapping("/{id}/estoque")
    @Operation(summary = "Consulta a quantidade disponivel em estoque de um produto")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado")
    public EstoqueResponseDTO consultarEstoque(@PathVariable Long id) {
        return produtoService.consultarEstoque(id);
    }

    @PostMapping
    @Operation(summary = "Cadastra um novo produto")
    @ApiResponse(responseCode = "201", description = "Produto criado")
    @ApiResponse(responseCode = "400", description = "Dados invalidos")
    public ResponseEntity<ProdutoResponseDTO> criar(@Valid @RequestBody ProdutoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(produtoService.criar(dto));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualiza um produto existente")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado")
    public ProdutoResponseDTO atualizar(@PathVariable Long id, @Valid @RequestBody ProdutoRequestDTO dto) {
        return produtoService.atualizar(id, dto);
    }

    // Aceita multipart/form-data: o arquivo vai no campo "arquivo" (o nome do campo e escolha nossa;
    // o front precisa usar o mesmo: formData.append('arquivo', file))
    @PostMapping("/{id}/imagem")
    @Operation(summary = "Envia (ou troca) a imagem do produto",
            description = "Multipart com o campo 'arquivo'. Aceita JPG e PNG de ate 2 MB. So ADMIN.")
    @ApiResponse(responseCode = "200", description = "Imagem salva; devolve o produto atualizado")
    @ApiResponse(responseCode = "400", description = "Arquivo ausente ou formato diferente de JPG/PNG")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado")
    @ApiResponse(responseCode = "413", description = "Arquivo maior que 2 MB")
    public ProdutoResponseDTO enviarImagem(@PathVariable Long id,
                                           @RequestParam("arquivo") MultipartFile arquivo) {
        return produtoService.salvarImagem(id, arquivo);
    }

    @GetMapping("/{id}/imagem")
    @Operation(summary = "Baixa a imagem do produto",
            description = "Devolve o arquivo (image/png ou image/jpeg). Exige token, como as demais consultas.")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado ou sem imagem")
    public ResponseEntity<byte[]> buscarImagem(@PathVariable Long id) {
        ImagemProdutoDTO imagem = produtoService.buscarImagem(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(imagem.contentType()))
                .body(imagem.conteudo());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Exclui um produto")
    @ApiResponse(responseCode = "204", description = "Produto excluido")
    @ApiResponse(responseCode = "404", description = "Produto nao encontrado")
    public ResponseEntity<Void> excluir(@PathVariable Long id) {
        produtoService.excluir(id);
        return ResponseEntity.noContent().build();
    }
}
