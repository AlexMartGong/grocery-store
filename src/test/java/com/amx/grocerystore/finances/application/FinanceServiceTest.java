package com.amx.grocerystore.finances.application;

import com.amx.grocerystore.cash.domain.CashRegisterShift;
import com.amx.grocerystore.cash.domain.ShiftStatus;
import com.amx.grocerystore.cash.infrastructure.CashRegisterShiftRepository;
import com.amx.grocerystore.core.security.SecurityUtils;
import com.amx.grocerystore.core.web.exception.InvalidResourceStateException;
import com.amx.grocerystore.core.web.exception.NotFoundException;
import com.amx.grocerystore.customers.infrastructure.CustomerPaymentRepository;
import com.amx.grocerystore.finances.domain.FinancialMovement;
import com.amx.grocerystore.finances.domain.FinancialMovementType;
import com.amx.grocerystore.finances.infrastructure.ConceptTotals;
import com.amx.grocerystore.finances.infrastructure.FinancialMovementRepository;
import com.amx.grocerystore.finances.web.dto.FinanceSummaryResponse;
import com.amx.grocerystore.finances.web.dto.FinancialMovementRequest;
import com.amx.grocerystore.finances.web.dto.FinancialMovementResponse;
import com.amx.grocerystore.sales.infrastructure.DailySalesTotals;
import com.amx.grocerystore.sales.infrastructure.SaleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class FinanceServiceTest {

    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId ZONE = ZoneId.of("America/Mexico_City");

    @Mock
    private FinancialMovementRepository movementRepository;
    @Mock
    private CashRegisterShiftRepository shiftRepository;
    @Mock
    private SaleRepository saleRepository;
    @Mock
    private CustomerPaymentRepository customerPaymentRepository;

    @InjectMocks
    private FinanceService financeService;

    private MockedStatic<SecurityUtils> securityUtils;
    private final LocalDate today = LocalDate.now(ZONE);

    @BeforeEach
    void mockTenant() {
        securityUtils = mockStatic(SecurityUtils.class);
        securityUtils.when(SecurityUtils::currentStoreId).thenReturn(STORE_ID);
        securityUtils.when(SecurityUtils::currentUserId).thenReturn(USER_ID);
    }

    @AfterEach
    void closeStatic() {
        securityUtils.close();
    }

    @Test
    void create_defaultsToTodayAndOpenShift_andNormalizesConcept() {
        CashRegisterShift shift = shift(ShiftStatus.OPEN);
        given(shiftRepository.findLockedOpenShift(STORE_ID)).willReturn(Optional.of(shift));
        returnSaved();

        FinancialMovementResponse response = financeService.create(
                request("  Coca\u00a0\u00a0 Cola   FEMSA ", null, null));

        assertThat(response.concept()).isEqualTo("Coca Cola FEMSA");
        assertThat(response.movementDate()).isEqualTo(today);
        assertThat(response.affectsCashShift()).isTrue();
        assertThat(response.shiftId()).isEqualTo(shift.getId());
        assertThat(response.userId()).isEqualTo(USER_ID);
        assertThat(response.amount()).isEqualByComparingTo("150.00");
        assertThat(response.editable()).isTrue();
    }

    @Test
    void create_pastDateNotAffectingShift_hasNoShift() {
        returnSaved();

        FinancialMovementResponse response = financeService.create(request("Luz", today.minusDays(3), false));

        assertThat(response.shiftId()).isNull();
        verifyNoInteractions(shiftRepository);
    }

    @Test
    void create_rejectsFutureDate() {
        assertCode(() -> financeService.create(request("Luz", today.plusDays(1), false)), "future_movement_date");
        verify(movementRepository, never()).save(any());
    }

    @Test
    void create_rejectsPastDateAffectingShift() {
        assertCode(() -> financeService.create(request("Luz", today.minusDays(1), true)),
                "past_date_cannot_affect_shift");
        verify(movementRepository, never()).save(any());
    }

    @Test
    void create_affectingShiftWithoutOpenShift_is404() {
        given(shiftRepository.findLockedOpenShift(STORE_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> financeService.create(request("Luz", null, true)))
                .isInstanceOfSatisfying(NotFoundException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("open_shift_not_found"));
    }

    @Test
    void update_turningCashFlagOff_clearsShift() {
        CashRegisterShift shift = shift(ShiftStatus.OPEN);
        FinancialMovement movement = existing(shift.getId(), true, today);
        givenLocked(movement);
        given(shiftRepository.findLockedByIdAndStoreId(shift.getId(), STORE_ID)).willReturn(Optional.of(shift));
        returnSaved();

        FinancialMovementResponse response = financeService.update(movement.getId(), request("Luz", null, false));

        assertThat(response.shiftId()).isNull();
        assertThat(response.affectsCashShift()).isFalse();
    }

    @Test
    void update_turningCashFlagOn_linksOpenShift() {
        CashRegisterShift shift = shift(ShiftStatus.OPEN);
        FinancialMovement movement = existing(null, false, today);
        givenLocked(movement);
        given(shiftRepository.findLockedOpenShift(STORE_ID)).willReturn(Optional.of(shift));
        returnSaved();

        assertThat(financeService.update(movement.getId(), request("Luz", null, true)).shiftId())
                .isEqualTo(shift.getId());
    }

    @Test
    void update_turningCashFlagOnForPastDate_isRejected() {
        FinancialMovement movement = existing(null, false, today.minusDays(1));
        givenLocked(movement);

        assertCode(() -> financeService.update(movement.getId(), request("Luz", null, true)),
                "past_date_cannot_affect_shift");
    }

    @Test
    void update_yesterdaysMovementOnStillOpenShift_keepsShiftAndDate() {
        CashRegisterShift shift = shift(ShiftStatus.OPEN);
        FinancialMovement movement = existing(shift.getId(), true, today.minusDays(1));
        givenLocked(movement);
        given(shiftRepository.findLockedByIdAndStoreId(shift.getId(), STORE_ID)).willReturn(Optional.of(shift));
        returnSaved();

        FinancialMovementResponse response = financeService.update(movement.getId(), request("Luz", null, null));

        assertThat(response.shiftId()).isEqualTo(shift.getId());
        assertThat(response.movementDate()).isEqualTo(today.minusDays(1));
        verify(shiftRepository, never()).findLockedOpenShift(any());
    }

    @Test
    void updateAndDelete_onClosedShift_areRejected() {
        CashRegisterShift shift = shift(ShiftStatus.CLOSED);
        FinancialMovement movement = existing(shift.getId(), true, today);
        givenLocked(movement);
        given(shiftRepository.findLockedByIdAndStoreId(shift.getId(), STORE_ID)).willReturn(Optional.of(shift));

        assertCode(() -> financeService.update(movement.getId(), request("Luz", null, false)),
                "shift_already_closed");
        assertCode(() -> financeService.delete(movement.getId()), "shift_already_closed");
        assertThat(movement.isActive()).isTrue();
        verify(movementRepository, never()).save(any());
    }

    @Test
    void delete_softDeletes_thenIsIdempotent_andUpdateIs404() {
        FinancialMovement movement = existing(null, false, today);
        givenLocked(movement);

        financeService.delete(movement.getId());
        financeService.delete(movement.getId());

        assertThat(movement.isActive()).isFalse();
        verify(movementRepository).save(movement);
        assertThatThrownBy(() -> financeService.update(movement.getId(), request("Luz", null, false)))
                .isInstanceOfSatisfying(NotFoundException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("financial_movement_not_found"));
    }

    @Test
    void list_marksClosedShiftRowsNotEditable_andDropsClientSort() {
        CashRegisterShift open = shift(ShiftStatus.OPEN);
        given(movementRepository.findMovements(any(), any(), any(), any(), any(), any())).willReturn(new PageImpl<>(
                List.of(existing(open.getId(), true, today),
                        existing(UUID.randomUUID(), true, today),
                        existing(null, false, today))));
        given(shiftRepository.findByStoreIdAndStatus(STORE_ID, ShiftStatus.OPEN)).willReturn(Optional.of(open));

        assertThat(financeService.list(null, null, null, null, PageRequest.of(0, 20, Sort.by("bogus"))).content())
                .extracting(FinancialMovementResponse::editable)
                .containsExactly(true, false, true);
        verify(movementRepository).findMovements(STORE_ID, LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31),
                null, "", PageRequest.of(0, 20));
    }

    @Test
    void summary_computesBalancesFromConceptRows_overStoreZoneBounds() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 31);
        OffsetDateTime from = start.atStartOfDay(ZONE).toOffsetDateTime();
        OffsetDateTime to = LocalDate.of(2027, 1, 1).atStartOfDay(ZONE).toOffsetDateTime();
        DailySalesTotals firstDay = sales("1000.00");
        DailySalesTotals secondDay = sales("500.00");
        given(saleRepository.findCompletedDailyTotals(STORE_ID, from, to)).willReturn(List.of(firstDay, secondDay));
        given(customerPaymentRepository.sumPaymentsBetween(STORE_ID, from, to)).willReturn(new BigDecimal("200"));
        List<ConceptTotals> rows = List.of(
                row("RESTOCK", "Bimbo", "600.00", 2),
                row("CAPITAL_INJECTION", "Fondo", "300.00", 1),
                row("RESTOCK", "Lala", "100.00", 1),
                row("EXPENSE", "Luz", "50.00", 1));
        given(movementRepository.sumByConcept(STORE_ID, start, end)).willReturn(rows);

        FinanceSummaryResponse summary = financeService.summary(start, end);

        assertThat(summary.salesCollected()).isEqualByComparingTo("1500.00");
        assertThat(summary.creditPaymentsCollected()).isEqualByComparingTo("200.00");
        assertThat(summary.totalOperatingIncome()).isEqualByComparingTo("1700.00");
        assertThat(summary.totalRestocks()).isEqualByComparingTo("700.00");
        assertThat(summary.totalExpenses()).isEqualByComparingTo("50.00");
        assertThat(summary.totalCapitalInjections()).isEqualByComparingTo("300.00");
        assertThat(summary.operatingBalance()).isEqualByComparingTo("950.00");
        assertThat(summary.netBalance()).isEqualByComparingTo("1250.00");
        assertThat(summary.byConcept()).extracting(FinanceSummaryResponse.ConceptTotal::concept)
                .containsExactly("Bimbo", "Fondo", "Lala", "Luz");
    }

    @Test
    void summary_rejectsInvertedRange() {
        assertCode(() -> financeService.summary(today, today.minusDays(1)), "invalid_date_range");
    }

    private void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(InvalidResourceStateException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    private void returnSaved() {
        given(movementRepository.save(any())).willAnswer(inv -> inv.getArgument(0));
    }

    private void givenLocked(FinancialMovement movement) {
        given(movementRepository.findLockedByIdAndStoreId(movement.getId(), STORE_ID))
                .willReturn(Optional.of(movement));
    }

    private static FinancialMovementRequest request(String concept, LocalDate date, Boolean affectsCashShift) {
        return new FinancialMovementRequest(FinancialMovementType.EXPENSE, concept, new BigDecimal("150"),
                date, affectsCashShift, null);
    }

    private static CashRegisterShift shift(ShiftStatus status) {
        return CashRegisterShift.builder().id(UUID.randomUUID()).storeId(STORE_ID).status(status).build();
    }

    private static FinancialMovement existing(UUID shiftId, boolean affectsCashShift, LocalDate date) {
        return FinancialMovement.builder()
                .id(UUID.randomUUID()).storeId(STORE_ID).userId(USER_ID).shiftId(shiftId)
                .type(FinancialMovementType.EXPENSE).concept("Luz").amount(new BigDecimal("10.00"))
                .movementDate(date).affectsCashShift(affectsCashShift).active(true)
                .build();
    }

    private static DailySalesTotals sales(String collected) {
        DailySalesTotals row = org.mockito.Mockito.mock(DailySalesTotals.class);
        given(row.getCollected()).willReturn(new BigDecimal(collected));
        return row;
    }

    private static ConceptTotals row(String type, String concept, String total, long count) {
        return new ConceptTotals() {
            public String getType() {
                return type;
            }

            public String getConcept() {
                return concept;
            }

            public BigDecimal getTotal() {
                return new BigDecimal(total);
            }

            public Long getCount() {
                return count;
            }
        };
    }
}
