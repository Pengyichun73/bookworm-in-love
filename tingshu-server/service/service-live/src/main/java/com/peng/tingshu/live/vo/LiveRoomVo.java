package com.peng.tingshu.live.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "直播间")
public class LiveRoomVo {

    private Long id;
    private Date createTime;
    private Long userId;
    private String coverUrl;
    private String liveTitle;
    private Integer viewCount;
    private String status;
    private String tagId;
    private String appName;
    private String streamName;
    private Date expireTime;
    private String pushUrl;
    private String playUrl;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String location;

    @Schema(description = "主播昵称")
    private String hostNickname;

    @Schema(description = "主播头像")
    private String hostAvatarUrl;

    @Schema(description = "推拉流是否已配置")
    private Boolean cssConfigured;

    @Schema(description = "是否可播放")
    private Boolean playable;

    @Schema(description = "当前登录用户是否为房主")
    private Boolean owner;
}
