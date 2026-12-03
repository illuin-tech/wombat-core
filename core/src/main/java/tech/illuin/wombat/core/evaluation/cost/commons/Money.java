package tech.illuin.wombat.core.evaluation.cost.commons;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Currency;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * An amount of money, in as many currencies as it was counted in, e.g. what an asset costs over a range. Amounts in
 * different currencies are kept apart, never converted. A {@code double} per currency, as {@code Amount} is: costs are
 * estimates, scaled by ratios.
 */
public record Money(
    @JsonValue Map<Currency, Double> amounts
) {
    /** No amount in any currency, e.g. the cost of an asset nothing was priced for */
    public static final Money NONE = new Money(Map.of());

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public Money
    {
        Objects.requireNonNull(amounts, "amounts cannot be null");
        /* By currency code, so that the JSON the host serves is stable */
        Map<Currency, Double> copy = new TreeMap<>(Comparator.comparing(Currency::getCurrencyCode));
        amounts.forEach((currency, amount) -> copy.put(
            Objects.requireNonNull(currency, "currency cannot be null"),
            Objects.requireNonNull(amount, "amount of " + currency + " cannot be null")
        ));
        amounts = Collections.unmodifiableMap(copy);
    }

    public static Money of(double value, Currency currency)
    {
        return new Money(Map.of(currency, value));
    }

    public static Money of(double value, String currencyCode)
    {
        return of(value, Currency.getInstance(currencyCode));
    }

    /**
     * Sums the amounts per currency, never converting one into another.
     *
     * @return {@link #NONE} for no amount
     */
    public static Money sum(Collection<Money> amounts)
    {
        return amounts.stream().reduce(NONE, Money::plus);
    }

    /**
     * @return the amount in {@code currency}, empty when there is none in it
     */
    public Optional<Double> amount(Currency currency)
    {
        return Optional.ofNullable(this.amounts.get(currency));
    }

    public Set<Currency> currencies()
    {
        return this.amounts.keySet();
    }

    public boolean isEmpty()
    {
        return this.amounts.isEmpty();
    }

    /**
     * @return the amounts of both, added up per currency
     */
    public Money plus(Money other)
    {
        Map<Currency, Double> amounts = new TreeMap<>(Comparator.comparing(Currency::getCurrencyCode));
        amounts.putAll(this.amounts);
        other.amounts.forEach((currency, amount) -> amounts.merge(currency, amount, Double::sum));
        return new Money(amounts);
    }

    public Money multiply(double factor)
    {
        Map<Currency, Double> amounts = new TreeMap<>(Comparator.comparing(Currency::getCurrencyCode));
        this.amounts.forEach((currency, amount) -> amounts.put(currency, amount * factor));
        return new Money(amounts);
    }
}
