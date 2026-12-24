package tech.illuin.wombat.module.ovhcloud.connector;

import feign.RequestLine;
import tech.illuin.wombat.module.ovhcloud.connector.model.OVHCloudCatalog;

public interface OVHCloudClient
{
    /**
     * @return the Public Cloud catalog, open without authentication; the subsidiary it requires sets the currency and
     *         language of what the module does not read
     */
    @RequestLine("GET /order/catalog/public/cloud?ovhSubsidiary=FR")
    OVHCloudCatalog catalog();
}
