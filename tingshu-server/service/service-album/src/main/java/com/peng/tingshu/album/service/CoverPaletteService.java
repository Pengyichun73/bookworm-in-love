package com.peng.tingshu.album.service;

import com.peng.tingshu.common.minio.config.MinioProperties;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

@Service
@Slf4j
@RequiredArgsConstructor
public class CoverPaletteService {
    private final MinioClient minioClient;
    private final MinioProperties properties;
    private final CoverThemeColorService themes;

    public void save(MultipartFile file, String url, String suppliedColor) {
        if (url == null) return;
        String objectName = url.substring(url.lastIndexOf('/') + 1);
        if (!objectName.matches("[a-fA-F0-9]{32}\\.(?i:png|jpg|jpeg|webp|gif)")) return;
        try {
            try (ImageInputStream input = ImageIO.createImageInputStream(file.getInputStream())) {
                if (input == null) { write(objectName, CoverThemeColorService.DEFAULT); return; }
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) { write(objectName, CoverThemeColorService.DEFAULT); return; }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width <= 0 || height <= 0 || (long) width * height > 40_000_000) { write(objectName, CoverThemeColorService.DEFAULT); return; }
                    ImageReadParam parameters = reader.getDefaultReadParam();
                    parameters.setSourceSubsampling(Math.max(1, width / 36), Math.max(1, height / 36), 0, 0);
                    BufferedImage image = reader.read(0, parameters);
                    write(objectName, themes.extract(image));
                } finally { reader.dispose(); }
            }
        } catch (Exception failure) {
            log.warn("封面主色元数据保存失败，不影响图片上传：{}", failure.getClass().getSimpleName());
            try {
                write(objectName, CoverThemeColorService.DEFAULT);
            } catch (Exception fallbackFailure) {
                log.warn("封面默认色元数据保存失败：{}", fallbackFailure.getClass().getSimpleName());
            }
        }
    }

    private void write(String objectName, CoverThemeColorService.Theme theme) throws Exception {
        byte[] metadata = ("{\"version\":2,\"color\":\"" + theme.themeColor()
                + "\",\"themeColor\":\"" + theme.themeColor() + "\",\"stickyColor\":\"" + theme.stickyColor() + "\"}").getBytes(StandardCharsets.UTF_8);
        minioClient.putObject(PutObjectArgs.builder().bucket(properties.getBucketName())
                .object(objectName + ".palette.json").contentType("application/json")
                .stream(new ByteArrayInputStream(metadata), metadata.length, -1).build());
    }
}
