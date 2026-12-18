package com.sky.ai.util;

/**
 * 回答文本清洗：小程序气泡里不支持 markdown，模型/模板偶尔会带出
 * “## 标题”“| 表格 |”“**加粗**”，统一在出口处洗掉，避免用户看到原始符号。
 */
public final class AnswerSanitizer {

    private AnswerSanitizer() {
    }

    public static String sanitize(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String[] lines = text.replace("\r\n", "\n").split("\n", -1);
        StringBuilder out = new StringBuilder(text.length());
        boolean lastBlank = true;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                if (!lastBlank) {
                    out.append('\n');
                    lastBlank = true;
                }
                continue;
            }
            if (isTableSeparator(line)) {
                continue;
            }
            if (line.startsWith("|") && line.endsWith("|")) {
                String next = i + 1 < lines.length ? lines[i + 1].trim() : "";
                if (isTableSeparator(next)) {
                    // 表头行连同分隔行一起丢掉
                    i++;
                    continue;
                }
                String plain = joinCells(line);
                if (!plain.isEmpty()) {
                    out.append(plain).append('\n');
                    lastBlank = false;
                }
                continue;
            }
            if (line.startsWith("#")) {
                line = line.replaceFirst("^#+\\s*", "");
            }
            if (line.startsWith("答：") || line.startsWith("答:")) {
                line = line.substring(2).trim();
            }
            line = line.replace("**", "");
            if (line.isEmpty()) {
                continue;
            }
            out.append(line).append('\n');
            lastBlank = false;
        }
        return out.toString().trim();
    }

    private static boolean isTableSeparator(String line) {
        return line.startsWith("|") && line.contains("---");
    }

    private static String joinCells(String row) {
        StringBuilder sb = new StringBuilder();
        for (String cell : row.split("\\|")) {
            String value = cell.trim().replace("**", "");
            if (value.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('，');
            }
            sb.append(value);
        }
        return sb.toString();
    }
}
