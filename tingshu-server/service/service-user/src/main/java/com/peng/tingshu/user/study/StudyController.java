package com.peng.tingshu.user.study;

import com.fasterxml.jackson.databind.JsonNode;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import org.springframework.dao.DataAccessException;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import static com.peng.tingshu.user.study.StudyCommand.Operation;
import static com.peng.tingshu.user.study.StudyError.*;

@RestController
@StudyEnabled
@RequestMapping("/api/user/study")
public class StudyController {
    private final StudyRequests requests;
    private final StudyProgress progress;
    private final StudyHistory history;
    private final StudySync sync;
    private final StudyLimits limits;
    private final StudyStatistics statistics;

    StudyController(StudyRequests requests, StudyProgress progress, StudyHistory history, StudySync sync,
                    StudyLimits limits, StudyStatistics statistics) {
        this.statistics = statistics;
        this.requests = requests;
        this.progress = progress;
        this.history = history;
        this.sync = sync;
        this.limits = limits;
    }

    private long user() { return AuthContextHolder.getUserId(); }

    @ExceptionHandler(Failure.class)
    public Result<?> failure(Failure failure) { return failure.result(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    public Result<?> invalid() { return INVALID_RANGE.failure().result(); }

    @ExceptionHandler(DataAccessException.class)
    public Result<?> unavailable() { return DEPENDENCY_UNAVAILABLE.failure().result(); }

    @TingshuLogin
    @GetMapping("/progress/{trackId}")
    public Result<?> progress(@PathVariable long trackId) {
        limits.take(user(), "progress-read", 120);
        return Result.ok(progress.read(user(), trackId));
    }

    @TingshuLogin
    @PutMapping("/progress/{trackId}")
    public Result<?> save(@PathVariable long trackId, @RequestBody JsonNode body) {
        return write(Operation.PROGRESS, trackId, null, body);
    }

    @TingshuLogin
    @PostMapping("/attempts")
    public Result<?> attempt(@RequestBody JsonNode body) { return write(Operation.ATTEMPT, null, null, body); }

    @TingshuLogin
    @GetMapping("/attempts")
    public Result<?> attempts(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int size) {
        return Result.ok(history.attempts(user(), cursor, size));
    }

    @TingshuLogin
    @GetMapping("/requests/{requestId}")
    public Result<?> lookup(@PathVariable String requestId) {
        limits.take(user(), "lookup", 120);
        return Result.ok(requests.lookup(user(), requestId));
    }

    @TingshuLogin
    @GetMapping("/reviews")
    public Result<?> reviews(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int size) {
        return Result.ok(history.reviews(user(), cursor, size));
    }

    @TingshuLogin
    @PutMapping("/reviews")
    public Result<?> review(@RequestBody JsonNode body) { return write(Operation.REVIEW, null, null, body); }

    @TingshuLogin
    @DeleteMapping("/reviews/{id}")
    public Result<?> remove(@PathVariable String id, @RequestBody JsonNode body) {
        return write(Operation.REMOVE, null, id, body);
    }

    @TingshuLogin
    @PostMapping("/sync")
    public Result<?> sync(@RequestBody JsonNode body) { return Result.ok(sync.sync(user(), body)); }

    @TingshuLogin
    @DeleteMapping("/records")
    public Result<?> erase(@RequestBody JsonNode body) { return write(Operation.CLEAR, null, null, body); }

    @TingshuLogin
    @GetMapping("/statistics")
    public Result<?> statistics(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        limits.take(user(), "statistics", 30);
        return Result.ok(statistics.statistics(user(), from, to));
    }

    @TingshuLogin
    @GetMapping("/overview")
    public Result<?> overview() {
        limits.take(user(), "statistics", 30);
        return Result.ok(statistics.overview(user()));
    }

    private Result<?> write(Operation operation, Long trackId, String target, JsonNode body) {
        limits.write(user(), operation);
        return Result.ok(requests.write(user(), operation, trackId, target, body, null));
    }
}
