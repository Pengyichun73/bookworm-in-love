package com.peng.tingshu.album.service;

import com.peng.tingshu.vo.album.PublicSongMatch;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PublicSongLookup {
    private static final String PUBLIC = """
            FROM track_info t JOIN album_info a ON a.id=t.album_id
            """;
    private static final String VISIBLE = """
            WHERE t.is_deleted=0 AND a.is_deleted=0 AND t.is_open='1' AND a.is_open='1'
              AND t.status='0501' AND a.status='0301'
            """;
    private static final String TRACK_NAME = "COALESCE(NULLIF(t.track_name,''),TRIM(SUBSTRING_INDEX(t.track_title,' — ',1)))";
    private static final String LEGACY_CREDIT = "CASE WHEN LOCATE(' — ',t.track_title)>0 THEN TRIM(SUBSTRING_INDEX(t.track_title,' — ',-1)) END";
    static final String CREDIT = "COALESCE((SELECT GROUP_CONCAT(DISTINCT tp.performer_name ORDER BY tp.sort_no,tp.id SEPARATOR ' / ')"
            + " FROM track_performer tp WHERE tp.track_id=t.id AND tp.is_deleted=0)," + LEGACY_CREDIT + ")";
    private static final String LYRIC_JOIN = """
            JOIN track_transcript_publication p ON p.track_id=t.id
            JOIN track_transcript_revision r ON r.id=p.revision_id AND r.track_id=t.id
              AND r.status='approved' AND r.media_file_id=t.media_file_id
            JOIN JSON_TABLE(r.cues_json,'$[*]' COLUMNS(
              line_text VARCHAR(1000) PATH '$.text', start_ms BIGINT PATH '$.startMs', end_ms BIGINT PATH '$.endMs'
            )) cue ON TRUE
            """;

    private final JdbcTemplate jdbc;

    public PublicSongLookup(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<PublicSongMatch> find(String mode, String term, long trackId) {
        return find(mode, term, trackId, null);
    }

    public List<PublicSongMatch> find(String mode, String term, long trackId, String albumTitle) {
        if (term == null || term.length() > 200 || (term.isBlank() && !"performer".equals(mode))) return List.of();
        boolean scoped = "albumTitle".equals(mode);
        if (scoped && (albumTitle == null || albumTitle.isBlank() || albumTitle.length() > 80)) return List.of();
        String filter;
        Object value = term;
        boolean lyric = "lyric".equals(mode);
        switch (mode) {
            case "performer" -> {
                if (trackId <= 0) return List.of();
                filter = " AND t.id=?";
                value = trackId;
            }
            case "count" -> filter = " AND t.track_title NOT LIKE '演示片段 %' AND ("
                    + "EXISTS(SELECT 1 FROM track_performer tp WHERE tp.track_id=t.id AND tp.is_deleted=0 AND tp.performer_normalized=LOWER(REPLACE(?,' ','')))"
                    + " OR (NOT EXISTS(SELECT 1 FROM track_performer tp WHERE tp.track_id=t.id AND tp.is_deleted=0)"
                    + " AND LOCATE(CONCAT('/',REPLACE(?,' ',''),'/'),CONCAT('/',REPLACE(" + LEGACY_CREDIT + ",' ',''),'/'))>0))";
            case "title", "albumTitle" -> filter = " AND (REPLACE(" + TRACK_NAME + ",' ','')=REPLACE(?,' ','')"
                    + " OR REPLACE(SUBSTRING_INDEX(t.track_title,' — ',1),' ','')=REPLACE(?,' ','')"
                    + " OR REPLACE(t.track_title,' ','')=REPLACE(?,' ',''))";
            case "lyric" -> {
                if (term.length() < 2) return List.of();
                filter = " AND a.pay_type='0101' AND t.track_title NOT LIKE '演示片段 %'"
                        + " AND NOT (COALESCE(r.source_name,'') LIKE '%演示%' AND cue.line_text='嘟嘟嘟嘟')"
                        + " AND LOCATE(?,cue.line_text)>0";
            }
            default -> { return List.of(); }
        }
        String albumFilter = scoped ? " AND a.album_title=?" : "";
        String timing = lyric ? "r.id revision_id,cue.start_ms,cue.end_ms" : "NULL revision_id,NULL start_ms,NULL end_ms";
        String columns = "SELECT t.id,t.album_id,t.track_title," + TRACK_NAME + " song_name," + CREDIT + " performer,";
        String matches = columns + timing + (lyric
                ? ",ROW_NUMBER() OVER(PARTITION BY t.id ORDER BY cue.start_ms,cue.end_ms) occurrence " : " ")
                + PUBLIC + (lyric ? LYRIC_JOIN : "") + VISIBLE + filter + albumFilter;
        // 只有统计按同名同署名合并。查询版本时保留每个声音，字幕只合并同一声音的重复命中。
        boolean count = "count".equals(mode);
        if (count) matches = "SELECT s.*,ROW_NUMBER() OVER(PARTITION BY song_name,performer ORDER BY id) occurrence FROM ("
                + matches + ") s";
        boolean title = scoped || "title".equals(mode);
        String sql = "SELECT m.*,COUNT(*) OVER() total FROM (" + matches + ") m"
                + (lyric || count ? " WHERE occurrence=1" : "")
                + (title ? " ORDER BY (track_title=?) DESC,CHAR_LENGTH(song_name),track_title,id" : " ORDER BY id") + " LIMIT 8";
        Object[] parameters = scoped ? new Object[]{value,value,value,albumTitle,value}
                : title ? new Object[]{value,value,value,value}
                : count ? new Object[]{value,value} : new Object[]{value};
        List<PublicSongMatch> exact = query(sql, parameters);
        if (!exact.isEmpty() || !title || term.strip().length() < 2) return exact;
        String escaped = term.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        String candidates = columns + timing + ",COUNT(*) OVER() total " + PUBLIC + VISIBLE
                + " AND t.track_title NOT LIKE '演示片段 %' AND " + TRACK_NAME + " LIKE ? ESCAPE '!'" + albumFilter
                + " ORDER BY LOCATE(?,song_name),CHAR_LENGTH(song_name),t.track_title,t.id LIMIT 8";
        return query(candidates, scoped ? new Object[]{"%" + escaped + "%", albumTitle, term.strip()}
                : new Object[]{"%" + escaped + "%", term.strip()});
    }

    private List<PublicSongMatch> query(String sql, Object[] parameters) {
        return jdbc.query(sql, (row, index) -> new PublicSongMatch(row.getLong("id"),row.getLong("album_id"),
                row.getString("track_title"),row.getString("performer"),row.getLong("total"),
                row.getObject("revision_id",Long.class),row.getObject("start_ms",Long.class),row.getObject("end_ms",Long.class)),
                parameters);
    }
}
