package com.amx.grocerystore.dashboard.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SalesMonthlyResponse(
        int year,
        int month,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal totalCollected,
        BigDecimal totalOnCredit,
        long totalTickets
) {
}
