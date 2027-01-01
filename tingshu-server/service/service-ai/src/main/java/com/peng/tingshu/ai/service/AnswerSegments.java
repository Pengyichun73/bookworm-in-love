package com.peng.tingshu.ai.service;

import java.util.function.Consumer;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class AnswerSegments implements Consumer<String> {
    private static final Pattern NUMBER = Pattern.compile("(?<!\\d)\\d+(?:[.,:/-]\\d+)*(?:%|元|秒|集|年|月|日)?");
    private final String evidence;
    private final Consumer<String> output;
    private final Runnable validateSource;
    private final Map<String, String> references;
    private final StringBuilder pending = new StringBuilder();
    private final StringBuilder answer = new StringBuilder();
    private final List<String> validatedSegments = new ArrayList<>();
    private boolean supportedStatement;

    public AnswerSegments(String evidence, Consumer<String> output, Runnable validateSource) {
        this(evidence, output, validateSource, Map.of());
    }

    public AnswerSegments(String evidence, Consumer<String> output, Runnable validateSource, Map<String, String> references) {
        this.evidence = evidence;
        this.output = output;
        this.validateSource = validateSource;
        this.references = Map.copyOf(references);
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
            if ((references.isEmpty() ? "。！？\n!?" : "\n").indexOf(pending.charAt(index)) >= 0) return index;
        }
        return -1;
    }

    private void send(String segment) {
        if (segment.isBlank()) return;
        String supported = evidence;
        if (!references.isEmpty()) {
            var citations = Pattern.compile("【([KB][1-9][0-9]*)】").matcher(segment);
            StringBuilder selected = new StringBuilder();
            while (citations.find()) {
                String source = references.get(citations.group(1));
                if (source == null) throw new IllegalStateException("Unknown answer reference");
                selected.append(source).append('\n');
            }
            if (selected.isEmpty() && !segment.strip().matches("未查到确切信息[。.!！]?")) throw new IllegalStateException("Missing answer reference");
            supported = selected.toString();
            if (!selected.isEmpty()) supportedStatement = true;
        }
        requireNumbers(segment.replaceAll("【[KB][0-9]+】", ""), supported);
        validateSource.run();
        if (!references.isEmpty() && supported.isEmpty()) segment = "这次的资料还不足以确认这个问题。可以补充具体作品名、一个关键词或想核对的片段，我再帮你缩小范围。\n";
        validatedSegments.add(segment);
        answer.append(segment);
    }

    public String finish() {
        if (!pending.isEmpty()) { send(pending.toString()); pending.setLength(0); }
        validateSource.run();
        for (String segment : validatedSegments) output.accept(segment);
        validatedSegments.clear();
        return answer.toString();
    }

    public boolean isAbstention() {
        return !references.isEmpty() && !supportedStatement;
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
