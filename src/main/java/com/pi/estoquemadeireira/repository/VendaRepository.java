package com.pi.estoquemadeireira.repository;

import com.pi.estoquemadeireira.entity.Venda;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface VendaRepository extends JpaRepository<Venda, Long> {

    // O Spring monta a consulta pelo nome do metodo.
    // Conta em quantas vendas diferentes o produto aparece (venda -> itens -> produto -> id)
    long countDistinctByItensProdutoId(Long produtoId);

    // Verifica se o cliente tem pelo menos uma venda registrada
    boolean existsByClienteId(Long clienteId);
}
