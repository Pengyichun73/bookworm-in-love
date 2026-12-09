package com.peng.tingshu.user.service;

import com.peng.tingshu.common.execption.GuiguException;
import java.util.HashSet;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

@Service
public class BookshelfService {
    private static final String COLLECTION = "account_bookshelves";
    private final MongoTemplate mongo;

    public BookshelfService(MongoTemplate mongo) { this.mongo = mongo; }

    public record Item(String kind, String id, String albumId, String title, String creator, String cover) {}
    public record Shelf(String id, String name, long updatedAt, List<Item> items) {}
    public record Change(Long revision, List<Shelf> playlists, String importKey) {}
    public record Snapshot(long revision, List<Shelf> playlists, List<String> imports) {}
    private record Stored(@Id Long id, long revision, List<Shelf> playlists, List<String> imports) {
        Snapshot snapshot() { return new Snapshot(revision, playlists, imports); }
    }

    public Snapshot read(Long userId) {
        var document = mongo.findById(userId, Stored.class, COLLECTION);
        return document == null ? new Snapshot(0, List.of(), List.of()) : document.snapshot();
    }

    public Snapshot save(Long userId, Change change) {
        if (change == null || change.revision() == null || change.revision() < 0 || change.playlists() == null
                || change.playlists().size() > 150 || change.importKey() != null && !change.importKey().matches("[a-f0-9-]{36}")) throw invalid();
        var ids = new HashSet<String>();
        int count = 0;
        for (var shelf : change.playlists()) {
            if (shelf == null || shelf.id() == null || !shelf.id().matches("[A-Za-z0-9_-]{1,80}") || !ids.add(shelf.id())
                    || !text(shelf.name(), 60) || shelf.items() == null || shelf.updatedAt() < 0) throw invalid();
            count += shelf.items().size();
            if (count > 2000) throw invalid();
            var keys = new HashSet<String>();
            for (var item : shelf.items()) {
                if (item == null || !("track".equals(item.kind()) || "album".equals(item.kind())) || !contentId(item.id())
                        || !contentId(item.albumId()) || "album".equals(item.kind()) && !item.id().equals(item.albumId())
                        || !keys.add(item.kind() + ":" + item.id()) || !text(item.title(), 512) || item.creator() == null
                        || item.creator().length() > 256 || !safeCover(item.cover())) throw invalid();
            }
        }
        if (change.revision() == 0) {
            try {
                var doc = new Stored(userId, 1, change.playlists(), change.importKey() == null ? List.of() : List.of(change.importKey()));
                return mongo.insert(doc, COLLECTION).snapshot();
            } catch (DuplicateKeyException concurrentInsert) { throw conflict(); }
        }
        var criteria = Criteria.where("_id").is(userId).and("revision").is(change.revision());
        var update = new Update().set("playlists", change.playlists()).inc("revision", 1);
        if (change.importKey() != null) {
            criteria.and("imports").ne(change.importKey());
            update.addToSet("imports", change.importKey());
        }
        var doc = mongo.findAndModify(Query.query(criteria), update, FindAndModifyOptions.options().returnNew(true), Stored.class, COLLECTION);
        if (doc == null) throw conflict();
        return doc.snapshot();
    }

    private boolean contentId(String value) { return value != null && value.matches("[A-Za-z0-9_-]{1,80}"); }
    private boolean safeCover(String value) {
        return value != null && value.length() <= 2048 && (value.isEmpty()
                || value.matches("(?i)/media/tingshu/(?:[\\w-]+/)*[\\w-]+\\.(png|jpe?g|gif|webp)")
                || value.matches("https://imagev2\\.xmcdn\\.com/[^?#\\\\\\s]*"));
    }
    private boolean text(String value, int max) { return value != null && !value.isBlank() && value.length() <= max; }
    private GuiguException invalid() { return new GuiguException(400, "书架数据无效或超过容量（150 个书架、2000 条收录）"); }
    private GuiguException conflict() { return new GuiguException(409, "书架已在其他设备更新或导入，请重新读取后核对"); }
}
