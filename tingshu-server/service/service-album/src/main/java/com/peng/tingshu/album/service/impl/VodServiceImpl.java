package com.peng.tingshu.album.service.impl;

import com.peng.tingshu.album.config.VodConstantProperties;
import com.peng.tingshu.album.service.VodService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.util.MD5;
import com.peng.tingshu.common.util.UploadFileUtil;
import com.peng.tingshu.vo.album.TrackMediaInfoVo;
import com.qcloud.vod.VodUploadClient;
import com.qcloud.vod.model.VodUploadRequest;
import com.qcloud.vod.model.VodUploadResponse;
import com.tencentcloudapi.common.AbstractModel;
import com.tencentcloudapi.common.Credential;
import com.tencentcloudapi.common.exception.TencentCloudSDKException;
import com.tencentcloudapi.vod.v20180717.VodClient;
import com.tencentcloudapi.vod.v20180717.models.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;


@Service
@Slf4j
public class VodServiceImpl implements VodService {

    @Autowired
    private VodConstantProperties vodConstantProperties;

    @Override
    public Map<String, Object> uploadTrack(MultipartFile file) {


        // 1.构建vod的客户端对象
        VodUploadClient vodClient = new VodUploadClient(vodConstantProperties.getSecretId(), vodConstantProperties.getSecretKey());


        // 过渡获取到文件在磁盘上的完整路径
        String mediaFileUrl = UploadFileUtil.uploadTempPath(vodConstantProperties.getTempPath(), file);

        // 2.构建上传请求对象
        VodUploadRequest request = new VodUploadRequest();
        request.setMediaFilePath(mediaFileUrl);
        request.setSubAppId(Long.parseLong(vodConstantProperties.getAppId()));
        request.setStorageRegion(vodConstantProperties.getRegion());
        request.setConcurrentUploadNumber(5); // 5个线程并发上传

        // 3.开始上传
        try {
            VodUploadResponse response = vodClient.upload(vodConstantProperties.getRegion(), request);
            //vod会防止id相同自动分配一个FileId，注意FileId是vod提供的，而不是我们提供的
            log.info("Upload FileId = {}", response.getFileId());

            HashMap<String, Object> map = new HashMap<>();
            map.put("mediaFileId", response.getFileId());
            map.put("mediaUrl", response.getMediaUrl());
            return map;
        } catch (Exception e) {
            // 业务方进行异常处理
            log.error("上传音频文件到vod中失败：{}", e.getMessage());
            throw new GuiguException(201, "上传音频文件到vod失败");
        }
    }

    @Override
    public TrackMediaInfoVo getMediaInfo(String mediaFileId) {

        try {

            // 1.创建实例认证对象
            Credential cred = new Credential(vodConstantProperties.getSecretId(), vodConstantProperties.getSecretKey());

            // 2.创建查询媒体信息的vod客户端对象
            VodClient client = new VodClient(cred, vodConstantProperties.getRegion());

            // 3.创建Request对象
            DescribeMediaInfosRequest req = new DescribeMediaInfosRequest();
            String[] fileIds1 = {mediaFileId};
            req.setFileIds(fileIds1);
            // 4.发起请求 并且得到响应对象
            DescribeMediaInfosResponse resp = client.DescribeMediaInfos(req);
            // 输出json格式的字符串回包
            System.out.println(AbstractModel.toJsonString(resp));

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
        try {
            // 1.创建实例认证对象
            Credential cred = new Credential(vodConstantProperties.getSecretId(), vodConstantProperties.getSecretKey());

            // 2.创建删除媒体信息的vod客户端对象
            VodClient client = new VodClient(cred, vodConstantProperties.getRegion());
            // 3.创建删除对象
            DeleteMediaRequest req = new DeleteMediaRequest();
            req.setFileId(mediaFileId);
            // 4.发起请求 并且得到响应对象
            DeleteMediaResponse resp = client.DeleteMedia(req);
            // 输出json格式的字符串回包
            System.out.println(AbstractModel.toJsonString(resp));
        } catch (TencentCloudSDKException e) {
            log.error("删除媒体信息失败：{}", e.getMessage());
            throw new GuiguException(201, "删除媒体信息失败");
        }
    }
}
