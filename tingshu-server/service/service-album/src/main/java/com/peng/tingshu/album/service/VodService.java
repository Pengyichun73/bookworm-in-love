package com.peng.tingshu.album.service;

import com.peng.tingshu.vo.album.TrackMediaInfoVo;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

public interface VodService {

    Map<String, Object> uploadTrack(MultipartFile file, String requestId);

    TrackMediaInfoVo getMediaInfo(@NotEmpty(message = "媒体文件Id不能为空") String mediaFileId);

    void removeMediaFile(@NotEmpty(message = "媒体文件Id不能为空") String mediaFileId);
}
