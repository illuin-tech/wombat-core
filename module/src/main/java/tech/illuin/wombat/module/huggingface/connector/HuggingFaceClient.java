package tech.illuin.wombat.module.huggingface.connector;

import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.module.huggingface.connector.model.HuggingFaceModel;

import java.util.List;

public interface HuggingFaceClient
{
    int PAGE_SIZE = 1000;

    /**
     * @return the {@value #PAGE_SIZE} most downloaded models of {@code author}, whatever their task
     */
    @RequestLine("GET /api/models?author={author}&sort=downloads&direction=-1&limit=" + PAGE_SIZE + "&expand%5B%5D=pipeline_tag")
    List<HuggingFaceModel> models(@Param("author") String author);
}
