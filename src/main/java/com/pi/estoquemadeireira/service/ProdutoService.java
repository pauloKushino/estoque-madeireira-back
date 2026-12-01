package com.pi.estoquemadeireira.service;

import com.pi.estoquemadeireira.dto.EstoqueResponseDTO;
import com.pi.estoquemadeireira.dto.ImagemProdutoDTO;
import com.pi.estoquemadeireira.dto.ProdutoMapper;
import com.pi.estoquemadeireira.dto.ProdutoRequestDTO;
import com.pi.estoquemadeireira.dto.ProdutoResponseDTO;
import com.pi.estoquemadeireira.entity.Produto;
import com.pi.estoquemadeireira.exception.ExclusaoNaoPermitidaException;
import com.pi.estoquemadeireira.exception.ImagemMuitoGrandeException;
import com.pi.estoquemadeireira.repository.ProdutoRepository;
import com.pi.estoquemadeireira.repository.VendaRepository;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

@Service
public class ProdutoService {

    private static final Logger log = LoggerFactory.getLogger(ProdutoService.class);

    // 2 MB (o limite do proprio Spring, em application.yml, barra antes mesmo de chegar aqui)
    static final long TAMANHO_MAXIMO_IMAGEM = 2L * 1024 * 1024;

    // "Assinaturas": os primeiros bytes de todo arquivo PNG / JPEG. Conferimos isso em vez de
    // confiar no nome ou no Content-Type enviados pelo cliente, que qualquer um pode falsificar.
    private static final byte[] ASSINATURA_PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] ASSINATURA_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    private final ProdutoRepository produtoRepository;
    private final VendaRepository vendaRepository;
    private final ImagemStorageService imagemStorage;

    public ProdutoService(ProdutoRepository produtoRepository, VendaRepository vendaRepository,
                          ImagemStorageService imagemStorage) {
        this.produtoRepository = produtoRepository;
        this.vendaRepository = vendaRepository;
        this.imagemStorage = imagemStorage;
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

    @Transactional
    public ProdutoResponseDTO salvarImagem(Long id, MultipartFile arquivo) {
        Produto produto = buscarEntidade(id);

        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Envie um arquivo de imagem no campo 'arquivo'");
        }
        if (arquivo.getSize() > TAMANHO_MAXIMO_IMAGEM) {
            throw new ImagemMuitoGrandeException("A imagem deve ter no maximo 2 MB");
        }

        byte[] conteudo;
        try {
            conteudo = arquivo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel ler o arquivo enviado", e);
        }

        String extensao = descobrirExtensao(conteudo);

        String nomeAntigo = produto.getImagem();
        produto.setImagem(imagemStorage.salvar(conteudo, extensao)); // 1) grava o arquivo  2) guarda o nome
        Produto salvo = produtoRepository.save(produto);
        if (nomeAntigo != null) {
            imagemStorage.apagar(nomeAntigo); // trocar a imagem nao deixa arquivo velho sobrando na pasta
        }
        log.info("Imagem do produto {} salva: {}", id, salvo.getImagem());
        return ProdutoMapper.toResponse(salvo);
    }

    @Transactional(readOnly = true)
    public ImagemProdutoDTO buscarImagem(Long id) {
        Produto produto = buscarEntidade(id);
        if (produto.getImagem() == null) {
            throw new EntityNotFoundException("Produto sem imagem: id " + id);
        }
        byte[] conteudo = imagemStorage.ler(produto.getImagem())
                .orElseThrow(() -> new EntityNotFoundException("Arquivo da imagem nao encontrado: id " + id));
        String tipo = produto.getImagem().endsWith(".png") ? "image/png" : "image/jpeg";
        return new ImagemProdutoDTO(conteudo, tipo);
    }

    // Olha os primeiros bytes do arquivo para saber se e PNG ou JPEG; qualquer outra coisa e recusada
    private static String descobrirExtensao(byte[] conteudo) {
        if (comecaCom(conteudo, ASSINATURA_PNG)) {
            return "png";
        }
        if (comecaCom(conteudo, ASSINATURA_JPEG)) {
            return "jpg";
        }
        throw new IllegalArgumentException("Formato de imagem invalido: envie um arquivo JPG ou PNG");
    }

    private static boolean comecaCom(byte[] conteudo, byte[] assinatura) {
        return conteudo.length >= assinatura.length
                && Arrays.equals(Arrays.copyOf(conteudo, assinatura.length), assinatura);
    }

    private Produto buscarEntidade(Long id) {
        return produtoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Produto nao encontrado: id " + id));
    }
}
