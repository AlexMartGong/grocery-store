package com.amx.grocerystore.sales.infrastructure;

import com.amx.grocerystore.sales.domain.Sale;
import com.amx.grocerystore.sales.domain.SalePaymentMethod;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SaleRepository extends JpaRepository<Sale, UUID> {

    @Query("SELECT s FROM Sale s WHERE s.storeId = :storeId ORDER BY s.createdAt DESC")
    Page<Sale> findByStoreId(@Param("storeId") UUID storeId, Pageable pageable);

    Optional<Sale> findByIdAndStoreId(UUID id, UUID storeId);

    @Query("""
            SELECT s FROM Sale s
            WHERE s.storeId = :storeId
              AND (:customerId IS NULL OR s.customerId = :customerId)
              AND (:paymentMethod IS NULL OR s.paymentMethod = :paymentMethod)
              AND (:search = '' OR CAST(s.id AS string) LIKE LOWER(CONCAT(:search, '%')))
              AND s.createdAt >= :startDate
              AND s.createdAt <= :endDate
            ORDER BY s.createdAt DESC
            """)
    Page<Sale> findSales(@Param("storeId") UUID storeId,
                         @Param("customerId") UUID customerId,
                         @Param("paymentMethod") SalePaymentMethod paymentMethod,
                         @Param("search") String search,
                         @Param("startDate") OffsetDateTime startDate,
                         @Param("endDate") OffsetDateTime endDate,
                         Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(s.amountPaid), 0) FROM Sale s
            WHERE s.storeId = :storeId
              AND s.paymentMethod IN (com.amx.grocerystore.sales.domain.SalePaymentMethod.CASH,
                                      com.amx.grocerystore.sales.domain.SalePaymentMethod.MIXED)
              AND s.createdAt >= :openedAt
              AND s.status = com.amx.grocerystore.sales.domain.SaleStatus.COMPLETED
            """)
    BigDecimal sumCashInflow(@Param("storeId") UUID storeId, @Param("openedAt") OffsetDateTime openedAt);

    /**
     * COMPLETED-sale totals per local day in {@code [from, to)}. Native because JPQL has no
     * {@code AT TIME ZONE}. The zone literal must match {@code DashboardService.STORE_ZONE} (a bound
     * {@code :zone} used twice would become two different {@code $n} and break the GROUP BY), and the
     * status literal plus the bare {@code created_at} range keep {@code idx_sales_completed} usable.
     */
    @Query(value = """
            SELECT CAST(created_at AT TIME ZONE 'America/Mexico_City' AS date) AS day,
                   COUNT(*)             AS tickets,
                   SUM(amount_paid)     AS collected,
                   SUM(amount_credited) AS credited
            FROM sales
            WHERE store_id = :storeId
              AND status = 'COMPLETED'
              AND created_at >= :from
              AND created_at < :to
            GROUP BY 1
            ORDER BY 1
            """, nativeQuery = true)
    List<DailySalesTotals> findCompletedDailyTotals(@Param("storeId") UUID storeId,
                                                    @Param("from") OffsetDateTime from,
                                                    @Param("to") OffsetDateTime to);
}
