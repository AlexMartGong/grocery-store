package com.amx.grocerystore.finances.web.dto;

import com.amx.grocerystore.finances.domain.FinancialMovementType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Body of POST and PUT. A null {@code movementDate}/{@code affectsCashShift} means today/true on create
 * and "keep the current value" on update.
 */
public record FinancialMovementRequest(
        @NotNull FinancialMovementType type,
        @NotBlank @Size(max = 120) String concept,
        @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal amount,
        LocalDate movementDate,
        Boolean affectsCashShift,
        String notes
) {
    // Normalized before validation, so a blank made of no-break spaces is a 400 and padding does not count
    // towards the 120 limit. (?U) makes \s cover non-ASCII spaces.
    public FinancialMovementRequest {
        concept = (concept == null) ? null : concept.replaceAll("(?U)\\s+", " ").trim();
    }
}
