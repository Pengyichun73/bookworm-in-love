package com.peng.tingshu.search.client;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.search.client.impl.SearchDegradeFeignClient;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * <p>
 * 产品列表API接口
 * </p>
 *
 * @author qy
 */
@FeignClient(value = "service-search", fallback = SearchDegradeFeignClient.class, path = "/api/inner/searchinfo")
public interface SearchFeignClient {

    @PutMapping("/preRankingToCache")
    Result<Boolean> preRankingToCache();

}
