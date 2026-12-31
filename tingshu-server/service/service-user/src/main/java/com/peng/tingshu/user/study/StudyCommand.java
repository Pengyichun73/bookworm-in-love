package com.peng.tingshu.user.study;

import java.util.List;

// 仅允许结构化字段进入受理记录。操作类型与路径目标由服务端确定。
record StudyCommand(String requestId, Long accountEpoch, Long trackEpoch, Long trackId, Long revisionId,
                    Integer cueIndex, Mode mode, Integer startIndex, Integer endIndex, List<Range> completedRanges,
                    Integer repeatCount, Integer intervalMs, Integer completedRepeats, Status status, Long version,
                    Integer scoringVersion, Integer referenceLength, Integer substitutions, Integer deletions,
                    Integer insertions, Boolean answerRevealed, Action action, Scope scope, Boolean confirmed) {
    enum Mode { LISTENING, DICTATION, REPEAT, REVIEW }
    enum Status { IN_PROGRESS, PAUSED, COMPLETED }
    enum Action { FAVORITE, MASTER, REVIEW }
    enum Scope { ACCOUNT, TRACK }
    enum Operation { PROGRESS, ATTEMPT, REVIEW, REMOVE, CLEAR }
    record Range(int startIndex, int endIndex) {}
}
