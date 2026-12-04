package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.album.TranscriptCue;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class TranscriptParser {
    private static final Pattern LRC = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.,](\\d{1,3}))?]");
    private static final Pattern TIMING = Pattern.compile("(?m)^(\\d{1,3}:\\d{2}:\\d{2}[.,]\\d{3}|\\d{1,3}:\\d{2}[.,]\\d{3})[ \\t]+-->[ \\t]+(\\d{1,3}:\\d{2}:\\d{2}[.,]\\d{3}|\\d{1,3}:\\d{2}[.,]\\d{3})(?:[ \\t]+[^\\n]*)?$");

    public List<TranscriptCue> parse(String format, String raw, long durationMs) {
        if (raw == null || raw.isBlank() || raw.length() > 500_000 || raw.indexOf('\0') >= 0 || durationMs <= 0) {
            throw new GuiguException(400, "字幕为空、过大或音频时长无效");
        }
        String text = raw.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        List<TranscriptCue> cues = new ArrayList<>();
        if ("lrc".equals(format)) {
            for (String line : text.split("\n")) {
                var matcher = LRC.matcher(line);
                List<Long> starts = new ArrayList<>();
                int end = 0;
                while (matcher.find()) {
                    if (Integer.parseInt(matcher.group(2)) >= 60) throw new GuiguException(400, "LRC 秒数无效");
                    starts.add(Long.parseLong(matcher.group(1)) * 60000 + Long.parseLong(matcher.group(2)) * 1000
                            + fraction(matcher.group(3)));
                    end = matcher.end();
                }
                if (line.matches("(?i).*\\[offset:[^]]+].*")) throw new GuiguException(400, "请先将 LRC offset 合并到逐句时间戳");
                String words = clean(line.substring(end));
                if (!words.isBlank()) for (long start : starts) {
                    cues.add(new TranscriptCue(start, 0, words));
                    if (cues.size() > 5000) throw new GuiguException(400, "字幕不能超过 5000 个片段");
                }
            }
            cues.sort(Comparator.comparingLong(TranscriptCue::startMs));
            List<TranscriptCue> completed = new ArrayList<>();
            for (int index = 0; index < cues.size(); index++) {
                var cue = cues.get(index);
                long next = durationMs;
                for (int following = index + 1; following < cues.size(); following++) {
                    if (cues.get(following).startMs() > cue.startMs()) { next = cues.get(following).startMs(); break; }
                }
                completed.add(new TranscriptCue(cue.startMs(), next, cue.text()));
            }
            cues = completed;
        } else if ("srt".equals(format) || "vtt".equals(format)) {
            for (String block : text.split("\n[ \\t]*\n")) {
                var matcher = TIMING.matcher(block);
                if (!matcher.find()) {
                    if (block.trim().matches("(?s)(WEBVTT.*|NOTE.*|STYLE.*|REGION.*)")) continue;
                    throw new GuiguException(400, "字幕时间轴格式无效");
                }
                String words = clean(block.substring(matcher.end()).trim());
                if (!words.isBlank()) cues.add(new TranscriptCue(timestamp(matcher.group(1)), timestamp(matcher.group(2)), words));
                if (cues.size() > 5000) throw new GuiguException(400, "字幕不能超过 5000 个片段");
            }
            cues.sort(Comparator.comparingLong(TranscriptCue::startMs));
        } else throw new GuiguException(400, "仅支持 UTF-8 LRC、SRT、VTT 字幕");
        if (cues.isEmpty() || cues.size() > 5000) throw new GuiguException(400, "字幕须包含 1 至 5000 个有效片段");
        for (var cue : cues) {
            if (cue.startMs() < 0 || cue.endMs() <= cue.startMs() || cue.endMs() > durationMs || cue.text().length() > 1000) {
                throw new GuiguException(400, "字幕时间超出音频范围或单句超过 1000 字");
            }
        }
        return List.copyOf(cues);
    }

    private long fraction(String digits) {
        return digits == null ? 0 : Long.parseLong((digits + "000").substring(0, 3));
    }

    private long timestamp(String value) {
        String[] parts = value.replace(',', '.').split(":");
        String[] seconds = parts[parts.length - 1].split("\\.");
        long minutes = Long.parseLong(parts[parts.length - 2]);
        long second = Long.parseLong(seconds[0]);
        if (second >= 60 || (parts.length == 3 && minutes >= 60)) throw new GuiguException(400, "字幕时间格式无效");
        return (parts.length == 3 ? Long.parseLong(parts[0]) * 3600000 : 0) + minutes * 60000 + second * 1000 + fraction(seconds[1]);
    }

    private String clean(String text) {
        return text.replaceAll("<[^>]*>", "").replaceAll("[\\p{Cc}&&[^\\n\\t]]", "").trim();
    }
}
