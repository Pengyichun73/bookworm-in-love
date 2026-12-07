package com.peng.tingshu.ai.service;

import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class AnswerSegments implements Consumer<String> {
    private static final Pattern NUMBER = Pattern.compile("(?<!\\d)\\d+(?:[.,:/-]\\d+)*(?:%|元|秒|集|年|月|日)?");
    private final String evidence;
    private final Consumer<String> output;
    private final Runnable validateSource;
    private final StringBuilder pending = new StringBuilder();
    private final StringBuilder answer = new StringBuilder();

    public AnswerSegments(String evidence, Consumer<String> output, Runnable validateSource) {
        this.evidence = evidence;
        this.output = output;
        this.validateSource = validateSource;
    }

    @Override
    public void accept(String text) {
        if (answer.length() + pending.length() + text.length() > 12000) throw new IllegalStateException("Answer too long");
        pending.append(text);
        int end;
        while ((end = boundary()) >= 0) {
            String segment = pending.substring(0, end + 1);
            pending.delete(0, end + 1);
            send(segment);
        }
        if (pending.length() > 2048) throw new IllegalStateException("Unvalidated segment too long");
    }

    private int boundary() {
        for (int index = 0; index < pending.length(); index++) {
            if ("。！？\n!?".indexOf(pending.charAt(index)) >= 0) return index;
        }
        return -1;
    }

    private void send(String segment) {
        requireNumbers(segment, evidence);
        validateSource.run();
        output.accept(segment);
        answer.append(segment);
    }

    public String finish() {
        if (!pending.isEmpty()) { send(pending.toString()); pending.setLength(0); }
        validateSource.run();
        return answer.toString();
    }

    public static void requireNumbers(String answer, String evidence) {
        var matcher = NUMBER.matcher(answer.replaceAll("(?m)^\\s*\\d{1,2}[.、)]\\s+", ""));
        while (matcher.find()) {
            String value = matcher.group();
            if (!Pattern.compile("(?<!\\d)" + Pattern.quote(value) + "(?!\\d)").matcher(evidence).find()) {
                throw new IllegalStateException("Unsupported numeric claim");
            }
        }
    }
}
