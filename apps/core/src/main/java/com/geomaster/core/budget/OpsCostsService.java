package com.geomaster.core.budget;

import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.tenant.TenantContext;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * The month's costs for operators (budget-guard-backoffice REQ-11, REQ-13). Anyone without the
 * {@code ops} scope gets 404, so the endpoint does not reveal that it exists.
 */
public final class OpsCostsService {

    static final int TOP = 20;
    /** Purposes that make up the unit cost of an answer: the engine call with its searches, and its extraction. */
    private static final List<String> ANSWER_PURPOSES = List.of("scan_answers", "extraction");

    private final OpsCostsRepository costs;
    private final SpendSource spend;
    private final BudgetProperties properties;
    private final Clock clock;

    public OpsCostsService(OpsCostsRepository costs, SpendSource spend, BudgetProperties properties, Clock clock) {
        this.costs = costs;
        this.spend = spend;
        this.properties = properties;
        this.clock = clock;
    }

    /** {@code month} as {@code YYYY-MM}; {@code null} for the current UTC month. */
    public OpsCosts costs(String month) {
        if (!TenantContext.isOps()) {
            throw new NotFoundException("resource");
        }
        Instant now = clock.instant();
        YearMonth ym = parse(month, now);
        Instant from = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant to = now.isBefore(end) ? now : end;
        if (!from.isBefore(to)) {
            throw new InvalidInputException("month", "month is in the future");
        }

        List<OpsCosts.Line> byPurpose = costs.byPurpose(from, to);
        List<OpsCosts.Line> byProvider = costs.byProvider(from, to);
        BigDecimal total = byPurpose.stream().map(OpsCosts.Line::costChf).reduce(BigDecimal.ZERO, BigDecimal::add);
        long answers = byPurpose.stream().filter(l -> l.key().equals("scan_answers")).mapToLong(OpsCosts.Line::calls).sum();
        BigDecimal answerCost = byPurpose.stream().filter(l -> ANSWER_PURPOSES.contains(l.key()))
                .map(OpsCosts.Line::costChf).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal perAnswer = OpsCostsRepository.perAnswer(answerCost, answers);
        boolean above = perAnswer != null && perAnswer.compareTo(properties.targetCostPerAnswerChf()) > 0;

        // For a past month the evaluation instant is its last second: extrapolation ≈ actual spend.
        Instant at = to.equals(end) ? end.minusSeconds(1) : to;
        BudgetState state = BudgetPolicy.evaluate(total, spend.paidRevenueChf(properties.revenueFactor()), at, properties);
        OpsCosts.Forecast forecast = new OpsCosts.Forecast(state.revenueChf(), properties.fixedCostsChf(),
                state.forecastSpendChf(), state.forecastLossChf(), properties.monthlyLossLimitChf(), state.level());

        return new OpsCosts(ym.toString(), from, to, total, byProvider, byPurpose, answers, perAnswer,
                properties.targetCostPerAnswerChf(), above, forecast,
                costs.topAccounts(from, to, TOP), costs.topProjects(from, to, TOP));
    }

    private static YearMonth parse(String month, Instant now) {
        if (month == null || month.isBlank()) {
            return YearMonth.from(now.atZone(ZoneOffset.UTC));
        }
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new InvalidInputException("month", "month must be YYYY-MM");
        }
    }
}
