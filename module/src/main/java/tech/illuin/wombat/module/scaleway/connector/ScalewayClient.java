package tech.illuin.wombat.module.scaleway.connector;

import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.module.scaleway.connector.model.ScalewayProductPage;

public interface ScalewayClient
{
    /** The most products the API serves at once */
    int PAGE_SIZE = 100;

    /**
     * @param page from 1
     * @return the instances of the public product catalog, open without authentication
     */
    @RequestLine("GET /product-catalog/v2alpha1/public-catalog/products?product_types=instance&page_size=" + PAGE_SIZE + "&page={page}")
    ScalewayProductPage instances(@Param("page") int page);
}
