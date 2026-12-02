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
