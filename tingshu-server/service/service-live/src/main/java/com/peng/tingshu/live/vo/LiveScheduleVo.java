package com.peng.tingshu.live.vo;

import lombok.Data;

import java.util.Date;

@Data
public class LiveScheduleVo {
    private Long roomId;
    private String liveTitle;
    private String hostNickname;
    private Date startTime;
    private String status;
}
