package tech.illuin.wombat.core.term;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A value of a {@link TermEntry}'s metadata, of a type a host can store, sort and compare without the module's classes.
 * <p>
 * A unit is written as its symbol (e.g. {@code W}, {@code Wh}, {@code GB}), and is absent on a count.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = MetadataValue.Text.class, name = "text"),
    @JsonSubTypes.Type(value = MetadataValue.Numeric.class, name = "numeric"),
    @JsonSubTypes.Type(value = MetadataValue.NumericRange.class, name = "numeric-range"),
    @JsonSubTypes.Type(value = MetadataValue.Flag.class, name = "flag"),
    @JsonSubTypes.Type(value = MetadataValue.Price.class, name = "price"),
    @JsonSubTypes.Type(value = MetadataValue.TimeSpan.class, name = "time-span"),
    @JsonSubTypes.Type(value = MetadataValue.Timestamp.class, name = "timestamp"),
    @JsonSubTypes.Type(value = MetadataValue.TermValue.class, name = "term"),
    @JsonSubTypes.Type(value = MetadataValue.Items.class, name = "items")
})
public sealed interface MetadataValue
{
    static Text text(String value)
    {
        return new Text(value);
    }

    /**
     * @param unit the symbol of its unit, null for a count
     */
    static Numeric numeric(BigDecimal value, String unit)
    {
        return new Numeric(value, unit);
    }

    /**
     * @param unit the symbol of its unit, null for a count
     */
    static Numeric numeric(long value, String unit)
    {
        return new Numeric(BigDecimal.valueOf(value), unit);
    }

    /**
     * @param value taken as written, e.g. {@code 0.4} rather than its nearest binary fraction
     * @param unit  the symbol of its unit, null for a count
     */
    static Numeric numeric(double value, String unit)
    {
        return new Numeric(BigDecimal.valueOf(value), unit);
    }

    /**
     * @param unit the symbol of its unit, null for a count
     */
    static NumericRange numericRange(BigDecimal min, BigDecimal max, String unit)
    {
        return new NumericRange(min, max, unit);
    }

    /**
     * @param unit the symbol of its unit, null for a count
     */
    static NumericRange numericRange(long min, long max, String unit)
    {
        return new NumericRange(BigDecimal.valueOf(min), BigDecimal.valueOf(max), unit);
    }

    /**
     * @param min  taken as written, e.g. {@code 0.4} rather than its nearest binary fraction
     * @param max  taken as written
     * @param unit the symbol of its unit, null for a count
     */
    static NumericRange numericRange(double min, double max, String unit)
    {
        return new NumericRange(BigDecimal.valueOf(min), BigDecimal.valueOf(max), unit);
    }

    static Flag flag(boolean value)
    {
        return new Flag(value);
    }

    static Price price(Money money)
    {
        return new Price(money);
    }

    static TimeSpan timeSpan(Duration value)
    {
        return new TimeSpan(value);
    }

    static Timestamp timestamp(Instant value)
    {
        return new Timestamp(value);
    }

    static TermValue term(Term term)
    {
        return new TermValue(term);
    }

    static Items items(List<MetadataValue> items)
    {
        return new Items(items);
    }

    private static BigDecimal canonical(BigDecimal value)
    {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static void checkUnit(String unit)
    {
        if (unit != null && unit.isBlank())
            throw new IllegalArgumentException("unit cannot be blank, it is null on a count");
    }

    record Text(String value) implements MetadataValue
    {
        public Text
        {
            Objects.requireNonNull(value, "value cannot be null");
        }
    }

    /**
     * A number, kept without trailing zeros so that equal numbers are equal values.
     */
    record Numeric(BigDecimal value, String unit) implements MetadataValue
    {
        public Numeric
        {
            value = canonical(Objects.requireNonNull(value, "value cannot be null"));
            checkUnit(unit);
        }
    }

    /**
     * Bounds a vocabulary gives for a figure it does not know exactly.
     */
    record NumericRange(BigDecimal min, BigDecimal max, String unit) implements MetadataValue
    {
        public NumericRange
        {
            min = canonical(Objects.requireNonNull(min, "min cannot be null"));
            max = canonical(Objects.requireNonNull(max, "max cannot be null"));
            if (min.compareTo(max) > 0)
                throw new IllegalArgumentException("min " + min + " cannot be greater than max " + max);
            checkUnit(unit);
        }
    }

    record Flag(boolean value) implements MetadataValue {}

    /**
     * An amount in the one currency the vocabulary gives it in; what it is the price of is up to the key.
     */
    record Price(Money money) implements MetadataValue
    {
        public Price
        {
            Objects.requireNonNull(money, "money cannot be null");
            if (money.currencies().size() != 1)
                throw new IllegalArgumentException("a price is in one currency, not " + money.currencies());
        }
    }

    record TimeSpan(@JsonFormat(shape = JsonFormat.Shape.STRING) Duration value) implements MetadataValue
    {
        public TimeSpan
        {
            Objects.requireNonNull(value, "value cannot be null");
        }
    }

    record Timestamp(@JsonFormat(shape = JsonFormat.Shape.STRING) Instant value) implements MetadataValue
    {
        public Timestamp
        {
            Objects.requireNonNull(value, "value cannot be null");
        }
    }

    /**
     * Another term, e.g. the provider of a cloud instance type; written with its format, which a term as written does not
     * tell.
     */
    record TermValue(
        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXTERNAL_PROPERTY, property = "format")
        @JsonSubTypes({
            @JsonSubTypes.Type(value = ModelId.class, name = "model-id"),
            @JsonSubTypes.Type(value = ModelProviderId.class, name = "model-provider-id"),
            @JsonSubTypes.Type(value = ServerProviderId.class, name = "server-provider-id"),
            @JsonSubTypes.Type(value = CloudInstanceId.class, name = "cloud-instance-id")
        })
        Term term
    ) implements MetadataValue
    {
        public TermValue
        {
            Objects.requireNonNull(term, "term cannot be null");
        }
    }

    /**
     * What a vocabulary says several of, in its order; flat, so that it holds no items of its own.
     */
    record Items(List<MetadataValue> items) implements MetadataValue
    {
        public Items
        {
            Objects.requireNonNull(items, "items cannot be null");
            for (MetadataValue item : items)
            {
                Objects.requireNonNull(item, "items cannot hold null");
                if (item instanceof Items)
                    throw new IllegalArgumentException("items cannot hold items");
            }
            items = List.copyOf(items);
        }
    }

}
