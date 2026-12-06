package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.ListeningActivityService;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/user/listening")
public class ListeningActivityApiController {
    private final ListeningActivityService activity;
    public ListeningActivityApiController(ListeningActivityService activity) { this.activity = activity; }
    @PostMapping("/events")
    @TingshuLogin
    public Result<Map<String, Object>> events(@RequestBody ListeningActivityService.Batch batch) { return Result.ok(activity.ingest(AuthContextHolder.getUserId(), batch)); }
    @GetMapping("/statistics")
    @TingshuLogin
    public Result<Map<String, Object>> statistics(@RequestParam String from, @RequestParam String to) {
        try { return Result.ok(activity.statistics(AuthContextHolder.getUserId(), LocalDate.parse(from), LocalDate.parse(to))); }
        catch (java.time.format.DateTimeParseException failure) { throw new com.peng.tingshu.common.execption.GuiguException(400, "统计日期格式应为 YYYY-MM-DD"); }
    }
    @DeleteMapping("/statistics")
    @TingshuLogin
    @AuditLog(action = "LISTENING_STATISTICS_ERASE", resourceType = "listening_statistics")
    public Result<Void> erase() { activity.erase(AuthContextHolder.getUserId()); return Result.ok(); }
}
