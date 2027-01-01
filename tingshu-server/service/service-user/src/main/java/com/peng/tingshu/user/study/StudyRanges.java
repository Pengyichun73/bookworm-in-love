package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;

final class StudyRanges {
    private StudyRanges() {}

    // 累计进度可能包含昨天已完成的句子。先求差集并随请求持久化，恢复时不能再从更新后的进度求差。
    static List<Range> added(List<Range> existing, List<Range> incoming) {
        var bits = new BitSet();
        for (Range r : incoming) bits.set(r.startIndex(), r.endIndex() + 1);
        for (Range r : existing) bits.clear(r.startIndex(), r.endIndex() + 1);
        var result = new ArrayList<Range>();
        for (int start = bits.nextSetBit(0); start >= 0; ) {
            int end = bits.nextClearBit(start);
            result.add(new Range(start, end - 1));
            start = bits.nextSetBit(end);
        }
        return result;
    }

    static void check(Integer start, Integer end, int size) {
        if (start == null || end == null || start < 0 || end < start || end >= size) throw INVALID_RANGE.failure();
    }

    static List<Range> union(List<Range> existing, List<Range> added) {
        var sorted = new ArrayList<>(existing);
        sorted.addAll(added);
        sorted.sort(Comparator.comparingInt(Range::startIndex));
        var merged = new ArrayList<Range>();
        for (Range range : sorted) {
            if (merged.isEmpty() || range.startIndex() > merged.getLast().endIndex() + 1) {
                merged.add(range);
            } else {
                Range last = merged.removeLast();
                merged.add(new Range(last.startIndex(), Math.max(last.endIndex(), range.endIndex())));
            }
        }
        return List.copyOf(merged);
    }
}
