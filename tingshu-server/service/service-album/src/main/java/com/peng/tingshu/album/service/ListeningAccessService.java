package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.Objects;
import java.util.Set;

@Service
public class ListeningAccessService {
    private final UserInfoFeignClient users;

    public ListeningAccessService(UserInfoFeignClient users) {
        this.users = users;
    }

    public AccessSnapshot snapshot(AlbumInfo album) {
        Long viewer = AuthContextHolder.getUserId();
        boolean owner = viewer != null && Objects.equals(album.getUserId(), viewer);
        boolean vip = false;
        boolean purchasedAlbum = false;
        Set<Long> purchasedTracks = Set.of();
        if (viewer != null && !owner && !"0101".equals(album.getPayType())) {
            if ("0102".equals(album.getPayType())) {
                var user = data(users.getUserInfo(viewer));
                vip = Integer.valueOf(1).equals(user.getIsVip()) && user.getVipExpireTime() != null
                        && user.getVipExpireTime().after(new Date());
            }
            if (!vip) {
                purchasedAlbum = Boolean.TRUE.equals(data(users.getUserPaidAlbum(viewer, album.getId())));
                if (!purchasedAlbum && "0201".equals(album.getPriceType())) {
                    purchasedTracks = Set.copyOf(data(users.getUserPaidAlbumTrack(viewer, album.getId())).keySet());
                }
            }
        }
        return new AccessSnapshot(album, owner, vip, purchasedAlbum, purchasedTracks);
    }

    private <T> T data(Result<T> result) {
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
            throw new GuiguException(503, "收听权限校验暂不可用");
        }
        return result.getData();
    }

    public record Decision(boolean playable, String state, String label) {}

    public record AccessSnapshot(AlbumInfo album, boolean owner, boolean vip, boolean purchasedAlbum,
                                 Set<Long> purchasedTracks) {
        public Decision decide(Long trackId, Integer orderNum, String status, String isOpen, boolean managerPreview) {
            boolean published = "0301".equals(album.getStatus()) && "1".equals(album.getIsOpen())
                    && "0501".equals(status) && "1".equals(isOpen);
            if (!published) {
                return managerPreview || owner ? new Decision(true, "OWNER_PREVIEW", "管理预览 · 未公开或审核未通过")
                        : new Decision(false, "UNAVAILABLE", "内容暂不可用");
            }
            if (owner) return new Decision(true, "OWNER_PREVIEW", "创作者预览");
            if ("0101".equals(album.getPayType())) return new Decision(true, "FREE", "免费");
            if (orderNum != null && orderNum > 0 && album.getTracksForFree() != null
                    && orderNum <= album.getTracksForFree()) return new Decision(true, "PREVIEW", "免费试听");
            if (purchasedAlbum || purchasedTracks.contains(trackId)) return new Decision(true, "PURCHASED", "已购买");
            if ("0102".equals(album.getPayType()) && vip) return new Decision(true, "VIP_FREE", "VIP 免费");
            if ("0102".equals(album.getPayType())) return new Decision(false, "VIP_REQUIRED", "VIP 免费 · 也可余额购买");
            return new Decision(false, "PURCHASE_REQUIRED", "0201".equals(album.getPriceType()) ? "单曲付费" : "专辑付费");
        }
    }
}
