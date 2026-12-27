package dev.astrava.host;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns the crash record Android keeps for one of ASTRA's own processes into a few
 * readable lines. The input is a protocol buffer in the format of AOSP's
 * {@code tombstone.proto}; only the fields used here are decoded.
 */
final class TombstoneSummary {
    private static final int MAX_FRAMES = 16;
    private static final int MAX_LOG_LINES = 12;
    private static final int MAX_TEXT = 160;
    private static final int PRIORITY_WARNING = 5;

    private TombstoneSummary() { }

    /** Returns an empty string when the record holds none of the expected fields. */
    static String of(byte[] tombstone) {
        StringBuilder out = new StringBuilder();
        List<Field> fields = parse(tombstone, 0, tombstone.length);
        long crashedThread = number(tombstone, fields, 6);

        for (Field signal : all(fields, 10)) {
            List<Field> s = parse(tombstone, signal.start, signal.end);
            out.append("Signal: ").append(text(tombstone, s, 2)).append(" (").append(text(tombstone, s, 4)).append(')');
            if (number(tombstone, s, 8) != 0) out.append(", fault address 0x").append(Long.toHexString(number(tombstone, s, 9)));
            out.append('\n');
        }
        String abort = text(tombstone, fields, 14);
        if (!abort.isEmpty()) out.append("Abort message: ").append(clip(abort)).append('\n');
        for (Field cause : all(fields, 15)) {
            String reason = text(tombstone, parse(tombstone, cause.start, cause.end), 1);
            if (!reason.isEmpty()) out.append("Cause: ").append(clip(reason)).append('\n');
        }

        for (Field entry : all(fields, 16)) {
            List<Field> pair = parse(tombstone, entry.start, entry.end);
            if (number(tombstone, pair, 1) != crashedThread) continue;
            for (Field value : all(pair, 2)) {
                List<Field> thread = parse(tombstone, value.start, value.end);
                List<Field> frames = all(thread, 4);
                if (!frames.isEmpty()) out.append("Backtrace of the crashed thread:\n");
                for (int i = 0; i < frames.size() && i < MAX_FRAMES; i++) {
                    appendFrame(out, tombstone, i, parse(tombstone, frames.get(i).start, frames.get(i).end));
                }
            }
        }

        List<String> log = new ArrayList<>();
        for (Field buffer : all(fields, 18)) {
            for (Field message : all(parse(tombstone, buffer.start, buffer.end), 2)) {
                List<Field> m = parse(tombstone, message.start, message.end);
                if (number(tombstone, m, 4) < PRIORITY_WARNING) continue;
                String tag = text(tombstone, m, 5);
                String line = clip(text(tombstone, m, 6));
                // Every app process logs these; they say nothing about the crash.
                if (tag.equals("ziparchive") || line.contains("avc: ")) continue;
                log.add("  " + tag + ": " + line);
            }
        }
        if (!log.isEmpty()) {
            out.append("Last warnings of that process:\n");
            for (String line : log.subList(Math.max(0, log.size() - MAX_LOG_LINES), log.size())) {
                out.append(line).append('\n');
            }
        }
        return out.toString().trim();
    }

    private static void appendFrame(StringBuilder out, byte[] data, int index, List<Field> frame) {
        String file = text(data, frame, 6);
        out.append("  #").append(index).append(' ')
            .append(file.isEmpty() ? "<unknown>" : file.substring(file.lastIndexOf('/') + 1))
            .append(" +0x").append(Long.toHexString(number(data, frame, 1)));
        String function = text(data, frame, 4);
        if (!function.isEmpty()) {
            out.append(" (").append(clip(function)).append('+').append(number(data, frame, 5)).append(')');
        }
        out.append('\n');
    }

    private static String clip(String value) {
        String line = value.replace('\n', ' ').trim();
        return line.length() <= MAX_TEXT ? line : line.substring(0, MAX_TEXT) + "...";
    }

    /** One decoded field: a number, or the byte range of a string or nested message. */
    private static final class Field {
        final int id;
        final long value;
        final int start;
        final int end;

        Field(int id, long value, int start, int end) {
            this.id = id;
            this.value = value;
            this.start = start;
            this.end = end;
        }
    }

    /** Stops quietly at the first byte it cannot read, keeping what came before. */
    private static List<Field> parse(byte[] data, int from, int to) {
        List<Field> fields = new ArrayList<>();
        int[] at = {from};
        while (at[0] < to) {
            long key = varint(data, at, to);
            int id = (int) (key >>> 3);
            int type = (int) (key & 7);
            if (id == 0) break;
            if (type == 0) {
                fields.add(new Field(id, varint(data, at, to), 0, 0));
            } else if (type == 2) {
                long length = varint(data, at, to);
                if (length < 0 || length > to - at[0]) break;
                fields.add(new Field(id, 0, at[0], at[0] + (int) length));
                at[0] += (int) length;
            } else if (type == 1 || type == 5) {
                at[0] += type == 1 ? 8 : 4;
            } else {
                break;
            }
        }
        return fields;
    }

    private static long varint(byte[] data, int[] at, int to) {
        long result = 0;
        for (int shift = 0; shift < 64 && at[0] < to; shift += 7) {
            byte next = data[at[0]++];
            result |= (long) (next & 0x7f) << shift;
            if (next >= 0) break;
        }
        return result;
    }

    private static List<Field> all(List<Field> fields, int id) {
        List<Field> found = new ArrayList<>();
        for (Field field : fields) if (field.id == id) found.add(field);
        return found;
    }

    private static long number(byte[] data, List<Field> fields, int id) {
        for (Field field : fields) if (field.id == id) return field.value;
        return 0;
    }

    private static String text(byte[] data, List<Field> fields, int id) {
        for (Field field : fields) {
            if (field.id == id && field.end > field.start) {
                return new String(data, field.start, field.end - field.start, StandardCharsets.UTF_8);
            }
        }
        return "";
    }
}
