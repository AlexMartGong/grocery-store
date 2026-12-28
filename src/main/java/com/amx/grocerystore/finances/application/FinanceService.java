package com.amx.grocerystore.finances.application;

import com.amx.grocerystore.cash.domain.CashRegisterShift;
import com.amx.grocerystore.cash.domain.ShiftStatus;
import com.amx.grocerystore.cash.infrastructure.CashRegisterShiftRepository;
import com.amx.grocerystore.core.security.SecurityUtils;
import com.amx.grocerystore.core.web.dto.PageResponse;
import com.amx.grocerystore.core.web.exception.InvalidResourceStateException;
import com.amx.grocerystore.core.web.exception.NotFoundException;
import com.amx.grocerystore.customers.infrastructure.CustomerPaymentRepository;
import com.amx.grocerystore.dashboard.application.DashboardService;
import com.amx.grocerystore.finances.domain.FinancialMovement;
import com.amx.grocerystore.finances.domain.FinancialMovementType;
import com.amx.grocerystore.finances.infrastructure.FinancialMovementRepository;
import com.amx.grocerystore.finances.web.dto.FinanceSummaryResponse;
import com.amx.grocerystore.finances.web.dto.FinancialMovementRequest;
import com.amx.grocerystore.finances.web.dto.FinancialMovementResponse;
import com.amx.grocerystore.sales.infrastructure.DailySalesTotals;
import com.amx.grocerystore.sales.infrastructure.SaleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Lock order is movement then shift. Every write that touches a shift holds its row lock, the same one
 * {@code CashShiftService.closeShift} takes before summing, so a movement cannot slip past a close.
 */
@Service
@RequiredArgsConstructor
public class FinanceService {

    private static final ZoneId STORE_ZONE = DashboardService.STORE_ZONE;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    // Sentinels instead of ":date IS NULL OR": PostgreSQL cannot type an untyped null bind.
    private static final LocalDate MIN_DATE = LocalDate.of(1, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    private final FinancialMovementRepository movementRepository;
    private final CashRegisterShiftRepository shiftRepository;
    private final SaleRepository saleRepository;
    private final CustomerPaymentRepository customerPaymentRepository;

    @Transactional
    public FinancialMovementResponse create(FinancialMovementRequest request) {
        UUID storeId = SecurityUtils.currentStoreId();
        LocalDate today = LocalDate.now(STORE_ZONE);
        LocalDate date = (request.movementDate() == null) ? today : request.movementDate();
        boolean affectsCashShift = request.affectsCashShift() == null || request.affectsCashShift();
        rejectFutureDate(date, today);

        FinancialMovement movement = FinancialMovement.builder()
                .storeId(storeId)
                .userId(SecurityUtils.currentUserId())
                .shiftId(affectsCashShift ? openShiftIdFor(storeId, date, today) : null)
                .active(true)
                .build();
        apply(movement, request, date, affectsCashShift);

        return FinancialMovementResponse.from(movementRepository.save(movement), true);
    }

    @Transactional
    public FinancialMovementResponse update(UUID id, FinancialMovementRequest request) {
        UUID storeId = SecurityUtils.currentStoreId();
        FinancialMovement movement = loadLocked(id, storeId);
        if (!movement.isActive()) {
            throw NotFoundException.financialMovement(id);
        }
        rejectClosedShift(movement);

        LocalDate today = LocalDate.now(STORE_ZONE);
        LocalDate date = (request.movementDate() == null) ? movement.getMovementDate() : request.movementDate();
        boolean affectsCashShift = (request.affectsCashShift() == null)
                ? movement.isAffectsCashShift()
                : request.affectsCashShift();
        rejectFutureDate(date, today);

        if (!affectsCashShift) {
            movement.setShiftId(null);
        } else if (!movement.isAffectsCashShift() || !date.equals(movement.getMovementDate())) {
            // Unchanged date on an open shift is left alone, so a shift spanning midnight stays editable.
            movement.setShiftId(openShiftIdFor(storeId, date, today));
        }
        apply(movement, request, date, affectsCashShift);

        return FinancialMovementResponse.from(movementRepository.save(movement), true);
    }

    @Transactional
    public void delete(UUID id) {
        FinancialMovement movement = loadLocked(id, SecurityUtils.currentStoreId());
        if (!movement.isActive()) {
            return;
        }
        rejectClosedShift(movement);
        movement.setActive(false);
        movementRepository.save(movement);
    }

    @Transactional(readOnly = true)
    public PageResponse<FinancialMovementResponse> list(LocalDate startDate, LocalDate endDate,
                                                        FinancialMovementType type, String search,
                                                        Pageable pageable) {
        UUID storeId = SecurityUtils.currentStoreId();
        Page<FinancialMovement> page = movementRepository.findMovements(
                storeId,
                (startDate == null) ? MIN_DATE : startDate,
                (endDate == null) ? MAX_DATE : endDate,
                type,
                (search == null) ? "" : search.trim(),
                // The order is fixed by the query; a client ?sort= is dropped.
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));

        UUID openShiftId = shiftRepository.findByStoreIdAndStatus(storeId, ShiftStatus.OPEN)
                .map(CashRegisterShift::getId)
                .orElse(null);
        return PageResponse.from(page.map(m -> FinancialMovementResponse.from(
                m, m.getShiftId() == null || m.getShiftId().equals(openShiftId))));
    }

    @Transactional(readOnly = true)
    public List<String> concepts() {
        return movementRepository.findTopConcepts(SecurityUtils.currentStoreId());
    }

    /** Each missing bound defaults to the first/last day of the current month in the store zone. */
    @Transactional(readOnly = true)
    public FinanceSummaryResponse summary(LocalDate startDate, LocalDate endDate) {
        YearMonth month = YearMonth.now(STORE_ZONE);
        LocalDate start = (startDate == null) ? month.atDay(1) : startDate;
        LocalDate end = (endDate == null) ? month.atEndOfMonth() : endDate;
        if (start.isAfter(end)) {
            throw InvalidResourceStateException.invalidDateRange();
        }
        UUID storeId = SecurityUtils.currentStoreId();
        OffsetDateTime from = start.atStartOfDay(STORE_ZONE).toOffsetDateTime();
        OffsetDateTime to = end.plusDays(1).atStartOfDay(STORE_ZONE).toOffsetDateTime();

        BigDecimal sales = saleRepository.findCompletedDailyTotals(storeId, from, to).stream()
                .map(DailySalesTotals::getCollected)
                .reduce(ZERO, BigDecimal::add);
        BigDecimal payments = customerPaymentRepository.sumPaymentsBetween(storeId, from, to)
                .setScale(2, RoundingMode.HALF_UP);
        List<FinanceSummaryResponse.ConceptTotal> byConcept = movementRepository.sumByConcept(storeId, start, end)
                .stream()
                .map(row -> new FinanceSummaryResponse.ConceptTotal(
                        FinancialMovementType.valueOf(row.getType()), row.getConcept(),
                        row.getTotal(), row.getCount()))
                .toList();

        BigDecimal income = sales.add(payments);
        BigDecimal restocks = totalOf(byConcept, FinancialMovementType.RESTOCK);
        BigDecimal expenses = totalOf(byConcept, FinancialMovementType.EXPENSE);
        BigDecimal injections = totalOf(byConcept, FinancialMovementType.CAPITAL_INJECTION);
        BigDecimal operating = income.subtract(restocks).subtract(expenses);

        return new FinanceSummaryResponse(start, end, sales, payments, income, restocks, expenses, injections,
                operating, operating.add(injections), byConcept);
    }

    private static BigDecimal totalOf(List<FinanceSummaryResponse.ConceptTotal> rows, FinancialMovementType type) {
        return rows.stream()
                .filter(row -> row.type() == type)
                .map(FinanceSummaryResponse.ConceptTotal::totalAmount)
                .reduce(ZERO, BigDecimal::add);
    }

    private static void apply(FinancialMovement movement, FinancialMovementRequest request,
                              LocalDate date, boolean affectsCashShift) {
        movement.setType(request.type());
        movement.setConcept(request.concept());
        movement.setAmount(request.amount().setScale(2, RoundingMode.HALF_UP));
        movement.setMovementDate(date);
        movement.setAffectsCashShift(affectsCashShift);
        movement.setNotes(request.notes());
    }

    private FinancialMovement loadLocked(UUID id, UUID storeId) {
        return movementRepository.findLockedByIdAndStoreId(id, storeId)
                .orElseThrow(() -> NotFoundException.financialMovement(id));
    }

    private void rejectClosedShift(FinancialMovement movement) {
        if (movement.getShiftId() == null) {
            return;
        }
        shiftRepository.findLockedByIdAndStoreId(movement.getShiftId(), movement.getStoreId())
                .filter(shift -> shift.getStatus() == ShiftStatus.CLOSED)
                .ifPresent(shift -> {
                    throw InvalidResourceStateException.shiftAlreadyClosed();
                });
    }

    private static void rejectFutureDate(LocalDate date, LocalDate today) {
        if (date.isAfter(today)) {
            throw InvalidResourceStateException.futureMovementDate();
        }
    }

    /** The open drawer only takes today's money. */
    private UUID openShiftIdFor(UUID storeId, LocalDate date, LocalDate today) {
        if (date.isBefore(today)) {
            throw InvalidResourceStateException.pastDateCannotAffectShift();
        }
        return shiftRepository.findLockedOpenShift(storeId)
                .orElseThrow(NotFoundException::openShift)
                .getId();
    }
}
