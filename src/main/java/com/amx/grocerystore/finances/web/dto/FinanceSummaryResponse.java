package com.amx.grocerystore.finances.web.dto;

import com.amx.grocerystore.finances.domain.FinancialMovementType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record FinanceSummaryResponse(
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal salesCollected,
        BigDecimal creditPaymentsCollected,
        BigDecimal totalOperatingIncome,
        BigDecimal totalRestocks,
        BigDecimal totalExpenses,
        BigDecimal totalCapitalInjections,
        BigDecimal operatingBalance,
        BigDecimal netBalance,
        List<ConceptTotal> byConcept
) {

    public record ConceptTotal(
            FinancialMovementType type,
            String concept,
            BigDecimal totalAmount,
            long count
    ) {
    }
}
