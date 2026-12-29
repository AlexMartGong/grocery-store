package com.amx.grocerystore.cash.infrastructure;

import com.amx.grocerystore.cash.domain.CashRegisterShift;
import com.amx.grocerystore.cash.domain.ShiftStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CashRegisterShiftRepository extends JpaRepository<CashRegisterShift, UUID> {

    Optional<CashRegisterShift> findByStoreIdAndStatus(UUID storeId, ShiftStatus status);

    /**
     * The open shift, row-locked until commit: closing it and writing a financial movement against it
     * serialize on this lock. Read-write transactions only (PostgreSQL rejects FOR UPDATE otherwise).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM CashRegisterShift s
            WHERE s.storeId = :storeId AND s.status = com.amx.grocerystore.cash.domain.ShiftStatus.OPEN
            """)
    Optional<CashRegisterShift> findLockedOpenShift(@Param("storeId") UUID storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM CashRegisterShift s WHERE s.id = :id AND s.storeId = :storeId")
    Optional<CashRegisterShift> findLockedByIdAndStoreId(@Param("id") UUID id, @Param("storeId") UUID storeId);

    Page<CashRegisterShift> findByStoreIdOrderByOpenedAtDesc(UUID storeId, Pageable pageable);
}
