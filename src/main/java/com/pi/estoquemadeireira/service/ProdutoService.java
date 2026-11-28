package com.pi.estoquemadeireira.service;

import com.pi.estoquemadeireira.dto.EstoqueResponseDTO;
import com.pi.estoquemadeireira.dto.ProdutoMapper;
import com.pi.estoquemadeireira.dto.ProdutoRequestDTO;
import com.pi.estoquemadeireira.dto.ProdutoResponseDTO;
import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.exception.ExclusaoNaoPermitidaException;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import com.pi.estoquemadeireira.repository.VendaRepository;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProdutoService {

    private static final Logger log = LoggerFactory.getLogger(ProdutoService.class);

    private final ProdutoRepository produtoRepository;
    private final VendaRepository vendaRepository;

    public ProdutoService(ProdutoRepository produtoRepository, VendaRepository vendaRepository) {
        this.produtoRepository = produtoRepository;
        this.vendaRepository = vendaRepository;
    }

    @Transactional(readOnly = true)
    public Page<ProdutoResponseDTO> listar(String nome, Pageable pageable) {
        Page<Produto> produtos = (nome == null || nome.isBlank())
                ? produtoRepository.findAll(pageable)
                : produtoRepository.findByNomeContainingIgnoreCase(nome, pageable);
        // map converte cada entidade em DTO mantendo os dados da pagina (total, numero, tamanho)
        return produtos.map(ProdutoMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public ProdutoResponseDTO buscarPorId(Long id) {
        return ProdutoMapper.toResponse(buscarEntidade(id));
    }

    @Transactional(readOnly = true)
    public EstoqueResponseDTO consultarEstoque(Long id) {
        Produto produto = buscarEntidade(id);
        return new EstoqueResponseDTO(
                produto.getId(),
                produto.getNome(),
                produto.getQuantidadeEstoque(),
                produto.getUnidadeMedida()
        );
    }

    @Transactional
    public ProdutoResponseDTO criar(ProdutoRequestDTO dto) {
        Produto salvo = produtoRepository.save(ProdutoMapper.toEntity(dto));
        log.info("Produto criado: id={}, nome='{}'", salvo.getId(), salvo.getNome());
        return ProdutoMapper.toResponse(salvo);
    }

    @Transactional
    public ProdutoResponseDTO atualizar(Long id, ProdutoRequestDTO dto) {
        Produto produto = buscarEntidade(id);
        ProdutoMapper.updateEntity(produto, dto);
        Produto atualizado = produtoRepository.save(produto);
        log.info("Produto atualizado: id={}", atualizado.getId());
        return ProdutoMapper.toResponse(atualizado);
    }

    @Transactional
    public void excluir(Long id) {
        Produto produto = buscarEntidade(id);
        // Regra: produto que ja aparece em vendas nao pode ser excluido (protege o historico)
        long vendas = vendaRepository.countDistinctByItensProdutoId(id);
        if (vendas > 0) {
            throw new ExclusaoNaoPermitidaException(
                    "Produto nao pode ser excluido: ele aparece em " + vendas + " venda(s).");
        }
        produtoRepository.delete(produto);
        log.info("Produto excluido: id={}", id);
    }

    private Produto buscarEntidade(Long id) {
        return produtoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Produto nao encontrado: id " + id));
    }
}
