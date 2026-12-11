package tech.illuin.wombat.core.asset.configuration;

import java.util.Objects;
import java.util.Set;

/**
 * The configuration of an asset scoped to some namespaces of a cluster, e.g. to infer its hardware from the nodes
 * running them.
 *
 * @param namespaces the namespaces the asset covers, all of them when empty
 */
public record NamespacesConfiguration(Set<String> namespaces) implements AssetConfiguration
{
    public NamespacesConfiguration
    {
        namespaces = Set.copyOf(Objects.requireNonNullElse(namespaces, Set.of()));
    }
}
