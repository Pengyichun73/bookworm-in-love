package com.peng.tingshu.search.client;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.search.AlbumInfoIndexVo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(value = "service-search", contextId = "publicRanking", path = "/api/search/albumInfo")
public interface RankingFeignClient {
    @GetMapping("/findRankingList/{categoryId}/{dimension}")
    Result<List<AlbumInfoIndexVo>> ranking(@PathVariable("categoryId") Long categoryId, @PathVariable("dimension") String dimension);
}
