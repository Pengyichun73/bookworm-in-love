package com.peng.tingshu.album.service;

import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.TrackInfo;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

@Service
public class PlaybackService {

    private final AlbumInfoMapper albumMapper;
    private final TrackInfoMapper trackMapper;
    private final ContentPermissionService permissions;
    private final ListeningAccessService access;
    private final ContentVisualService visuals;

    public PlaybackService(AlbumInfoMapper albumMapper, TrackInfoMapper trackMapper,
                           ContentPermissionService permissions, ListeningAccessService access, ContentVisualService visuals) {
        this.albumMapper = albumMapper;
        this.trackMapper = trackMapper;
        this.permissions = permissions;
        this.access = access;
        this.visuals = visuals;
    }

    public Map<String, Object> resolve(Long trackId) {
        TrackInfo track = trackMapper.selectById(trackId);
        AlbumInfo album = track == null ? null : albumMapper.selectById(track.getAlbumId());
        if (album == null || !StringUtils.hasText(track.getMediaUrl())) {
            throw new GuiguException(404, "声音或媒体文件不存在");
        }
        boolean restricted = !"1".equals(album.getIsOpen()) || !"0301".equals(album.getStatus())
                || !"1".equals(track.getIsOpen()) || !"0501".equals(track.getStatus());
        boolean managerPreview = restricted && permissions.isOwnerOrAdmin(album.getUserId());
        var decision = access.snapshot(album).decide(trackId, track.getOrderNum(), track.getStatus(), track.getIsOpen(), managerPreview);
        if (!decision.playable()) throw new GuiguException(403, decision.label());
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("trackId", trackId);
        result.put("mediaUrl", track.getMediaUrl());
        result.put("mediaDuration", track.getMediaDuration());
        result.put("coverUrl", StringUtils.hasText(track.getCoverUrl()) ? track.getCoverUrl() : album.getCoverUrl());
        visuals.resolve(track, album).putInto(result);
        return result;
    }

}
