package com.peng.tingshu.common.minio.service;

import org.springframework.web.multipart.MultipartFile;

/**
 * Author:huzhongkui
 * Date: 2025-03-12 星期三 11:41:38
 * Description:
 */
public interface FileUploadService {

    /**
     * 图片文件的上传
     * @param file
     * @return
     */
    String fileUploadService(MultipartFile file);
}
