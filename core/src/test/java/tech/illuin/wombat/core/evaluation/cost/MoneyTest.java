package tech.illuin.wombat.core.evaluation.cost;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;

import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoneyTest
{
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency USD = Currency.getInstance("USD");

    @Test
    void multiply_scalesEveryCurrency()
    {
        assertEquals(Money.of(36.5, EUR).plus(Money.of(73, USD)), Money.of(3, EUR).plus(Money.of(6, USD)).multiply(365.0 / 30));
    }

    @Test
    void sum_addsUpEachCurrencyApart()
    {
        Money sum = Money.sum(List.of(Money.of(1, USD), Money.of(2, EUR), Money.of(3, USD)));

        assertEquals(Set.of(USD, EUR), sum.currencies());
        assertEquals(Optional.of(4.0), sum.amount(USD));
        assertEquals(Optional.of(2.0), sum.amount(EUR));
    }

    @Test
    void sum_ofNothing_isNone()
    {
        assertTrue(Money.sum(List.of()).isEmpty());
        assertEquals(Money.NONE, Money.sum(List.of()));
        assertTrue(Money.NONE.amount(USD).isEmpty());
    }

    @Test
    void isWrittenAsAnAmountPerCurrencyCode_andReadBack() throws Exception
    {
        ObjectMapper mapper = new ObjectMapper();
        Money money = Money.of(3, USD).plus(Money.of(2.5, EUR));

        String written = mapper.writeValueAsString(money);

        assertEquals("{\"EUR\":2.5,\"USD\":3.0}", written);
        assertEquals(money, mapper.readValue(written, Money.class));
        assertEquals(Money.NONE, mapper.readValue("{}", Money.class));
        assertEquals(Map.of(USD, 3.0), mapper.readValue("{\"USD\": 3}", Money.class).amounts());
    }
}
