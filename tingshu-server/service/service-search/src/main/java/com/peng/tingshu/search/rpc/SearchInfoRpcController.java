package com.peng.tingshu.search.rpc;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.search.service.ItemService;
import com.peng.tingshu.search.service.SearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author love_ovo
 * @ClassName SearchInfoRpcController.java
 * @createTime 2025年08月20日 18:15:00
 */


@RestController
@RequestMapping("/api/inner/searchinfo")
public class SearchInfoRpcController {
    @Autowired
    private com.peng.tingshu.album.client.AlbumInfoFeignClient albums;
    @Autowired
    private co.elastic.clients.elasticsearch.ElasticsearchClient elasticsearch;
    @Autowired
    private org.springframework.data.redis.core.StringRedisTemplate redis;

    @PutMapping("/refreshPurchase/{albumId}")
    public Result refreshPurchase(@org.springframework.web.bind.annotation.PathVariable Long albumId) throws java.io.IOException {
        var stats = albums.getAlbumStat(albumId);
        if (stats == null || !Integer.valueOf(200).equals(stats.getCode()) || stats.getData() == null) {
            throw new com.peng.tingshu.common.execption.GuiguException(503, "购买统计读取失败");
        }
        if (elasticsearch.exists(request -> request.index("albuminfo").id(albumId.toString())).value()) {
            int count = stats.getData().getBuyStatNum();
            elasticsearch.update(request -> request.index("albuminfo").id(albumId.toString())
                    .script(script -> script.inline(inline -> inline.lang("painless")
                            .source("if (ctx._source.buyStatNum == null || ctx._source.buyStatNum < params.count) { ctx._source.buyStatNum = params.count; }")
                            .params("count", co.elastic.clients.json.JsonData.of(count)))), Object.class);
        }
        redis.delete(com.peng.tingshu.common.constant.RedisConstant.ALBUM_INFO_PREFIX + albumId);
        return Result.ok();
    }
    @Autowired
    private ItemService itemService;

    @PutMapping("/preRankingToCache")
    public Result<Boolean> preRankingToCache(){
        try {
            itemService.preRankingToCache();
            return Result.ok(true);
        } catch (Exception e) {
            return Result.ok(false);
        }
    }
}
