package com.peng.tingshu.album.client;

import com.peng.tingshu.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(value = "service-album", contextId = "publishedTranscript", path = "/api/album/transcripts")
public interface PublishedTranscriptFeignClient {
    @GetMapping("/tracks/{trackId}")
    Result<Map<String, Object>> published(@PathVariable("trackId") long trackId);
}
