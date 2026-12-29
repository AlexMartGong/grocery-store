package com.amx.grocerystore.core.web.exception;

import com.amx.grocerystore.inventory.domain.InventoryReason;
import com.amx.grocerystore.users.domain.UserRole;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
public class InvalidResourceStateException extends RuntimeException {

    private final String code;

    public InvalidResourceStateException(String code, String message) {
        super(message);
        this.code = code;
    }

    public static InvalidResourceStateException storeNotActive(UUID storeId) {
        return new InvalidResourceStateException("store_not_active",
                "Store is not active: " + storeId);
    }

    public static InvalidResourceStateException roleNotAllowedForProvisioning(UserRole role) {
        return new InvalidResourceStateException("role_not_allowed",
                "Role not allowed for store provisioning: " + role);
    }

    public static InvalidResourceStateException reasonNotAllowed(InventoryReason reason) {
        return new InvalidResourceStateException("reason_not_allowed",
                "Inventory reason " + reason + " is managed by the system and cannot be set manually");
    }

    public static InvalidResourceStateException creditLimitExceeded() {
        return new InvalidResourceStateException("credit_limit_exceeded",
                "The sale exceeds the customer's credit limit.");
    }

    public static InvalidResourceStateException invalidMixedPayment() {
        return new InvalidResourceStateException("invalid_mixed_payment",
                "For MIXED payments, amount_paid must be greater than zero and less than the total amount.");
    }

    public static InvalidResourceStateException customerRequiredForCredit() {
        return new InvalidResourceStateException("customer_required",
                "Customer is required for credit sales.");
    }

    public static InvalidResourceStateException shiftAlreadyOpen() {
        return new InvalidResourceStateException("shift_already_open",
                "An open cash register shift already exists for this store.");
    }

    public static InvalidResourceStateException shiftNotOpen() {
        return new InvalidResourceStateException("shift_not_open",
                "No open cash register shift for this store.");
    }

    public static InvalidResourceStateException futureMovementDate() {
        return new InvalidResourceStateException("future_movement_date",
                "The movement date cannot be in the future.");
    }

    public static InvalidResourceStateException pastDateCannotAffectShift() {
        return new InvalidResourceStateException("past_date_cannot_affect_shift",
                "A movement dated before today cannot affect the current cash shift.");
    }

    public static InvalidResourceStateException shiftAlreadyClosed() {
        return new InvalidResourceStateException("shift_already_closed",
                "The cash shift of this movement is already closed.");
    }

    public static InvalidResourceStateException invalidDateRange() {
        return new InvalidResourceStateException("invalid_date_range",
                "startDate must not be after endDate.");
    }

    public static InvalidResourceStateException saleAlreadyCanceled() {
        return new InvalidResourceStateException("sale_already_canceled",
                "Sale is already canceled.");
    }

    public static InvalidResourceStateException stationLimitExceeded(int maxStations) {
        return new InvalidResourceStateException("station_limit_exceeded",
                "The store's subscription plan allows at most " + maxStations + " active station(s).");
    }

    /** Names the product so the PWA can tell the cashier which line to fix. */
    public static InvalidResourceStateException insufficientStock(String productName,
                                                                  BigDecimal available,
                                                                  BigDecimal requested) {
        return new InvalidResourceStateException("insufficient_stock",
                "Insufficient stock for \"" + productName + "\": available " + plain(available)
                        + ", requested " + plain(requested) + ".");
    }

    /** {@code 3.00 → 3}, {@code 1.500 → 1.5}, {@code 100.00 → 100} (never {@code 1E+2}). */
    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
