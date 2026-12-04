package tech.illuin.wombat.core.source.persistence.micrometer;

public final class MicrometerTags
{
    public static final String TAG_ENVIRONMENT = "wombat.environment";
    public static final String TAG_ASSET = "wombat.asset";
    public static final String TAG_ASSET_TYPE = "wombat.asset.type";
    public static final String TAG_SERVICE = "wombat.service";
    public static final String TAG_CURRENCY = "wombat.currency";

    public static final String METRIC_K8S_CPU = "wombat.k8s.container.cpu";
    public static final String METRIC_K8S_RAM = "wombat.k8s.container.ram";
    public static final String METRIC_K8S_POWER = "wombat.k8s.container.power";
    public static final String METRIC_K8S_SPEND = "wombat.k8s.container.spend";
    public static final String TAG_K8S_CLUSTER = "wombat.k8s.cluster";
    public static final String TAG_K8S_NAMESPACE = "wombat.k8s.namespace";
    public static final String TAG_K8S_POD = "wombat.k8s.pod";
    public static final String TAG_K8S_CONTAINER = "wombat.k8s.container";
    public static final String TAG_POWER_COVERS = "wombat.power.covers";
    public static final String TAG_POWER_STATE = "wombat.power.state";

    public static final String METRIC_LLM_TOKENS = "wombat.llm.tokens";
    public static final String METRIC_LLM_REQUEST_COUNT = "wombat.llm.request-count";
    public static final String METRIC_LLM_SPEND = "wombat.llm.spend";
    public static final String TAG_LLM_PROVIDER = "wombat.llm.provider";
    public static final String TAG_LLM_MODEL = "wombat.llm.model";
    public static final String TAG_LLM_LOCATION = "wombat.llm.location";
    public static final String TAG_LLM_TOKEN_KIND = "wombat.llm.token-kind";

    private MicrometerTags() {}
}
