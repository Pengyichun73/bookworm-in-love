package com.peng.tingshu.user.study;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.peng.tingshu.common.result.Result;

enum StudyError {
    INVALID_RANGE(400, "精听参数或选区无效"),
    INVALID_SCORE(400, "听写判分数据无效"),
    PLAYBACK_FORBIDDEN(403, "当前没有播放权限"),
    TRACK_UNAVAILABLE(404, "声音暂不可用"),
    TRANSCRIPT_CHANGED(409, "审核字幕已变化，请重新定位"),
    PROGRESS_CONFLICT(409, "进度已更新，请核对后继续"),
    REQUEST_CONFLICT(409, "请求编号已用于其他操作或内容"),
    RECORDS_CLEARED(409, "学习记录已清除，请重新开始练习"),
    RATE_LIMITED(429, "操作过于频繁，请稍后重试"),
    DEPENDENCY_UNAVAILABLE(503, "精听服务暂不可用，请稍后按原编号核对");

    final int code;
    final String message;

    StudyError(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Detail(StudyError errorType, Long currentRevisionId, Object latestProgress) {}

    Failure failure() { return new Failure(new Detail(this, null, null)); }

    static Failure changed(long revisionId) {
        return new Failure(new Detail(TRANSCRIPT_CHANGED, revisionId, null));
    }

    static Failure conflict(Object latestProgress) {
        return new Failure(new Detail(PROGRESS_CONFLICT, null, latestProgress));
    }

    static final class Failure extends RuntimeException {
        final Detail detail;

        private Failure(Detail detail) {
            super(detail.errorType.message);
            this.detail = detail;
        }

        Result<Detail> result() {
            return Result.build(detail, detail.errorType.code, getMessage());
        }
    }
}
