package com.peng.tingshu.user.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.user.mapper.WebUserRoleMapper;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class CreatorCertificationService {
    private static final String COLLECTION = "creator_certification_applications";
    private final MongoTemplate mongo;
    private final WebUserRoleMapper roles;
    private final JdbcTemplate jdbc;

    public CreatorCertificationService(MongoTemplate mongo, WebUserRoleMapper roles, JdbcTemplate jdbc) {
        this.mongo = mongo;
        this.roles = roles;
        this.jdbc = jdbc;
    }

    public record Application(Long revision, String type, String name, String evidenceUrl, String statement, Boolean confirmed) {}
    public record Review(Long revision, String decision, String reason) {}
    public record Event(long actorId, String status, String reason, Instant at) {}
    public record Stored(@Id Long id, long revision, String type, String name, String evidenceUrl,
                         String statement, String status, String reason, Instant updatedAt, List<Event> events) {}

    public Stored own(Long userId) {
        requireActive(userId);
        return mongo.findById(userId, Stored.class, COLLECTION);
    }

    public Stored apply(Long userId, Application application) {
        requireActive(userId);
        validate(application);
        Stored current = mongo.findById(userId, Stored.class, COLLECTION);
        if (current != null && ("pending".equals(current.status()) || "approved".equals(current.status())))
            throw new GuiguException(409, "当前申请待审核或已通过，请先核对记录，不要重复提交");
        if (current != null && current.events().size() >= 100)
            throw new GuiguException(409, "申请变更次数较多，请联系管理员核对记录");
        Instant now = Instant.now();
        Event event = new Event(userId, "pending", "申请人确认资料真实并有权提交", now);
        if (current == null && application.revision() == 0) {
            try {
                return mongo.insert(new Stored(userId, 1, application.type(), application.name().strip(),
                        application.evidenceUrl().strip(), application.statement().strip(), "pending", "", now, List.of(event)), COLLECTION);
            } catch (DuplicateKeyException conflict) { throw conflict(); }
        }
        if (current == null || current.revision() != application.revision()) throw conflict();
        Update update = new Update().set("type", application.type()).set("name", application.name().strip())
                .set("evidenceUrl", application.evidenceUrl().strip()).set("statement", application.statement().strip())
                .set("status", "pending").set("reason", "").set("updatedAt", now).inc("revision", 1).push("events", event);
        return change(userId, application.revision(), current.status(), update);
    }

    public List<Stored> list(Long actorId, long after) {
        requireAdmin(actorId);
        if (after < 0) throw new GuiguException(400, "分页参数无效");
        return mongo.find(Query.query(Criteria.where("_id").gt(after)).with(Sort.by("_id")).limit(30), Stored.class, COLLECTION);
    }

    public Stored review(Long actorId, Long userId, Review review) {
        requireAdmin(actorId);
        if (Objects.equals(actorId, userId)) throw new GuiguException(403, "不能审核自己的认证申请");
        if (review == null || review.revision() == null || review.revision() < 1 || !text(review.reason(), 500)
                || !List.of("approved", "rejected", "revoked").contains(Objects.toString(review.decision(), "")))
            throw new GuiguException(400, "请提供版本、审核决定及核验说明");
        if ("approved".equals(review.decision())) requireActive(userId);
        String previous = "revoked".equals(review.decision()) ? "approved" : "pending";
        Instant now = Instant.now();
        Update update = new Update().set("status", review.decision()).set("reason", review.reason().strip())
                .set("updatedAt", now).inc("revision", 1)
                .push("events", new Event(actorId, review.decision(), review.reason().strip(), now));
        return change(userId, review.revision(), previous, update);
    }

    public Map<String, String> badge(Long userId) {
        requireActive(userId);
        Stored stored = mongo.findById(userId, Stored.class, COLLECTION);
        if (stored == null || !"approved".equals(stored.status())) return Map.of();
        return Map.of("type", stored.type(), "name", stored.name(), "label", "singer".equals(stored.type()) ? "认证歌手" : "官方账号");
    }

    private Stored change(Long userId, long revision, String status, Update update) {
        Stored changed = mongo.findAndModify(Query.query(Criteria.where("_id").is(userId).and("revision").is(revision).and("status").is(status)),
                update, FindAndModifyOptions.options().returnNew(true), Stored.class, COLLECTION);
        if (changed == null) throw conflict();
        return changed;
    }

    private void requireAdmin(Long actorId) {
        var assignedRoles = actorId == null ? null : roles.findRoles(actorId);
        if (assignedRoles == null || !assignedRoles.contains("SUPER_ADMIN"))
            throw new GuiguException(403, "仅超级管理员可以审核认证");
    }

    private void requireActive(Long userId) {
        if (userId == null || userId <= 0 || !Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM user_info WHERE id=? AND status='1' AND is_deleted=0)", Boolean.class, userId)))
            throw new GuiguException(404, "账号不存在或不可用");
    }

    static void validate(Application application) {
        if (application == null || application.revision() == null || application.revision() < 0
                || !List.of("singer", "official").contains(Objects.toString(application.type(), ""))
                || !text(application.name(), 80) || !text(application.statement(), 1000)
                || !Boolean.TRUE.equals(application.confirmed()) || !safeLink(application.evidenceUrl()))
            throw new GuiguException(400, "请填写认证类型、公开名称、HTTPS 证明链接、说明，并确认有权提交；不要提交身份证或密码");
    }

    private static boolean text(String value, int maximum) {
        return value != null && !value.isBlank() && value.length() <= maximum && value.codePoints().noneMatch(Character::isISOControl);
    }

    private static boolean safeLink(String value) {
        if (!text(value, 1000)) return false;
        try {
            URI uri = URI.create(value.strip());
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException invalid) { return false; }
    }

    private GuiguException conflict() { return new GuiguException(409, "认证记录已变化，请刷新核对后再操作"); }
}
