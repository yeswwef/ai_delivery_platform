package com.sky.ai.rag;

/**
 * 知识库 chunk 文本清洗：去掉 Markdown 标题/加粗、「问：」行与「答：」前缀。
 * 知识库存储的 chunk 里既有行首标题，也有拼在同一行的「## 标题」，直接塞给用户或模型都会带出排版。
 */
public final class KbTextCleaner {

    private KbTextCleaner() {
    }

    public static String clean(String content) {
        if (content == null) {
            return "";
        }
        String normalized = content.replace("\r", "")
                .replaceAll("#{1,6}\\s*", "\n")
                .replace("**", "");
        StringBuilder sb = new StringBuilder();
        for (String line : normalized.split("\n")) {
            String text = line.trim();
            if (text.isEmpty()) {
                continue;
            }
            if (text.startsWith("\u7b54\uff1a")) {
                text = text.substring(2).trim();
            } else if (text.startsWith("\u7b54:")) {
                text = text.substring(2).trim();
            } else if (text.startsWith("\u95ee\uff1a") || text.startsWith("\u95ee:")) {
                continue;
            }
            if (text.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(text);
        }
        return sb.toString().trim();
    }
}
