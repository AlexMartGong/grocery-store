package com.amx.grocerystore.finances.web.dto;

import com.amx.grocerystore.finances.domain.FinancialMovement;
import com.amx.grocerystore.finances.domain.FinancialMovementType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** {@code editable} is false once the movement's cash shift is closed. */
public record FinancialMovementResponse(
        UUID id,
        UUID userId,
        UUID shiftId,
        FinancialMovementType type,
        String concept,
        BigDecimal amount,
        LocalDate movementDate,
        boolean affectsCashShift,
        String notes,
        OffsetDateTime createdAt,
        boolean editable
) {

    public static FinancialMovementResponse from(FinancialMovement m, boolean editable) {
        return new FinancialMovementResponse(
                m.getId(),
                m.getUserId(),
                m.getShiftId(),
                m.getType(),
                m.getConcept(),
                m.getAmount(),
                m.getMovementDate(),
                m.isAffectsCashShift(),
                m.getNotes(),
                m.getCreatedAt(),
                editable);
    }
}
