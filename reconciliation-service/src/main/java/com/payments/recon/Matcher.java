package com.payments.recon;

import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.SettlementItemDto;
import java.math.BigDecimal;
import java.util.*;

/**
 * Line-by-line matching of our settlement batch against the bank's settlement file.
 * Pure function: no I/O, fully unit tested.
 */
public final class Matcher {
    private Matcher() {
    }

    public record Break(ExceptionType type, UUID paymentId, String merchantId, BigDecimal ourAmount,
                        BigDecimal bankAmount, String details) {
    }

    public record Result(int matched, List<Break> breaks) {
    }

    public static Result match(List<SettlementItemDto> ours, List<BankSettlementRecord> bank) {
        List<Break> breaks = new ArrayList<>();

        // Duplicates on our side: same merchant + idempotency key charged more than once.
        Map<String, List<SettlementItemDto>> byKey = new HashMap<>();
        for (SettlementItemDto i : ours) {
            if ("SALE".equals(i.type()) && i.idempotencyKey() != null) {
                byKey.computeIfAbsent(i.merchantId() + "|" + i.idempotencyKey(), k -> new ArrayList<>()).add(i);
            }
        }
        byKey.values().stream().filter(l -> l.size() > 1).forEach(l -> l.stream().skip(1).forEach(dup ->
                breaks.add(new Break(ExceptionType.DUPLICATE, dup.paymentId(), dup.merchantId(), dup.amount(), null,
                        "Idempotency key " + dup.idempotencyKey() + " charged " + l.size() + " times, first payment "
                                + l.getFirst().paymentId()))));

        Map<String, BankSettlementRecord> bankByKey = new HashMap<>();
        for (BankSettlementRecord b : bank) {
            String key = b.paymentId() + "|" + b.type();
            if (bankByKey.putIfAbsent(key, b) != null) {
                breaks.add(new Break(ExceptionType.DUPLICATE, b.paymentId(), b.merchantId(), null, b.amount(),
                        "Bank file lists " + b.type() + " twice"));
            }
        }

        int matched = 0;
        Set<String> seenOurs = new HashSet<>();
        for (SettlementItemDto o : ours) {
            String key = o.paymentId() + "|" + o.type();
            if (!seenOurs.add(key)) {
                breaks.add(new Break(ExceptionType.DUPLICATE, o.paymentId(), o.merchantId(), o.amount(), null,
                        "Our batch lists " + o.type() + " twice"));
                continue;
            }
            BankSettlementRecord b = bankByKey.get(key);
            if (b == null) {
                breaks.add(new Break(ExceptionType.MISSING_IN_BANK, o.paymentId(), o.merchantId(), o.amount(), null,
                        o.type() + " in our batch, not in the bank file"));
            } else if (o.amount().compareTo(b.amount()) != 0) {
                breaks.add(new Break(ExceptionType.AMOUNT_MISMATCH, o.paymentId(), o.merchantId(), o.amount(), b.amount(),
                        o.type() + " amount differs by " + o.amount().subtract(b.amount())));
            } else {
                matched++;
            }
        }
        for (BankSettlementRecord b : bankByKey.values()) {
            if (!seenOurs.contains(b.paymentId() + "|" + b.type())) {
                breaks.add(new Break(ExceptionType.MISSING_IN_OURS, b.paymentId(), b.merchantId(), null, b.amount(),
                        b.type() + " in the bank file, not in our batch"));
            }
        }
        return new Result(matched, breaks);
    }
}
