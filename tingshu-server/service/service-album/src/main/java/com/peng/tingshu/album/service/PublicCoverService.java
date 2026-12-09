package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.minio.config.MinioProperties;
import com.peng.tingshu.vo.album.BatchCoverQuery;
import com.peng.tingshu.vo.album.BatchCoverResult;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class PublicCoverService {
    private static final int LIMIT = 50;
    private static final String PUBLIC_ALBUM = "a.is_deleted=0 AND a.is_open='1' AND a.status='0301'";
    private static final Pattern OBJECT = Pattern.compile("[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*\\.(?i:png|jpe?g|gif|webp)");
    private final NamedParameterJdbcTemplate jdbc;
    private final MinioProperties minio;

    @Transactional(readOnly = true)
    public BatchCoverResult lookup(BatchCoverQuery query) {
        if (query == null) throw new GuiguException(400, "缺少封面查询参数");
        List<Long> albums = query.albumIds() == null ? List.of() : query.albumIds();
        List<Long> tracks = query.trackIds() == null ? List.of() : query.trackIds();
        if ((long) albums.size() + tracks.size() > LIMIT) throw new GuiguException(400, "单次最多查询50个封面");
        validate(albums);
        validate(tracks);
        Map<Long, String> albumCovers = new LinkedHashMap<>();
        Map<Long, BatchCoverResult.TrackCover> trackCovers = new LinkedHashMap<>();
        if (!albums.isEmpty()) {
            jdbc.query("SELECT a.id,a.cover_url FROM album_info a WHERE " + PUBLIC_ALBUM + " AND a.id IN (:ids)",
                    Map.of("ids", albums.stream().distinct().toList()), row -> {
                        albumCovers.put(row.getLong("id"), normalize(row.getString("cover_url")));
                    });
        }
        if (!tracks.isEmpty()) {
            jdbc.query("SELECT t.id,t.album_id,t.cover_url,a.cover_url AS parent_cover FROM track_info t "
                            + "JOIN album_info a ON a.id=t.album_id WHERE " + PUBLIC_ALBUM
                            + " AND t.is_deleted=0 AND t.is_open='1' AND t.status='0501' AND t.id IN (:ids)",
                    Map.of("ids", tracks.stream().distinct().toList()), row -> {
                        String own = row.getString("cover_url");
                        boolean inherited = own == null || own.isBlank();
                        String parentCover = normalize(row.getString("parent_cover"));
                        albumCovers.put(row.getLong("album_id"), parentCover);
                        String cover = inherited ? parentCover : normalize(own);
                        trackCovers.put(row.getLong("id"), new BatchCoverResult.TrackCover(row.getLong("album_id"), cover, inherited));
                    });
        }
        return new BatchCoverResult(albumCovers, trackCovers);
    }

    private void validate(List<Long> ids) {
        if (ids.stream().anyMatch(id -> id == null || id <= 0)) throw new GuiguException(400, "作品编号必须为正整数");
    }

    private String normalize(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.strip();
        String media = "/media/" + minio.getBucketName() + "/";
        String bucket = "/" + minio.getBucketName() + "/";
        for (String prefix : List.of(media, minio.getObjectBaseUrl() + bucket,
                minio.getEndpointUrl().replaceAll("/+$", "") + bucket,
                "https://listen-api.takagihub.online" + media, "http://192.168.37.130:9000" + bucket,
                "http://127.0.0.1:19000" + bucket)) {
            if (value.startsWith(prefix)) {
                String object = value.substring(prefix.length());
                return OBJECT.matcher(object).matches() ? media + object : null;
            }
        }
        try {
            URI external = URI.create(value);
            if ("https".equals(external.getScheme()) && "imagev2.xmcdn.com".equalsIgnoreCase(external.getRawAuthority())
                    && external.getRawQuery() == null && external.getRawFragment() == null) return value;
        } catch (IllegalArgumentException ignored) {}
        return null;
    }
}
