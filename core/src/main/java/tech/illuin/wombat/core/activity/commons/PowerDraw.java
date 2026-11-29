package tech.illuin.wombat.core.activity.commons;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Electric power measured for a service, in watts averaged over the sampled window, split into the parts its source
 * could tell apart: each part covers some components, in some state.
 * <p>
 * The total is the sum of the parts. A source never gives one machine two parts holding the same watts: two parts
 * covering the same component in the same state, or in {@link PowerState#ALL} and another state, or a part covering
 * {@link PowerComponent#PLATFORM} next to any other. Draws of several machines add up with {@link #plus(PowerDraw)},
 * which keeps each kind of reading apart: their parts may then overlap, each holding other machines' watts, and a
 * consumer that cannot use some kind of reading leaves the whole draw aside rather than some of its parts.
 */
public record PowerDraw(
    @JsonValue List<Part> parts
) {
    public static final PowerDraw NONE = new PowerDraw(List.of());

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public PowerDraw
    {
        parts = List.copyOf(Objects.requireNonNull(parts, "parts cannot be null"));
    }

    public static PowerDraw of(Part... parts)
    {
        return new PowerDraw(List.of(parts));
    }

    public boolean isEmpty()
    {
        return this.parts.isEmpty();
    }

    public double totalWatts()
    {
        return this.parts.stream().mapToDouble(Part::watts).sum();
    }

    /**
     * @return the components some part covers, which not every part does in a sum over several machines
     */
    public Set<PowerComponent> coverage()
    {
        Set<PowerComponent> coverage = EnumSet.noneOf(PowerComponent.class);
        this.parts.forEach(part -> coverage.addAll(part.covers()));
        return Collections.unmodifiableSet(coverage);
    }

    /**
     * @return the sum of both draws: the parts covering the same components in the same state added up, the others kept
     *         as they are, e.g. {@code [CPU, MEMORY]} from one machine next to {@code [CPU]} from another
     */
    public PowerDraw plus(PowerDraw other)
    {
        Map<Key, Double> watts = new LinkedHashMap<>();
        for (Part part : this.parts)
            watts.merge(new Key(part.covers(), part.state()), part.watts(), Double::sum);
        for (Part part : other.parts)
            watts.merge(new Key(part.covers(), part.state()), part.watts(), Double::sum);

        List<Part> parts = new ArrayList<>();
        watts.forEach((key, value) -> parts.add(new Part(key.covers(), key.state(), value)));
        return new PowerDraw(parts);
    }

    /**
     * @return this draw with every part scaled by {@code factor}, e.g. to average or share it
     */
    public PowerDraw times(double factor)
    {
        return new PowerDraw(this.parts.stream()
            .map(part -> new Part(part.covers(), part.state(), part.watts() * factor))
            .toList()
        );
    }

    /**
     * @param covers the components the reading covers, at least one
     * @param watts  the power of those components in {@code state}, positive or zero
     */
    public record Part(
        Set<PowerComponent> covers,
        PowerState state,
        double watts
    ) {
        public Part
        {
            Objects.requireNonNull(covers, "covers cannot be null");
            Objects.requireNonNull(state, "state cannot be null");
            if (covers.isEmpty())
                throw new IllegalArgumentException("covers cannot be empty");
            if (!Double.isFinite(watts) || watts < 0)
                throw new IllegalArgumentException("watts must be positive or zero, got " + watts);
            /* In declaration order, so that the JSON the host persists is stable */
            covers = Collections.unmodifiableSet(EnumSet.copyOf(covers));
        }

        public static Part of(PowerComponent component, PowerState state, double watts)
        {
            return new Part(Set.of(component), state, watts);
        }

    }

    private record Key(Set<PowerComponent> covers, PowerState state) {}
}
