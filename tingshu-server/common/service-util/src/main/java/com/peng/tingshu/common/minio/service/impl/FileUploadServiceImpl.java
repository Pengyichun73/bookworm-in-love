package com.peng.tingshu.common.minio.service.impl;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.minio.config.MinioProperties;
import com.peng.tingshu.common.minio.service.FileUploadService;
import com.peng.tingshu.common.util.MD5;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.StatObjectArgs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Base64;


@Slf4j
public class FileUploadServiceImpl implements FileUploadService {

    @Autowired
    private MinioProperties minioProperties;

    @Autowired
    private MinioClient minioClient;

    @Override
    public String fileUploadService(MultipartFile file) {

        //  byte[] = {'a','b','12','96'}
        //  byte[] = {'a','b','12','96'}
        String objectKey = "";
        String originalFilename = file.getOriginalFilename();
        try {
            //通过bytes数组进行md5加密，获取唯一的图片标识
            byte[] bytes = file.getBytes();
            String fileContent = Base64.getEncoder().encodeToString(bytes);
            String prefix = MD5.encrypt(fileContent);
            //提取后缀名 .jpg .png
            String suffix = originalFilename.substring(originalFilename.lastIndexOf("."), originalFilename.length());
            // md5加密 + 后缀名.jpg.png
            objectKey = prefix + suffix;
            // 1.检查该上传的文件是否在minio中
            StatObjectArgs.Builder builder = StatObjectArgs.builder();
            StatObjectArgs statObjectArgs = builder
                    .bucket(minioProperties.getBucketName())
                    .object(objectKey)
                    .build();
            minioClient.statObject(statObjectArgs);
            // 2. minio有 则直接返回
            return minioProperties.getObjectBaseUrl() + "/" + minioProperties.getBucketName() + "/" + objectKey;
        } catch (IOException e) {
            log.error("上传的文件不存在原因：{}", e.getMessage());
            throw new GuiguException(201, "该文件不存在");
        } catch (Exception e) {

            // 3.minio没有 可以上传
            log.info("该文件在桶中不存在，可以上传到minio中");
            try {
                // 4.将文件上传到桶中
                PutObjectArgs.Builder putObjectArgsBuilder = PutObjectArgs.builder();
                PutObjectArgs putObjectArgs = putObjectArgsBuilder
                        .bucket(minioProperties.getBucketName())
                        .object(objectKey)
                        .contentType(file.getContentType() == null ? "application/octet-stream" : file.getContentType())
                        .stream(file.getInputStream(), file.getSize(), -1)
                        .build();
                minioClient.putObject(putObjectArgs);
                log.info("上传文件到minio成功");
                // 5.将图片地址返回
                return minioProperties.getObjectBaseUrl() + "/" + minioProperties.getBucketName() + "/" + objectKey;
            } catch (Exception subE) {
                log.error("上传文件到minio中失败：{}", subE.getMessage());
                throw new GuiguException(201, "上传文件到minio中失败");
            }
        }
    }
}
