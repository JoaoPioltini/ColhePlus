package com.colheplus.repository;

import com.colheplus.model.Pedido;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PedidoRepository extends JpaRepository<Pedido, Long> {

    List<Pedido> findByLoteId(Long loteId);

    @Query("select pedido.loteId from Pedido pedido where pedido.id = :id")
    Optional<Long> findLoteIdById(@Param("id") Long id);
}