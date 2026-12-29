package com.amx.grocerystore.cash.application;

import com.amx.grocerystore.cash.domain.CashRegisterShift;
import com.amx.grocerystore.cash.domain.ShiftStatus;
import com.amx.grocerystore.cash.domain.events.ShiftClosedEvent;
import com.amx.grocerystore.cash.infrastructure.CashRegisterShiftRepository;
import com.amx.grocerystore.cash.web.dto.CashShiftResponse;
import com.amx.grocerystore.cash.web.dto.CloseShiftRequest;
import com.amx.grocerystore.core.security.SecurityUtils;
import com.amx.grocerystore.core.web.exception.NotFoundException;
import com.amx.grocerystore.customers.infrastructure.CustomerPaymentRepository;
import com.amx.grocerystore.finances.domain.FinancialMovementType;
import com.amx.grocerystore.finances.infrastructure.FinancialMovementRepository;
import com.amx.grocerystore.sales.infrastructure.SaleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class CashShiftServiceTest {

    private static final UUID STORE_ID = UUID.randomUUID();

    @Mock
    private CashRegisterShiftRepository shiftRepository;
    @Mock
    private SaleRepository saleRepository;
    @Mock
    private CustomerPaymentRepository customerPaymentRepository;
    @Mock
    private FinancialMovementRepository financialMovementRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private CashShiftService cashShiftService;

    private MockedStatic<SecurityUtils> securityUtils;

    private final CashRegisterShift shift = CashRegisterShift.builder()
            .id(UUID.randomUUID())
            .storeId(STORE_ID)
            .status(ShiftStatus.OPEN)
            .openedAt(OffsetDateTime.now().minusHours(8))
            .openingBalance(new BigDecimal("500.00"))
            .build();

    @BeforeEach
    void mockStore() {
        securityUtils = mockStatic(SecurityUtils.class);
        securityUtils.when(SecurityUtils::currentStoreId).thenReturn(STORE_ID);
    }

    @AfterEach
    void closeStatic() {
        securityUtils.close();
    }

    @Test
    void close_locksShiftAndAddsInflowsAndSubtractsOutflows() {
        given(shiftRepository.findLockedOpenShift(STORE_ID)).willReturn(Optional.of(shift));
        givenSums();
        given(shiftRepository.save(shift)).willReturn(shift);

        CashShiftResponse response = cashShiftService.closeShift(
                new CloseShiftRequest(new BigDecimal("1000.00"), null));

        // 500 + 800 sales + 100 payments + 300 injected - 450 spent
        assertThat(response.expectedBalance()).isEqualByComparingTo("1250.00");
        assertThat(response.difference()).isEqualByComparingTo("-250.00");
        assertThat(response.cashInflows()).isEqualByComparingTo("300.00");
        assertThat(response.cashOutflows()).isEqualByComparingTo("450.00");
        assertThat(response.status()).isEqualTo(ShiftStatus.CLOSED);
        verify(eventPublisher).publishEvent(new ShiftClosedEvent(STORE_ID, response));
    }

    @Test
    void preview_usesSameFormulaWithoutLockingOrPersisting() {
        given(shiftRepository.findByStoreIdAndStatus(STORE_ID, ShiftStatus.OPEN)).willReturn(Optional.of(shift));
        givenSums();

        CashShiftResponse response = cashShiftService.previewCurrentShift();

        assertThat(response.expectedBalance()).isEqualByComparingTo("1250.00");
        assertThat(response.cashInflows()).isEqualByComparingTo("300.00");
        assertThat(response.cashOutflows()).isEqualByComparingTo("450.00");
        assertThat(shift.getStatus()).isEqualTo(ShiftStatus.OPEN);
    }

    @Test
    void close_withoutOpenShift_is404() {
        given(shiftRepository.findLockedOpenShift(STORE_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> cashShiftService.closeShift(new CloseShiftRequest(BigDecimal.ZERO, null)))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(financialMovementRepository, eventPublisher);
    }

    private void givenSums() {
        given(saleRepository.sumCashInflow(STORE_ID, shift.getOpenedAt())).willReturn(new BigDecimal("800.00"));
        given(customerPaymentRepository.sumPaymentsSince(STORE_ID, shift.getOpenedAt()))
                .willReturn(new BigDecimal("100.00"));
        given(financialMovementRepository.sumByShiftAndTypes(shift.getId(),
                EnumSet.of(FinancialMovementType.CAPITAL_INJECTION))).willReturn(new BigDecimal("300"));
        given(financialMovementRepository.sumByShiftAndTypes(shift.getId(),
                EnumSet.of(FinancialMovementType.RESTOCK, FinancialMovementType.EXPENSE)))
                .willReturn(new BigDecimal("450.00"));
    }
}
