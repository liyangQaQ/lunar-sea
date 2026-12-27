package com.lunarsea.playback.service;

import com.lunarsea.common.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts the subtitle formats shipped with local media into browser-friendly
 * WebVTT. For ASS/SSA the converter keeps the Chinese translation styles
 * (e.g. Dial_CH, Top_CH, ED_CH, Comment) and drops the parallel Japanese
 * styling, signs and typesetting effects, which cannot be represented in a
 * plain HTML track and would otherwise duplicate every line.
 */
@Component
public class SubtitleConverter {

    private static final Pattern CLOCK = Pattern.compile(
            "^(?:(\\d+):)?(\\d{1,2}):(\\d{1,2})[.,](\\d{1,3})$");
    private static final Pattern CHINESE_STYLE = Pattern.compile("(?i).*_CH\\d*");
    private static final Pattern UNSAFE_VTT_BLOCK = Pattern.compile(
            "(?is)<\\s*(script|style|iframe|object|embed)[^>]*>.*?<\\s*/\\s*\\1\\s*>|<\\s*/?\\s*(script|style|iframe|object|embed)[^>]*>");

    public String toWebVtt(String format, String content) {
        String kind = format == null ? "" : format.trim().toLowerCase(Locale.ROOT);
        String source = content == null ? "" : content.replace("\uFEFF", "");
        return switch (kind) {
            case "ass", "ssa" -> convertAss(source);
            case "srt" -> convertSrt(source);
            case "vtt" -> sanitizeVtt(source);
            default -> throw new BadRequestException("暂不支持的字幕格式");
        };
    }

    private String sanitizeVtt(String source) {
        String normalized = normalizeNewlines(source);
        String cleaned = UNSAFE_VTT_BLOCK.matcher(normalized).replaceAll("");
        return cleaned.startsWith("WEBVTT") ? cleaned : "WEBVTT\n\n" + cleaned;
    }

    private String convertAss(String content) {
        String[] fields = null;
        int styleIndex = -1;
        int startIndex = -1;
        int endIndex = -1;
        int textIndex = -1;
        boolean inEvents = false;
        List<Cue> cues = new ArrayList<>();
        List<Cue> allDialogues = new ArrayList<>();

        for (String rawLine : normalizeNewlines(content).split("\n", -1)) {
            String line = rawLine.strip();
            if (line.equalsIgnoreCase("[Events]")) {
                inEvents = true;
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                inEvents = false;
                continue;
            }
            if (!inEvents) {
                continue;
            }
            if (line.regionMatches(true, 0, "Format:", 0, 7)) {
                fields = line.substring(7).split(",", -1);
                for (int i = 0; i < fields.length; i++) {
                    fields[i] = fields[i].strip().toLowerCase(Locale.ROOT);
                }
                styleIndex = indexOf(fields, "style");
                startIndex = indexOf(fields, "start");
                endIndex = indexOf(fields, "end");
                textIndex = indexOf(fields, "text");
                continue;
            }
            if (fields == null || startIndex < 0 || endIndex < 0 || textIndex < 0) {
                continue;
            }
            if (!line.regionMatches(true, 0, "Dialogue:", 0, 9)) {
                continue;
            }
            String payload = line.substring(line.indexOf(':') + 1).stripLeading();
            String[] parts = payload.split(",", fields.length);
            if (parts.length < fields.length) {
                continue;
            }
            String style = styleIndex >= 0 ? parts[styleIndex].strip() : "";
            Long start = parseClock(parts[startIndex].strip());
            Long end = parseClock(parts[endIndex].strip());
            if (start == null || end == null || end <= start) {
                continue;
            }
            String text = cleanAssText(parts[textIndex]);
            if (text.isEmpty()) {
                continue;
            }
            Cue cue = new Cue(start, end, cueKind(style), text);
            allDialogues.add(cue);
            if (isChineseTranslationStyle(style)) {
                cues.add(cue);
            }
        }

        // Single-language external ASS files (for example a Chinese-only movie
        // subtitle) do not use the *_CH style convention. When no Chinese
        // translation style exists, keep every Dialogue line instead of
        // returning an empty subtitle track. Bilingual releases still use the
        // Chinese-only selection above because their *_CH styles are present.
        if (cues.isEmpty()) {
            cues = allDialogues;
        }
        cues.sort(Comparator.comparingLong(Cue::startMs).thenComparingLong(Cue::endMs).thenComparing(Cue::kind));
        return render(cues);
    }

    private String convertSrt(String content) {
        List<Cue> cues = new ArrayList<>();
        String normalized = normalizeNewlines(content).replace("\uFEFF", "");
        for (String block : normalized.split("\n{2,}")) {
            String[] lines = block.strip().split("\n");
            int timingIndex = -1;
            for (int i = 0; i < Math.min(lines.length, 2); i++) {
                if (lines[i].contains("-->")) {
                    timingIndex = i;
                    break;
                }
            }
            if (timingIndex < 0 || timingIndex + 1 >= lines.length) {
                continue;
            }
            String[] times = lines[timingIndex].split("-->");
            if (times.length != 2) {
                continue;
            }
            String startToken = times[0].strip().split("\\s+")[0];
            String endToken = times[1].strip().split("\\s+")[0];
            Long start = parseClock(startToken);
            Long end = parseClock(endToken);
            if (start == null || end == null || end <= start) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            for (int i = timingIndex + 1; i < lines.length; i++) {
                if (text.length() > 0) {
                    text.append('\n');
                }
                text.append(escapeVtt(lines[i].strip()));
            }
            if (!text.isEmpty()) {
                cues.add(new Cue(start, end, "dialogue", text.toString()));
            }
        }
        cues.sort(Comparator.comparingLong(Cue::startMs).thenComparingLong(Cue::endMs));
        return render(cues);
    }

    private String render(List<Cue> cues) {
        StringBuilder output = new StringBuilder("WEBVTT\n\n");
        int index = 1;
        for (Cue cue : cues) {
            output.append(cue.kind()).append('-')
                    .append(String.format(Locale.ROOT, "%04d", index++))
                    .append('\n')
                    .append(formatClock(cue.startMs())).append(" --> ").append(formatClock(cue.endMs()))
                    .append('\n')
                    .append(cue.text())
                    .append("\n\n");
        }
        return output.toString();
    }

    private static boolean isChineseTranslationStyle(String style) {
        return style.equalsIgnoreCase("Comment") || CHINESE_STYLE.matcher(style).matches();
    }

    private static String cueKind(String style) {
        String upper = style.toUpperCase(Locale.ROOT);
        if (upper.contains("TOP")) {
            return "top";
        }
        if (upper.startsWith("COMMENT")) {
            return "note";
        }
        if (upper.startsWith("OP") || upper.startsWith("ED")
                || upper.contains("_OP_") || upper.contains("_ED_")) {
            return "song";
        }
        return "dialogue";
    }

    private static String cleanAssText(String raw) {
        String withoutOverrides = raw.replaceAll("\\{[^}]*}", "");
        String withBreaks = withoutOverrides
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ");
        StringBuilder cleaned = new StringBuilder();
        for (String line : withBreaks.split("\n", -1)) {
            String escaped = escapeVtt(line.strip());
            if (!escaped.isEmpty()) {
                if (!cleaned.isEmpty()) {
                    cleaned.append('\n');
                }
                cleaned.append(escaped);
            }
        }
        return cleaned.toString();
    }

    private static String escapeVtt(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static Long parseClock(String value) {
        Matcher matcher = CLOCK.matcher(value.strip());
        if (!matcher.matches()) {
            return null;
        }
        long hours = matcher.group(1) == null ? 0 : Long.parseLong(matcher.group(1));
        long minutes = Long.parseLong(matcher.group(2));
        long seconds = Long.parseLong(matcher.group(3));
        String fraction = matcher.group(4);
        long millis = fraction.length() == 1
                ? Long.parseLong(fraction) * 100
                : fraction.length() == 2 ? Long.parseLong(fraction) * 10 : Long.parseLong(fraction);
        return ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis;
    }

    private static String formatClock(long millis) {
        long hours = millis / 3_600_000L;
        long minutes = (millis % 3_600_000L) / 60_000L;
        long seconds = (millis % 60_000L) / 1000L;
        long remainder = millis % 1000L;
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", hours, minutes, seconds, remainder);
    }

    private static int indexOf(String[] fields, String wanted) {
        for (int i = 0; i < fields.length; i++) {
            if (fields[i].equals(wanted)) {
                return i;
            }
        }
        return -1;
    }

    private static String normalizeNewlines(String value) {
        return value.replace("\r\n", "\n").replace('\r', '\n');
    }

    private record Cue(long startMs, long endMs, String kind, String text) {
    }
}
