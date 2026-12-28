package com.amx.grocerystore.finances.infrastructure;

import java.math.BigDecimal;

/** One row per {@code (type, LOWER(concept))} of {@link FinancialMovementRepository#sumByConcept}. */
public interface ConceptTotals {

    String getType();

    String getConcept();

    BigDecimal getTotal();

    Long getCount();
}
