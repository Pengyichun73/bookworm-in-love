package com.peng.tingshu.album.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.minio.config.MinioProperties;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.vo.album.TrackInfoVo;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ContentVisualService {
    private final MinioClient minio;
    private final MinioProperties properties;
    private final ObjectMapper json;
    private final CoverThemeColorService themes;

    public record Visual(String themeColor, String stickyColor, String canvasUrl, String canvasType,
                         String canvasPosterUrl, String canvasLoopMode) {
        public void putInto(Map<String, Object> result) {
            result.put("themeColor", themeColor);
            result.put("stickyColor", stickyColor);
            result.put("canvasUrl", canvasUrl);
            result.put("canvasType", canvasType);
            result.put("canvasPosterUrl", canvasPosterUrl);
            result.put("canvasLoopMode", canvasLoopMode);
        }
    }

    public void prepare(AlbumInfo album) {
        var theme = uploadedTheme(album.getCoverUrl());
        album.setThemeColor(theme.themeColor());
        album.setStickyColor(theme.stickyColor());
    }

    public void prepare(TrackInfo track) {
        var theme = uploadedTheme(track.getCoverUrl());
        track.setThemeColor(theme.themeColor());
        track.setStickyColor(theme.stickyColor());
    }

    private CoverThemeColorService.Theme uploadedTheme(String cover) {
        String object = coverObject(cover);
        if (object == null) return CoverThemeColorService.DEFAULT;
        try (var stream = minio.getObject(GetObjectArgs.builder().bucket(properties.getBucketName())
                .object(object + ".palette.json").build())) {
            byte[] bytes = stream.readNBytes(4097);
            if (bytes.length > 4096) return CoverThemeColorService.DEFAULT;
            var value = json.readTree(bytes);
            if (value.path("version").asInt() == 2 && hex(value.path("themeColor").asText())
                    && hex(value.path("stickyColor").asText())) {
                return new CoverThemeColorService.Theme(value.path("themeColor").asText(), value.path("stickyColor").asText());
            }
            if (hex(value.path("color").asText())) return themes.fromHex(value.path("color").asText());
        } catch (Exception ignored) {
            return CoverThemeColorService.DEFAULT;
        }
        return CoverThemeColorService.DEFAULT;
    }

    private String coverObject(String cover) {
        if (cover == null) return null;
        String prefix = "/media/" + properties.getBucketName() + "/";
        String object = cover.startsWith(prefix) ? cover.substring(prefix.length()) : null;
        if (object == null) {
            for (String configured : new String[]{properties.getEndpointUrl(), properties.getObjectBaseUrl()}) {
                if (configured == null) continue;
                String base = configured.replaceAll("/+$", "") + "/" + properties.getBucketName() + "/";
                if (cover.startsWith(base)) object = cover.substring(base.length());
            }
        }
        return object != null && object.matches("[a-fA-F0-9]{32}\\.(?i:png|jpg|jpeg|webp|gif)") ? object : null;
    }

    public Visual resolve(TrackInfo track, AlbumInfo album) {
        boolean inherited = track.getCoverUrl() == null || track.getCoverUrl().isBlank()
                || Objects.equals(track.getCoverUrl(), album.getCoverUrl());
        String theme = inherited ? album.getThemeColor() : track.getThemeColor();
        String sticky = inherited ? album.getStickyColor() : track.getStickyColor();
        boolean colors = hex(theme) && hex(sticky);
        return new Visual(colors ? theme : null, colors ? sticky : null, track.getCanvasUrl(),
                track.getCanvasUrl() == null ? "none" : track.getCanvasType(), track.getCanvasPosterUrl(),
                track.getCanvasUrl() == null ? null : track.getCanvasLoopMode());
    }

    public void applyCanvas(TrackInfo track, TrackInfoVo request) {
        if (!request.isCanvasSpecified()) return;
        if (request.getCanvasUrl() == null) {
            if (request.getCanvasType() != null || request.getCanvasPosterUrl() != null || request.getCanvasLoopMode() != null) {
                throw new GuiguException(400, "恢复默认时请同时清空 Canvas 配置");
            }
            track.setCanvasUrl(null);
            track.setCanvasType(null);
            track.setCanvasPosterUrl(null);
            track.setCanvasLoopMode(null);
            return;
        }
        String type = request.getCanvasType();
        if (!"image".equals(type) && !"video".equals(type)) throw new GuiguException(400, "Canvas 类型无效");
        validateObject(request.getCanvasUrl(), type);
        if (request.getCanvasPosterUrl() != null) validateObject(request.getCanvasPosterUrl(), "image");
        validateReceipt(request.getCanvasUrl(), type, request.getCanvasPosterUrl());
        String mode = request.getCanvasLoopMode() == null ? "continuous" : request.getCanvasLoopMode();
        if (!java.util.List.of("continuous", "rebound", "hardcut").contains(mode)) throw new GuiguException(400, "Canvas 循环方式无效");
        track.setCanvasUrl(request.getCanvasUrl());
        track.setCanvasType(type);
        track.setCanvasPosterUrl(request.getCanvasPosterUrl());
        track.setCanvasLoopMode(mode);
    }

    private void validateObject(String url, String type) {
        String prefix = "/media/" + properties.getBucketName() + "/";
        String object = url.startsWith(prefix) ? url.substring(prefix.length()) : "";
        String extensions = "image".equals(type) ? "jpg|png|webp" : "mp4|webm";
        if (url.length() > 512 || !object.matches("(?:hero|canvas)-[a-f0-9]{64}\\.(" + extensions + ")")) {
            throw new GuiguException(400, "请使用本项目上传的 Canvas 媒体");
        }
        try {
            var stat = minio.statObject(StatObjectArgs.builder().bucket(properties.getBucketName()).object(object).build());
            if (stat.size() <= 0 || stat.size() > ("image".equals(type) ? 3L : 8L) * 1024 * 1024) {
                throw new GuiguException(400, "Canvas 图片限 3 MB，视频限 8 MB");
            }
        } catch (GuiguException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new GuiguException(503, "Canvas 媒体暂时无法核对，请稍后重试");
        }
    }

    private void validateReceipt(String url, String type, String poster) {
        String prefix = "/media/" + properties.getBucketName() + "/";
        String object = url.substring(prefix.length());
        if (!object.startsWith("canvas-")) throw new GuiguException(400, "请通过独立 Canvas 上传入口处理媒体");
        try (var stream = minio.getObject(GetObjectArgs.builder().bucket(properties.getBucketName()).object(object + ".canvas.json").build())) {
            byte[] bytes = stream.readNBytes(4097);
            if (bytes.length > 4096) throw new GuiguException(400, "Canvas 处理凭据无效");
            var receipt = json.readTree(bytes);
            String expectedPoster = receipt.path("canvasPosterUrl").asText("");
            if (!receipt.path("processed").asBoolean() || !url.equals(receipt.path("canvasUrl").asText())
                    || !type.equals(receipt.path("canvasType").asText()) || !Objects.equals(poster == null ? "" : poster, expectedPoster)) {
                throw new GuiguException(400, "Canvas 与处理凭据不匹配，请重新核对上传结果");
            }
        } catch (GuiguException failure) { throw failure; }
        catch (Exception failure) { throw new GuiguException(503, "Canvas 处理凭据暂时无法核对，未保存配置"); }
    }

    private boolean hex(String value) { return value != null && value.matches("#[a-fA-F0-9]{6}"); }
}
