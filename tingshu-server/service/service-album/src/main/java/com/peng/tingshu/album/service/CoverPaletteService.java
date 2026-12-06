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

    public void save(MultipartFile file, String url, String suppliedColor) {
        try {
            String objectName = url.substring(url.lastIndexOf('/') + 1);
            if (!objectName.matches("[a-fA-F0-9]{32}\\.(?i:png|jpg|jpeg|webp|gif)")) return;
            if (suppliedColor != null && suppliedColor.matches("#[a-fA-F0-9]{6}")) {
                write(objectName, suppliedColor.toLowerCase(java.util.Locale.ROOT));
                return;
            }
            try (ImageInputStream input = ImageIO.createImageInputStream(file.getInputStream())) {
                if (input == null) return;
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) return;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width <= 0 || height <= 0 || (long) width * height > 40_000_000) return;
                    ImageReadParam parameters = reader.getDefaultReadParam();
                    parameters.setSourceSubsampling(Math.max(1, width / 32), Math.max(1, height / 32), 0, 0);
                    BufferedImage image = reader.read(0, parameters);
                    long red = 0;
                    long green = 0;
                    long blue = 0;
                    long samples = 0;
                    for (int row = 0; row < image.getHeight(); row++) {
                        for (int column = 0; column < image.getWidth(); column++) {
                            int pixel = image.getRGB(column, row);
                            if ((pixel >>> 24) < 128) continue;
                            red += (pixel >> 16) & 255;
                            green += (pixel >> 8) & 255;
                            blue += pixel & 255;
                            samples++;
                        }
                    }
                    if (samples == 0) return;
                    String color = String.format("#%02x%02x%02x", red / samples, green / samples, blue / samples);
                    write(objectName, color);
                } finally { reader.dispose(); }
            }
        } catch (Exception failure) {
            log.warn("封面主色元数据保存失败，不影响图片上传：{}", failure.getClass().getSimpleName());
        }
    }

    private void write(String objectName, String color) throws Exception {
        byte[] metadata = ("{\"version\":1,\"color\":\"" + color + "\"}").getBytes(StandardCharsets.UTF_8);
        minioClient.putObject(PutObjectArgs.builder().bucket(properties.getBucketName())
                .object(objectName + ".palette.json").contentType("application/json")
                .stream(new ByteArrayInputStream(metadata), metadata.length, -1).build());
    }
}
