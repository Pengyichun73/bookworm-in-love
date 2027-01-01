package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;
import java.text.Normalizer;
import java.math.BigDecimal;
import java.math.RoundingMode;

final class StudyScoring {
    private StudyScoring() {}

    // 只折叠宽度变体，不对带圈数字、连字或普通符号做全局兼容归一化。
    static int length(String text) {
        String normalized = WIDTH.matcher(text).replaceAll(match -> java.util.regex.Matcher.quoteReplacement(
                Normalizer.normalize(match.group(), Normalizer.Form.NFKC)));
        // 英文大小写不改变码点数。组合字符与 Emoji 不再做全局归一化。
        return Math.toIntExact(normalized.codePoints()
                .filter(cp -> cp != 0x85 && !Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
                .filter(cp -> switch (Character.getType(cp)) {
                    case Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
                         Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION,
                         Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION -> false;
                    default -> true;
                }).count());
    }

    private static final java.util.regex.Pattern WIDTH = java.util.regex.Pattern.compile("[\uFF01-\uFFEF]+");

    static Score verify(StudyCommand c, String reference, Date submittedAt) {
        if (!Integer.valueOf(1).equals(c.scoringVersion()) || c.referenceLength() == null
                || c.substitutions() == null || c.deletions() == null || c.insertions() == null
                || c.answerRevealed() == null || c.mode() != null && c.mode() != Mode.DICTATION && c.mode() != Mode.REVIEW)
            throw INVALID_SCORE.failure();
        int n = length(reference), s = c.substitutions(), d = c.deletions(), i = c.insertions();
        long answerLength = (long) n - d + i;
        if (n <= 0 || c.referenceLength() != n || s < 0 || d < 0 || i < 0 || (long) s + d > n
                || answerLength <= 0 || answerLength > Integer.MAX_VALUE || (long) s + d + i > Integer.MAX_VALUE)
            throw INVALID_SCORE.failure();
        return new Score(1, n, s, d, i, n - s - d, Math.max(0, n - s - d - i), c.answerRevealed(), submittedAt);
    }

    static BigDecimal percent(long numerator, long denominator) {
        return denominator == 0 ? null : BigDecimal.valueOf(numerator).movePointRight(2)
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }
}
