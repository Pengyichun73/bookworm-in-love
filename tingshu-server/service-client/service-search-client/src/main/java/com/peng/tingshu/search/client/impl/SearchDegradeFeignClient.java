package com.peng.tingshu.search.client.impl;


import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.search.client.SearchFeignClient;
import org.springframework.stereotype.Component;

@Component
public class SearchDegradeFeignClient implements SearchFeignClient {
    @Override
    public Result refreshPurchase(Long albumId) {
        return Result.fail();
    }

    @Override
    public Result<Boolean> preRankingToCache() {
        return Result.fail();
    }
}
