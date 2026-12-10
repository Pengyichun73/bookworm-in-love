package com.peng.tingshu.vo.album;

import java.math.BigDecimal;
import java.util.Date;

public record TrackDetailVo(Long trackId, Long albumId, String trackTitle, String trackIntro,
                            String coverUrl, String albumTitle, String albumCoverUrl, String albumIntro,
                            BigDecimal mediaDuration, Integer orderNum, Date createTime, String payType,
                            String priceType, boolean playable, String accessState, String accessLabel,
                            String themeColor, String stickyColor, String canvasUrl, String canvasType,
                            String canvasPosterUrl, String canvasLoopMode) { }
