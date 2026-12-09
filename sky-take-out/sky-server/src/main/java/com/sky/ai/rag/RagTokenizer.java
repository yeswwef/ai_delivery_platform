package com.sky.ai.rag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 中文/英文轻量分词：中文按 unigram + bigram，英文按单词。
 * 不引第三方分词器，保证 2C2G 可部署。
 */
public final class RagTokenizer {

    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "的", "了", "是", "在", "我", "有", "和", "就", "不", "人", "都", "一", "一个",
            "上", "也", "很", "到", "说", "要", "去", "你", "会", "着", "没有", "看", "好",
            "自己", "这", "那", "吗", "呢", "啊", "呀", "吧", "请问", "怎么"
    ));

    private RagTokenizer() {
    }

    public static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return tokens;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        StringBuilder latin = new StringBuilder();
        StringBuilder chinese = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c) && c < 128) {
                latin.append(c);
                flushChinese(chinese, tokens);
            } else if (isChinese(c)) {
                flushLatin(latin, tokens);
                chinese.append(c);
            } else {
                flushLatin(latin, tokens);
                flushChinese(chinese, tokens);
            }
        }
        flushLatin(latin, tokens);
        flushChinese(chinese, tokens);
        return tokens;
    }

    private static void flushLatin(StringBuilder sb, List<String> tokens) {
        if (sb.length() > 0) {
            if (sb.length() > 1) {
                tokens.add(sb.toString());
            }
            sb.setLength(0);
        }
    }

    private static void flushChinese(StringBuilder sb, List<String> tokens) {
        if (sb.length() == 0) {
            return;
        }
        String s = sb.toString();
        for (int i = 0; i < s.length(); i++) {
            String uni = s.substring(i, i + 1);
            if (!STOP.contains(uni)) {
                tokens.add(uni);
            }
            if (i + 1 < s.length()) {
                String bi = s.substring(i, i + 2);
                if (!STOP.contains(bi)) {
                    tokens.add(bi);
                }
            }
        }
        sb.setLength(0);
    }

    private static boolean isChinese(char c) {
        return c >= 0x4E00 && c <= 0x9FFF;
    }

    public static boolean isStopword(String token) {
        return STOP.contains(token);
    }
}
