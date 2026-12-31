package com.peng.tingshu.album.service.impl;

import com.peng.tingshu.album.config.VodConstantProperties;
import com.peng.tingshu.album.service.VodService;
import com.peng.tingshu.album.service.TrackUploadRequestService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.util.UploadFileUtil;
import com.peng.tingshu.vo.album.TrackMediaInfoVo;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicSessionCredentials;
import com.qcloud.cos.http.HttpProtocol;
import com.qcloud.cos.model.ObjectMetadata;
import com.qcloud.cos.model.PutObjectRequest;
import com.qcloud.cos.region.Region;
import com.tencentcloudapi.common.Credential;
import com.tencentcloudapi.common.exception.TencentCloudSDKException;
import com.tencentcloudapi.vod.v20180717.VodClient;
import com.tencentcloudapi.vod.v20180717.models.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;
import java.util.Base64;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.io.InputStream;


@Service
@Slf4j
public class VodServiceImpl implements VodService {

    @Autowired
    private VodConstantProperties vodConstantProperties;

    @Autowired
    private org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

    @Autowired
    private TrackUploadRequestService uploadRequests;

    @Override
    public Map<String, Object> uploadTrack(MultipartFile file, String requestId) {
        Long subAppId = vodConstantProperties.requireSubAppId();
        String filename = file == null ? null : file.getOriginalFilename();
        if (file == null || file.isEmpty() || filename == null
                || !filename.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(mp3|m4a|wav|ogg|flac|aac)$")) {
            throw new GuiguException(400, "请选择有效的音频文件");
        }
        if (file.getSize() > 50L * 1024 * 1024) {
            throw new GuiguException(400, "音频文件不能超过 50 MB");
        }

        uploadRequests.begin(requestId);
        String mediaFileUrl = null;
        boolean commitStarted = false;
        try {
            mediaFileUrl = UploadFileUtil.uploadTempPath(vodConstantProperties.getTempPath(), file);
            VodClient vodClient = new VodClient(new Credential(vodConstantProperties.getSecretId(),
                    vodConstantProperties.getSecretKey()), vodConstantProperties.getRegion());
            String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
            ApplyUploadRequest request = new ApplyUploadRequest();
            request.setSubAppId(subAppId);
            request.setMediaType(extension);
            request.setStorageRegion(vodConstantProperties.getRegion());
            ApplyUploadResponse upload = vodClient.ApplyUpload(request);
            ClientConfig clientConfig = new ClientConfig(new Region(upload.getStorageRegion()));
            clientConfig.setHttpProtocol(HttpProtocol.https);
            COSClient cosClient = new COSClient(new BasicSessionCredentials(upload.getTempCertificate().getSecretId(),
                    upload.getTempCertificate().getSecretKey(), upload.getTempCertificate().getToken()), clientConfig);
            try {
                MessageDigest digest = MessageDigest.getInstance("MD5");
                try (InputStream input = Files.newInputStream(Path.of(mediaFileUrl))) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
                }
                ObjectMetadata metadata = new ObjectMetadata();
                metadata.setContentMD5(Base64.getEncoder().encodeToString(digest.digest()));
                metadata.setContentType(switch (extension) {
                    case "mp3" -> "audio/mpeg";
                    case "m4a" -> "audio/mp4";
                    case "wav" -> "audio/wav";
                    case "ogg" -> "audio/ogg";
                    case "flac" -> "audio/flac";
                    default -> "audio/aac";
                });
                PutObjectRequest object = new PutObjectRequest(upload.getStorageBucket(),
                        upload.getMediaStoragePath(), Path.of(mediaFileUrl).toFile());
                object.setMetadata(metadata);
                cosClient.putObject(object);
            } finally {
                cosClient.shutdown();
            }
            CommitUploadRequest commit = new CommitUploadRequest();
            commit.setSubAppId(subAppId);
            commit.setVodSessionKey(upload.getVodSessionKey());
            commitStarted = true;
            CommitUploadResponse response = vodClient.CommitUpload(commit);
            uploadRequests.uploaded(requestId, response.getFileId());
            log.info("Upload FileId = {}", response.getFileId());

            HashMap<String, Object> map = new HashMap<>();
            if (requestId != null) map.put("requestId", requestId);
            map.put("mediaFileId", response.getFileId());
            map.put("mediaUrl", response.getMediaUrl());
            redisTemplate.opsForValue().set("vod:upload:owner:" + response.getFileId(),
                    String.valueOf(com.peng.tingshu.common.util.AuthContextHolder.getUserId()),
                    java.time.Duration.ofHours(24));
            return map;
        } catch (Exception e) {
            log.error("上传音频文件到VOD失败，异常类型：{}", e.getClass().getSimpleName());
            if (!commitStarted) uploadRequests.failedBeforeCommit(requestId);
            else if (requestId != null) throw new GuiguException(503, "上传结果未确认，请按原请求核对，避免重复上传");
            throw new GuiguException(201, "上传音频文件到vod失败");
        } finally {
            try {
                if (mediaFileUrl != null) java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(mediaFileUrl));
            } catch (java.io.IOException exception) {
                log.warn("VOD 临时文件清理失败");
            }
        }
    }

    @Override
    public TrackMediaInfoVo getMediaInfo(String mediaFileId) {
        Long subAppId = vodConstantProperties.requireSubAppId();
        try {

            // 1.创建实例认证对象
            Credential cred = new Credential(vodConstantProperties.getSecretId(), vodConstantProperties.getSecretKey());

            // 2.创建查询媒体信息的vod客户端对象
            VodClient client = new VodClient(cred, vodConstantProperties.getRegion());

            // 3.创建Request对象
            DescribeMediaInfosRequest req = new DescribeMediaInfosRequest();
            String[] fileIds1 = {mediaFileId};
            req.setFileIds(fileIds1);
            req.setSubAppId(subAppId);
            // 4.发起请求 并且得到响应对象
            DescribeMediaInfosResponse resp = client.DescribeMediaInfos(req);
            // 输出json格式的字符串回包

            MediaInfo[] mediaInfoSet = resp.getMediaInfoSet();
            if (mediaInfoSet != null && mediaInfoSet.length != 0) {
                MediaInfo mediaInfo = mediaInfoSet[0];

                MediaBasicInfo basicInfo = mediaInfo.getBasicInfo();
                MediaMetaData metaData = mediaInfo.getMetaData();

                TrackMediaInfoVo trackMediaInfoVo = new TrackMediaInfoVo();
                trackMediaInfoVo.setSize(metaData.getSize());
                trackMediaInfoVo.setDuration(metaData.getAudioDuration());
                trackMediaInfoVo.setMediaUrl(basicInfo.getMediaUrl());
                trackMediaInfoVo.setType(basicInfo.getType());
                return trackMediaInfoVo;
            }
        } catch (TencentCloudSDKException e) {
            log.error("查询媒体信息失败：{}", e.getMessage());
        }
        return null;
    }

    @Override
    public void removeMediaFile(String mediaFileId) {
        Long subAppId = vodConstantProperties.requireSubAppId();
        try {
            // 1.创建实例认证对象
            Credential cred = new Credential(vodConstantProperties.getSecretId(), vodConstantProperties.getSecretKey());

            // 2.创建删除媒体信息的vod客户端对象
            VodClient client = new VodClient(cred, vodConstantProperties.getRegion());
            // 3.创建删除对象
            DeleteMediaRequest req = new DeleteMediaRequest();
            req.setFileId(mediaFileId);
            req.setSubAppId(subAppId);
            // 4.发起请求 并且得到响应对象
            DeleteMediaResponse resp = client.DeleteMedia(req);
            // 输出json格式的字符串回包
        } catch (TencentCloudSDKException e) {
            log.error("删除媒体信息失败：{}", e.getMessage());
            throw new GuiguException(201, "删除媒体信息失败");
        }
    }
}
