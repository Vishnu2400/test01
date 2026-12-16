package com.payments.recon;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.SettlementItemDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatcherTest {
    private final UUID batch = UUID.randomUUID();

    private SettlementItemDto ours(UUID id, String amount, String key) {
        return new SettlementItemDto(batch, id, "mer_coffee", "SALE", new BigDecimal(amount), BigDecimal.ZERO, "USD", key);
    }

    private BankSettlementRecord bank(UUID id, String amount) {
        return new BankSettlementRecord(batch, id, "mer_coffee", "SALE", new BigDecimal(amount), "USD", "123456");
    }

    @Test
    void identicalSidesMatch() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        var r = Matcher.match(List.of(ours(a, "10.00", "k1"), ours(b, "20.00", "k2")),
                List.of(bank(a, "10.00"), bank(b, "20.00")));
        assertThat(r.matched()).isEqualTo(2);
        assertThat(r.breaks()).isEmpty();
    }

    @Test
    void amountsCompareByValueNotScale() {
        UUID a = UUID.randomUUID();
        var r = Matcher.match(List.of(ours(a, "10.0", "k1")), List.of(bank(a, "10.00")));
        assertThat(r.breaks()).isEmpty();
    }

    @Test
    void findsEachKindOfBreak() {
        UUID mismatch = UUID.randomUUID();
        UUID onlyOurs = UUID.randomUUID();
        UUID onlyBank = UUID.randomUUID();
        var r = Matcher.match(
                List.of(ours(mismatch, "12.50", "k1"), ours(onlyOurs, "5.00", "k2")),
                List.of(bank(mismatch, "12.49"), bank(onlyBank, "7.00")));

        assertThat(r.matched()).isZero();
        assertThat(r.breaks()).extracting(Matcher.Break::type).containsExactlyInAnyOrder(
                ExceptionType.AMOUNT_MISMATCH, ExceptionType.MISSING_IN_BANK, ExceptionType.MISSING_IN_OURS);
    }

    @Test
    void sameIdempotencyKeyChargedTwiceIsADuplicate() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var r = Matcher.match(List.of(ours(first, "10.00", "same-key"), ours(second, "10.00", "same-key")),
                List.of(bank(first, "10.00"), bank(second, "10.00")));

        assertThat(r.matched()).isEqualTo(2);
        assertThat(r.breaks()).singleElement().satisfies(b -> {
            assertThat(b.type()).isEqualTo(ExceptionType.DUPLICATE);
            assertThat(b.paymentId()).isEqualTo(second);
        });
    }
}
