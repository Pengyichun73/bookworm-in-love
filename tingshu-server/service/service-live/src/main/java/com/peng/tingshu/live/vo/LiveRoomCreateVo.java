package com.peng.tingshu.live.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Schema(description = "创建直播间参数")
public class LiveRoomCreateVo {

    private String coverUrl;
    private String liveTitle;
    private String tagId;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String location;
}
