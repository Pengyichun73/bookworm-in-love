package com.peng.tingshu.common.util;

import lombok.SneakyThrows;
import org.joda.time.DateTime;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;


public class UploadFileUtil {

    /**
     * 文件上传到临时路径
     * @param file
     * @return
     */
    @SneakyThrows
    public static String uploadTempPath(String tempPath, MultipartFile file) {
        if (null == file) return "";
        String date = new DateTime().toString("yyyyMMdd");
        String filePath = new File(tempPath, date).getAbsolutePath();
        File curFlie = new File(filePath);
        if (!curFlie.exists()) {
            curFlie.mkdirs();
        }
        String original = file.getOriginalFilename();
        String suffix = original != null && original.lastIndexOf('.') >= 0
                ? original.substring(original.lastIndexOf('.')).toLowerCase(java.util.Locale.ROOT) : ".tmp";
        if (!suffix.matches("\\.[a-z0-9]{1,8}")) {
            throw new IllegalArgumentException("文件扩展名不正确");
        }
        filePath = filePath + File.separator + java.util.UUID.randomUUID() + suffix;
        file.transferTo(new File(filePath));
        return filePath;
    }

}
