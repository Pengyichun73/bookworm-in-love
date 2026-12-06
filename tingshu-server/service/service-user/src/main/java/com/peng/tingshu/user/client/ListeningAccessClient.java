package com.peng.tingshu.user.client;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.TrackDetailVo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "service-album", contextId = "listeningAccess", path = "/api/album/trackInfo")
public interface ListeningAccessClient {
    @GetMapping("/detail/{id}")
    Result<TrackDetailVo> detail(@PathVariable("id") Long id);
}
