package com.pi.estoquemadeireira.repository;

import com.pi.estoquemadeireira.entity.Produto;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ProdutoRepository extends JpaRepository<Produto, Long> {

    // O Spring Data monta o SELECT com LIMIT/OFFSET e ORDER BY a partir do Pageable,
    // e faz um SELECT COUNT a parte para preencher o total de elementos.
    Page<Produto> findByNomeContainingIgnoreCase(String nome, Pageable pageable);

    // SELECT ... FOR UPDATE: segura a linha ate o fim da transacao da venda
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Produto p where p.id = :id")
    Optional<Produto> findByIdForUpdate(Long id);
}
