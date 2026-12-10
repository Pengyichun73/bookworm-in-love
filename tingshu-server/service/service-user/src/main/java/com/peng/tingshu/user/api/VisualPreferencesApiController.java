package com.peng.tingshu.user.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user/userInfo/preferences")
public class VisualPreferencesApiController {
    private static final String COLLECTION = "account_visual_preferences";
    private final MongoTemplate mongo;

    public VisualPreferencesApiController(MongoTemplate mongo) { this.mongo = mongo; }

    public record Preferences(Boolean canvasEnabled, Boolean ambientColorEnabled, Boolean reducedMotion) {}
    private record Stored(@Id Long id, boolean canvasEnabled, boolean ambientColorEnabled, boolean reducedMotion) {}

    @GetMapping
    @TingshuLogin
    public Result<Preferences> read() {
        var stored = mongo.findById(AuthContextHolder.getUserId(), Stored.class, COLLECTION);
        return Result.ok(stored == null ? new Preferences(true, true, false)
                : new Preferences(stored.canvasEnabled(), stored.ambientColorEnabled(), stored.reducedMotion()));
    }

    @PutMapping
    @TingshuLogin
    public Result<Preferences> save(@RequestBody JsonNode body) {
        if (body == null || !body.isObject() || !body.path("canvasEnabled").isBoolean()
                || !body.path("ambientColorEnabled").isBoolean() || !body.path("reducedMotion").isBoolean())
            throw new GuiguException(400, "请完整提交三个布尔类型视觉开关");
        var preferences = new Preferences(body.get("canvasEnabled").booleanValue(),
                body.get("ambientColorEnabled").booleanValue(), body.get("reducedMotion").booleanValue());
        mongo.upsert(Query.query(Criteria.where("_id").is(AuthContextHolder.getUserId())),
                new Update().set("canvasEnabled", preferences.canvasEnabled())
                        .set("ambientColorEnabled", preferences.ambientColorEnabled()).set("reducedMotion", preferences.reducedMotion()),
                COLLECTION);
        return Result.ok(preferences);
    }
}
