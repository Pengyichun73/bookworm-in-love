package com.peng.tingshu.vo.album;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
@Schema(description = "声音信息")
public class TrackInfoVo {

	private String canvasUrl;
	private String canvasType;
	private String canvasPosterUrl;
	private String canvasLoopMode;
	@com.fasterxml.jackson.annotation.JsonIgnore
	private boolean canvasSpecified;
	@com.fasterxml.jackson.annotation.JsonIgnore
	private boolean coverSpecified;

	@com.fasterxml.jackson.annotation.JsonSetter("coverUrl")
	public void setCoverUrl(String value) { coverUrl = value; coverSpecified = true; }

	@com.fasterxml.jackson.annotation.JsonSetter("canvasUrl")
	public void setCanvasUrl(String value) { canvasUrl = value; canvasSpecified = true; }
	@com.fasterxml.jackson.annotation.JsonSetter("canvasType")
	public void setCanvasType(String value) { canvasType = value; canvasSpecified = true; }
	@com.fasterxml.jackson.annotation.JsonSetter("canvasPosterUrl")
	public void setCanvasPosterUrl(String value) { canvasPosterUrl = value; canvasSpecified = true; }
	@com.fasterxml.jackson.annotation.JsonSetter("canvasLoopMode")
	public void setCanvasLoopMode(String value) { canvasLoopMode = value; canvasSpecified = true; }

	@Positive(message = "专辑Id不能为空")
	@Schema(description = "专辑id", required = true)
	private Long albumId;

	@NotEmpty(message = "媒体文件Id不能为空")
	@Schema(description = "媒体文件的唯一标识", required = true)
	private String mediaFileId;

	@NotEmpty(message = "声音标题不能为空")
	@Schema(description = "声音标题", required = true)
	private String trackTitle;

	@Schema(description = "声音简介")
	private String trackIntro;

	@Schema(description = "声音简介，富文本")
	private String trackRichIntro;

	@Schema(description = "声音封面图url")
	private String coverUrl;

	@Schema(description = "是否公开：0-否 1-是")
	private String isOpen;

}
