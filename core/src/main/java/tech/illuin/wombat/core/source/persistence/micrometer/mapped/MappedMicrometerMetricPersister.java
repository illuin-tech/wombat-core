package tech.illuin.wombat.core.source.persistence.micrometer.mapped;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;

import java.util.Collection;
import java.util.List;

public class MappedMicrometerMetricPersister implements WombatMetricPersister
{
    private final MeterRegistry registry;
    private final Mapper mapper;

    private static final Logger logger = LoggerFactory.getLogger(MappedMicrometerMetricPersister.class);

    public MappedMicrometerMetricPersister(MeterRegistry registry, Mapper mapper)
    {
        this.registry = registry;
        this.mapper = mapper;
    }

    @Override
    public void persist(AssetIdentity identity, AssetType type, Collection<MetricData> metrics) throws WombatPersistenceException
    {
        logger.trace("Recording {} metrics points for asset {} of type {}", metrics.size(), identity.id(), type.name());
        for (MetricData data : metrics)
        {
            logger.trace("Current metrics {}", data);
            List<Tag> tags = this.mapper.mapTags(identity, type, data);
            for (Value value : this.mapper.mapValues(data))
                this.record(value, tags);
        }
    }

    private void record(Value value, Collection<Tag> tags)
    {
        DistributionSummary.builder(value.key())
            .tags(tags)
            .tags(value.tags())
            .register(this.registry)
            .record(value.value());
    }

    public interface Mapper
    {
        List<Tag> mapTags(AssetIdentity asset, AssetType type, MetricData data);

        List<Value> mapValues(MetricData data);
    }

    /**
     * @param tags the tags telling this value apart from others of the same key, on top of the data's
     */
    public record Value(
        String key,
        double value,
        List<Tag> tags
    ) {
        public Value
        {
            tags = tags != null ? List.copyOf(tags) : List.of();
        }

        public Value(String key, double value)
        {
            this(key, value, List.of());
        }
    }
}
