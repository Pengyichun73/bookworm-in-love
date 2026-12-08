package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.minio.config.MinioProperties;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

@Service
public class HeroMediaService {
    private final MinioClient minio;
    private final MinioProperties properties;

    public HeroMediaService(MinioClient minio, MinioProperties properties) {
        this.minio = minio;
        this.properties = properties;
    }

    public Map<String, String> upload(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getOriginalFilename() == null) {
            throw new GuiguException(400, "请选择背景图片或视频");
        }
        String filename = file.getOriginalFilename().toLowerCase(Locale.ROOT);
        String extension = filename.substring(filename.lastIndexOf('.') + 1);
        if ("jpeg".equals(extension)) extension = "jpg";
        boolean image = java.util.List.of("jpg", "png", "webp").contains(extension);
        if (!image && !java.util.List.of("mp4", "webm").contains(extension)) {
            throw new GuiguException(400, "只支持 JPG、PNG、WebP、MP4 或 WebM，不支持 SVG");
        }
        if (file.getSize() > (image ? 10L : 20L) * 1024 * 1024) {
            throw new GuiguException(400, image ? "背景图片不能超过10 MB" : "背景视频不能超过20 MB");
        }
        try {
            byte[] bytes = file.getBytes();
            if (!matches(bytes, extension)) throw new GuiguException(400, "文件头与媒体扩展名不一致");
            String object = "hero-" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)) + "." + extension;
            String mime = switch (extension) {
                case "jpg" -> "image/jpeg";
                case "png" -> "image/png";
                case "webp" -> "image/webp";
                case "mp4" -> "video/mp4";
                default -> "video/webm";
            };
            minio.putObject(PutObjectArgs.builder().bucket(properties.getBucketName()).object(object)
                    .contentType(mime).stream(new ByteArrayInputStream(bytes), bytes.length, -1).build());
            return Map.of("url", "/media/" + properties.getBucketName() + "/" + object, "type", image ? "image" : "video");
        } catch (GuiguException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new GuiguException(503, "背景媒体暂时无法上传，请稍后重试");
        }
    }

    private boolean matches(byte[] bytes, String extension) throws Exception {
        if (bytes.length < 16) return false;
        if ("jpg".equals(extension) || "png".equals(extension)) {
            boolean signature = "jpg".equals(extension)
                    ? (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255
                    : Arrays.equals(Arrays.copyOf(bytes, 8), new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
            if (!signature) return false;
            try (var input = javax.imageio.ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = javax.imageio.ImageIO.getImageReaders(input);
                if (!readers.hasNext()) return false;
                var reader = readers.next();
                try {
                    reader.setInput(input);
                    long width = reader.getWidth(0), height = reader.getHeight(0);
                    return width > 0 && height > 0 && width * height <= 40_000_000;
                } finally { reader.dispose(); }
            }
        }
        if ("webp".equals(extension)) {
            return bytes.length >= 20 && Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(bytes, 4, 4)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt()) + 8 == bytes.length
                    && ascii(bytes, 0, 4).equals("RIFF") && ascii(bytes, 8, 4).equals("WEBP")
                    && java.util.List.of("VP8 ", "VP8L", "VP8X").contains(ascii(bytes, 12, 4));
        }
        if ("mp4".equals(extension)) {
            int size = java.nio.ByteBuffer.wrap(bytes, 0, 4).getInt();
            if (size < 16 || size > bytes.length || !ascii(bytes, 4, 4).equals("ftyp")
                    || !java.util.List.of("isom", "iso2", "iso3", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1", "M4V ").contains(ascii(bytes, 8, 4))) return false;
            boolean metadata = false, media = false;
            int offset = size;
            while (offset + 8 <= bytes.length) {
                long atomSize = Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(bytes, offset, 4).getInt());
                int header = atomSize == 1 ? 16 : 8;
                if (offset + header > bytes.length) return false;
                if (atomSize == 1) atomSize = java.nio.ByteBuffer.wrap(bytes, offset + 8, 8).getLong();
                if (atomSize == 0) atomSize = bytes.length - offset;
                if (atomSize < header || atomSize > bytes.length - offset) return false;
                String atom = ascii(bytes, offset + 4, 4);
                metadata |= atom.equals("moov") && atomSize > header;
                media |= atom.equals("mdat") && atomSize > header;
                offset += (int) atomSize;
            }
            return metadata && media && offset == bytes.length;
        }
        if ((bytes[0] & 255) != 0x1a || (bytes[1] & 255) != 0x45 || (bytes[2] & 255) != 0xdf || (bytes[3] & 255) != 0xa3) return false;
        int headerLength = vintLength(bytes[4], 8);
        if (headerLength == 0 || 4 + headerLength >= bytes.length) return false;
        long headerSize = vint(bytes, 4, headerLength, false);
        int offset = 4 + headerLength;
        if (headerSize < 0 || headerSize > 4096 || headerSize > bytes.length - offset - 4) return false;
        int end = offset + (int) headerSize;
        boolean webm = false;
        while (offset < end) {
            int idLength = vintLength(bytes[offset], 4);
            if (idLength == 0 || offset + idLength >= end) return false;
            long id = vint(bytes, offset, idLength, true);
            offset += idLength;
            int sizeLength = vintLength(bytes[offset], 8);
            if (sizeLength == 0 || offset + sizeLength > end) return false;
            long elementSize = vint(bytes, offset, sizeLength, false);
            offset += sizeLength;
            if (elementSize < 0 || elementSize > end - offset) return false;
            if (id == 0x4282) webm = elementSize == 4 && ascii(bytes, offset, 4).equals("webm");
            offset += (int) elementSize;
        }
        return webm && Arrays.equals(Arrays.copyOfRange(bytes, end, end + 4), new byte[]{0x18, 0x53, (byte) 0x80, 0x67});
    }

    private int vintLength(byte first, int maximum) {
        for (int length = 1; length <= maximum; length++) {
            if (((first & 255) & (0x80 >> (length - 1))) != 0) return length;
        }
        return 0;
    }

    private long vint(byte[] bytes, int offset, int length, boolean retainMarker) {
        long value = (bytes[offset] & 255) & (retainMarker ? 255 : (1 << (8 - length)) - 1);
        for (int index = 1; index < length; index++) value = (value << 8) | (bytes[offset + index] & 255);
        return value;
    }

    private String ascii(byte[] bytes, int offset, int length) {
        return new String(bytes, offset, length, StandardCharsets.US_ASCII);
    }
}
