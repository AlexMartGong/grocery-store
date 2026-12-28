package com.amx.grocerystore.finances.infrastructure;

import com.amx.grocerystore.finances.domain.FinancialMovement;
import com.amx.grocerystore.finances.domain.FinancialMovementType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FinancialMovementRepository extends JpaRepository<FinancialMovement, UUID> {

    /** Locked so a concurrent edit cannot write back a row another request just soft-deleted. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM FinancialMovement m WHERE m.id = :id AND m.storeId = :storeId")
    Optional<FinancialMovement> findLockedByIdAndStoreId(@Param("id") UUID id, @Param("storeId") UUID storeId);

    @Query("""
            SELECT m FROM FinancialMovement m
            WHERE m.storeId = :storeId
              AND m.active = true
              AND m.movementDate BETWEEN :startDate AND :endDate
              AND (:type IS NULL OR m.type = :type)
              AND (:search = '' OR LOWER(m.concept) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(m.notes) LIKE LOWER(CONCAT('%', :search, '%')))
            ORDER BY m.movementDate DESC, m.createdAt DESC
            """)
    Page<FinancialMovement> findMovements(@Param("storeId") UUID storeId,
                                          @Param("startDate") LocalDate startDate,
                                          @Param("endDate") LocalDate endDate,
                                          @Param("type") FinancialMovementType type,
                                          @Param("search") String search,
                                          Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(m.amount), 0) FROM FinancialMovement m
            WHERE m.shiftId = :shiftId
              AND m.active = true
              AND m.type IN :types
            """)
    BigDecimal sumByShiftAndTypes(@Param("shiftId") UUID shiftId,
                                  @Param("types") Collection<FinancialMovementType> types);

    /** Most used concepts, case-insensitive, labelled with their most frequent spelling. */
    @Query(value = """
            SELECT mode() WITHIN GROUP (ORDER BY concept)
            FROM financial_movements
            WHERE store_id = :storeId
              AND active = true
            GROUP BY LOWER(concept)
            ORDER BY COUNT(*) DESC, LOWER(concept)
            LIMIT 50
            """, nativeQuery = true)
    List<String> findTopConcepts(@Param("storeId") UUID storeId);

    @Query(value = """
            SELECT type                                    AS type,
                   mode() WITHIN GROUP (ORDER BY concept)  AS concept,
                   SUM(amount)                             AS total,
                   COUNT(*)                                AS count
            FROM financial_movements
            WHERE store_id = :storeId
              AND active = true
              AND movement_date BETWEEN :startDate AND :endDate
            GROUP BY type, LOWER(concept)
            ORDER BY total DESC, LOWER(concept)
            """, nativeQuery = true)
    List<ConceptTotals> sumByConcept(@Param("storeId") UUID storeId,
                                     @Param("startDate") LocalDate startDate,
                                     @Param("endDate") LocalDate endDate);
}
