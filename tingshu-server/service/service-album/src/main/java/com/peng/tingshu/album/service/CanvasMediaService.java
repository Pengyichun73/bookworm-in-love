package com.peng.tingshu.album.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.minio.config.MinioProperties;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class CanvasMediaService {
    private final MinioClient minio;
    private final MinioProperties properties;
    private final HeroMediaService headers;
    private final ObjectMapper json;
    private final Semaphore slots = new Semaphore(1);
    @Value("${media.canvas.ffmpeg:ffmpeg}")
    private String ffmpeg;
    @Value("${media.canvas.ffprobe:ffprobe}")
    private String ffprobe;

    public CanvasMediaService(MinioClient minio, MinioProperties properties, HeroMediaService headers, ObjectMapper json) {
        this.minio = minio;
        this.properties = properties;
        this.headers = headers;
        this.json = json;
    }

    public Map<String, Object> upload(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new GuiguException(400, "请选择 Canvas 图片或视频");
        String name = String.valueOf(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        String extension = name.substring(name.lastIndexOf('.') + 1);
        if (extension.equals("jpeg")) extension = "jpg";
        boolean image = List.of("jpg", "png", "webp").contains(extension);
        if (!image && !List.of("mp4", "webm").contains(extension)) throw new GuiguException(400, "Canvas 仅支持 JPG / PNG / WebP / MP4 / WebM");
        if (file.getSize() > (image ? 3L : 8L) * 1024 * 1024) throw new GuiguException(400, "Canvas 图片限 3 MB，视频限 8 MB");
        if (!slots.tryAcquire()) throw new GuiguException(429, "Canvas 处理中，请稍后再试");
        Path directory = null;
        try {
            byte[] input = file.getBytes();
            if (!headers.matches(input, extension)) throw new GuiguException(400, "文件头与媒体类型不一致");
            directory = Files.createTempDirectory("bookworm-canvas-");
            Path source = directory.resolve("input." + extension);
            Files.write(source, input);
            Path media = source;
            Path poster = null;
            double duration = 0;
            if (image) {
                if (extension.equals("webp")) {
                    media = directory.resolve("image.jpg");
                    run(List.of(ffmpeg, "-v", "error", "-nostdin", "-y", "-protocol_whitelist", "file,pipe", "-i", source.toString(),
                            "-frames:v", "1", "-vf", "scale=1440:1440:force_original_aspect_ratio=decrease", media.toString()), directory, 20);
                    extension = "jpg";
                }
                var decoded = ImageIO.read(media.toFile());
                if (decoded == null || (long) decoded.getWidth() * decoded.getHeight() > 40_000_000) throw new GuiguException(400, "图片无法解码或像素过大");
            } else {
                var info = probe(source, directory);
                duration = info.path("format").path("duration").asDouble(Double.NaN);
                if (!Double.isFinite(duration) || duration < 3 || duration > 8) throw new GuiguException(400, "Canvas 视频时长必须为 3～8 秒");
                var streams = info.path("streams");
                boolean video = false;
                for (var stream : streams) {
                    if (!stream.path("codec_type").asText().equals("video")) continue;
                    long width = stream.path("width").asLong(), height = stream.path("height").asLong();
                    if (width <= 0 || height <= 0 || width * height > 8_294_400) throw new GuiguException(400, "Canvas 视频分辨率不能超过 4K 像素总量");
                    video = true;
                }
                if (!video) throw new GuiguException(400, "未发现可解码的视频轨道");
                media = directory.resolve("output." + extension);
                var command = new ArrayList<>(List.of(ffmpeg, "-v", "error", "-nostdin", "-y", "-threads", "1", "-protocol_whitelist", "file,pipe", "-i", source.toString(),
                        "-map", "0:v:0", "-an", "-sn", "-dn", "-map_metadata", "-1", "-t", "8", "-vf", "scale=720:1280:force_original_aspect_ratio=decrease:force_divisible_by=2,fps=24", "-threads", "1"));
                if (extension.equals("mp4")) command.addAll(List.of("-c:v", "libx264", "-preset", "fast", "-crf", "25", "-pix_fmt", "yuv420p", "-movflags", "+faststart"));
                else command.addAll(List.of("-c:v", "libvpx-vp9", "-b:v", "0", "-crf", "35", "-deadline", "realtime", "-cpu-used", "5"));
                command.add(media.toString());
                run(command, directory, 60);
                var processed = probe(media, directory);
                double outputDuration = processed.path("format").path("duration").asDouble(Double.NaN);
                if (!Double.isFinite(outputDuration) || outputDuration < 2.9 || outputDuration > 8.1) throw new GuiguException(400, "视频处理后的时长无效");
                duration = outputDuration;
                for (var stream : processed.path("streams")) if (stream.path("codec_type").asText().equals("audio")) throw new GuiguException(503, "视频静音处理未完成");
                poster = directory.resolve("poster.jpg");
                run(List.of(ffmpeg, "-v", "error", "-nostdin", "-y", "-i", media.toString(), "-frames:v", "1", "-q:v", "3", poster.toString()), directory, 15);
                if (ImageIO.read(poster.toFile()) == null) throw new GuiguException(503, "视频首帧生成失败");
            }
            if (Files.size(media) == 0 || Files.size(media) > (image ? 3L : 8L) * 1024 * 1024 || (poster != null && Files.size(poster) > 3L * 1024 * 1024)) throw new GuiguException(400, "处理后的媒体为空或超过大小限制");
            String object = objectName(media, extension);
            String posterObject = poster == null ? "" : objectName(poster, "jpg");
            String prefix = "/media/" + properties.getBucketName() + "/";
            String type = image ? "image" : "video";
            Map<String, Object> result = Map.of("canvasUrl", prefix + object, "canvasType", type,
                    "canvasPosterUrl", poster == null ? "" : prefix + posterObject, "canvasLoopMode", "continuous",
                    "processed", true, "durationSeconds", duration);
            String receipt = object + ".canvas.json";
            try {
                put(object, Files.readAllBytes(media), mime(extension));
                if (poster != null) put(posterObject, Files.readAllBytes(poster), "image/jpeg");
                put(receipt, json.writeValueAsBytes(result), "application/json");
            } catch (Exception failure) {
                log.warn("Canvas upload requires reconciliation: media={}, poster={}", object, posterObject);
                throw failure;
            }
            return result;
        } catch (GuiguException failure) {
            throw failure;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new GuiguException(503, "Canvas 处理已中断，未绑定声音");
        } catch (Exception failure) {
            log.warn("Canvas processing failed: {}", failure.getClass().getSimpleName());
            throw new GuiguException(503, "Canvas 处理暂不可用；视频与 WebP 需要服务端 FFmpeg/ffprobe，原配置未改变");
        } finally {
            if (directory != null) {
                try (var files = Files.list(directory)) {
                    for (Path path : files.toList()) Files.deleteIfExists(path);
                } catch (Exception failure) { log.warn("Canvas temporary cleanup required: {}", directory.getFileName()); }
                try { Files.deleteIfExists(directory); }
                catch (Exception failure) { log.warn("Canvas temporary directory cleanup required: {}", directory.getFileName()); }
            }
            slots.release();
        }
    }

    private com.fasterxml.jackson.databind.JsonNode probe(Path file, Path directory) throws Exception {
        Path output = directory.resolve("probe.json");
        run(List.of(ffprobe, "-v", "error", "-protocol_whitelist", "file,pipe", "-show_entries", "format=duration:stream=codec_type,width,height", "-of", "json", file.toString()), directory, 10, output);
        if (Files.size(output) > 65536) throw new GuiguException(400, "媒体轨道过多");
        return json.readTree(output.toFile());
    }

    private void run(List<String> command, Path directory, int seconds) throws Exception {
        run(command, directory, seconds, directory.resolve("process.out"));
    }

    private void run(List<String> command, Path directory, int seconds, Path output) throws Exception {
        Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectOutput(output.toFile())
                .redirectError(directory.resolve("process.err").toFile()).start();
        process.getOutputStream().close();
        try {
            if (!process.waitFor(seconds, TimeUnit.SECONDS)) throw new GuiguException(503, "Canvas 处理超时，未绑定声音");
            if (process.exitValue() != 0) throw new GuiguException(400, "媒体无法解码或处理失败，请检查文件及服务端编码器");
        } finally {
            if (process.isAlive()) { process.destroyForcibly(); process.waitFor(3, TimeUnit.SECONDS); }
        }
    }

    private String objectName(Path path, String extension) throws Exception {
        return "canvas-" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))) + "." + extension;
    }

    private String mime(String extension) {
        return switch (extension) { case "jpg" -> "image/jpeg"; case "png" -> "image/png"; case "webp" -> "image/webp"; case "mp4" -> "video/mp4"; default -> "video/webm"; };
    }

    private void put(String object, byte[] bytes, String mime) throws Exception {
        minio.putObject(PutObjectArgs.builder().bucket(properties.getBucketName()).object(object).contentType(mime)
                .stream(new ByteArrayInputStream(bytes), bytes.length, -1).build());
    }
}
