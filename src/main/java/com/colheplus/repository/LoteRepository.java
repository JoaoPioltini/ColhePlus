package com.colheplus.repository;

import com.colheplus.model.Lote;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoteRepository extends JpaRepository<Lote, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select lote from Lote lote where lote.id = :id")
    Optional<Lote> findByIdForUpdate(@Param("id") Long id);
}
