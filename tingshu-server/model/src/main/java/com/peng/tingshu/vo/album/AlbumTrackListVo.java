package com.peng.tingshu.vo.album;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "用户专辑声音列表信息")
public class AlbumTrackListVo {

	private String coverUrl;
	private String themeColor;
	private String stickyColor;
	private String canvasUrl;
	private String canvasType;
	private String canvasPosterUrl;
	private String canvasLoopMode;

	@Schema(description = "声音id")
	private Long trackId;

	@Schema(description = "标题")
	private String trackTitle;

	@Schema(description = "声音媒体时长，单位秒")
	private BigDecimal mediaDuration;

	@Schema(description = "排序")
	private Integer orderNum;

	@Schema(description = "播放量")
	private Integer playStatNum;

	@Schema(description = "评论数")
	private Integer commentStatNum;

	@Schema(description = "发布时间")
	private Date createTime;

	@Schema(description = "审核状态")
	private String status;

	@Schema(description = "是否公开")
	private String isOpen;

	@Schema(description = "播放权限状态")
	private String accessState;

	@Schema(description = "播放权限提示")
	private String accessLabel;

	@Schema(description = "当前用户是否可以播放")
	private Boolean playable = false;

	@Schema(description = "是否显示付费标识，isShowPiadMark=true，则显示付费标识")
	private Boolean isShowPaidMark = false;

}
