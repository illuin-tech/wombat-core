package tech.illuin.wombat.module.llm_vertexai;

import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;

/**
 * What a Vertex AI asset's usage is queried over, which changes the activity resolved: a change of it gives the asset a
 * new version.
 *
 * @param resourceName the scope of the query: projects/&lt;id&gt;, folders/&lt;id&gt; or organizations/&lt;id&gt;
 */
public record LLMVertexAIConfiguration(String resourceName) implements AssetConfiguration {}
