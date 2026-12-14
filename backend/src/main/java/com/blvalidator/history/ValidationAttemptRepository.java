package com.blvalidator.history;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.blvalidator.validation.ErrorReason;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ValidationAttemptRepository extends Repository<ValidationAttempt, UUID> {
    ValidationAttempt save(ValidationAttempt attempt);

    List<ValidationAttempt> findAllByBlIdAndBlClientIdOrderByCreatedAtAsc(UUID blId, UUID clientId);

    Optional<ValidationAttempt> findFirstByBlIdAndBlClientIdOrderByCreatedAtDesc(UUID blId, UUID clientId);

    /**
     * El último intento de cada BL de la empresa, del más reciente al más viejo, de a una página.
     * La base elige el último intento (subconsulta con max) y pagina; Java no recorre todo el historial.
     */
    @Query(value = """
            select a from ValidationAttempt a join fetch a.bl b
            where b.client.id = :clientId
              and a.createdAt = (select max(a2.createdAt) from ValidationAttempt a2 where a2.bl = b)
            order by a.createdAt desc, b.id
            """,
            countQuery = """
            select count(b) from ProcessedBl b
            where b.client.id = :clientId and exists (select 1 from ValidationAttempt a where a.bl = b)
            """)
    Page<ValidationAttempt> findLatestPerBl(@Param("clientId") UUID clientId, Pageable pageable);

    /**
     * BL de todas las empresas cuyo último intento terminó con este motivo y que todavía tienen el PDF.
     * Lo usa la tarea de reintentos, que corre sin sesión y recorre todas las empresas.
     */
    @Query("""
            select new com.blvalidator.history.LatestAttempt(b.id, b.client.id, a.createdAt)
            from ValidationAttempt a join a.bl b
            where a.errorReason = :reason
              and a.createdAt = (select max(a2.createdAt) from ValidationAttempt a2 where a2.bl = b)
              and exists (select 1 from BlDocument d where d.bl = b)
            order by a.createdAt
            """)
    List<LatestAttempt> findLatestWithReason(@Param("reason") ErrorReason reason);

    long countByBlIdAndErrorReason(UUID blId, ErrorReason errorReason);
}
