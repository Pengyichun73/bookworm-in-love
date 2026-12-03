package com.peng.tingshu.album.service;

import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Date;
import java.util.Map;

@Service
public class PlaybackService {

    private final AlbumInfoMapper albumMapper;
    private final TrackInfoMapper trackMapper;
    private final UserInfoFeignClient users;
    private final ContentPermissionService permissions;

    public PlaybackService(AlbumInfoMapper albumMapper, TrackInfoMapper trackMapper,
                           UserInfoFeignClient users, ContentPermissionService permissions) {
        this.albumMapper = albumMapper;
        this.trackMapper = trackMapper;
        this.users = users;
        this.permissions = permissions;
    }

    public Map<String, Object> resolve(Long trackId) {
        TrackInfo track = trackMapper.selectById(trackId);
        AlbumInfo album = track == null ? null : albumMapper.selectById(track.getAlbumId());
        if (album == null || !StringUtils.hasText(track.getMediaUrl())) {
            throw new GuiguException(404, "声音或媒体文件不存在");
        }
        Long viewer = AuthContextHolder.getUserId();
        if (!"1".equals(album.getIsOpen()) || !"1".equals(track.getIsOpen())) {
            permissions.requireOwnerOrAdmin(album.getUserId());
        } else if (!album.getUserId().equals(viewer) && !canListen(album, track, viewer)) {
            throw new GuiguException(403, "当前声音需要会员或购买权限");
        }
        return Map.of("trackId", trackId, "mediaUrl", track.getMediaUrl(), "mediaDuration", track.getMediaDuration());
    }

    private boolean canListen(AlbumInfo album, TrackInfo track, Long viewer) {
        if ("0101".equals(album.getPayType()) || (album.getTracksForFree() != null
                && track.getOrderNum() != null && track.getOrderNum() <= album.getTracksForFree())) {
            return true;
        }
        if (viewer == null) {
            return false;
        }
        if ("0102".equals(album.getPayType())) {
            UserInfoVo user = data(users.getUserInfo(viewer));
            if (Integer.valueOf(1).equals(user.getIsVip()) && user.getVipExpireTime() != null
                    && user.getVipExpireTime().after(new Date())) {
                return true;
            }
        }
        return "0201".equals(album.getPriceType())
                ? data(users.getUserPaidAlbumTrack(viewer, album.getId())).containsKey(track.getId())
                : Boolean.TRUE.equals(data(users.getUserPaidAlbum(viewer, album.getId())));
    }

    private <T> T data(Result<T> result) {
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
            throw new GuiguException(503, "收听权限校验暂不可用");
        }
        return result.getData();
    }
}
