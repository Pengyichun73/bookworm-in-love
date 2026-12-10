package com.peng.tingshu.album.service;

import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.album.TrackDetailVo;
import org.springframework.stereotype.Service;

@Service
public class TrackDetailService {
    private final TrackInfoMapper tracks;
    private final AlbumInfoMapper albums;
    private final ContentPermissionService permissions;
    private final ListeningAccessService access;
    private final ContentVisualService visuals;

    public TrackDetailService(TrackInfoMapper tracks, AlbumInfoMapper albums,
                              ContentPermissionService permissions, ListeningAccessService access, ContentVisualService visuals) {
        this.tracks = tracks;
        this.albums = albums;
        this.permissions = permissions;
        this.access = access;
        this.visuals = visuals;
    }

    public TrackDetailVo detail(Long id) {
        if (id == null || id <= 0) throw new GuiguException(400, "声音编号无效");
        var track = tracks.selectById(id);
        if (track == null) throw new GuiguException(404, "声音暂不可用");
        var album = albums.selectById(track.getAlbumId());
        if (album == null) throw new GuiguException(404, "声音暂不可用");
        boolean manager = permissions.isOwnerOrAdmin(album.getUserId());
        boolean published = "1".equals(album.getIsOpen()) && "0301".equals(album.getStatus())
                && "1".equals(track.getIsOpen()) && "0501".equals(track.getStatus());
        if (!published && !manager) throw new GuiguException(404, "声音暂不可用");
        var decision = access.snapshot(album).decide(track.getId(), track.getOrderNum(), track.getStatus(), track.getIsOpen(), manager);
        var visual = visuals.resolve(track, album);
        return new TrackDetailVo(track.getId(), album.getId(), track.getTrackTitle(), track.getTrackIntro(),
                track.getCoverUrl(), album.getAlbumTitle(), album.getCoverUrl(), album.getAlbumIntro(),
                track.getMediaDuration(), track.getOrderNum(), track.getCreateTime(), album.getPayType(),
                album.getPriceType(), decision.playable(), decision.state(), decision.label(),
                visual.themeColor(), visual.stickyColor(), visual.canvasUrl(), visual.canvasType(),
                visual.canvasPosterUrl(), visual.canvasLoopMode());
    }
}
