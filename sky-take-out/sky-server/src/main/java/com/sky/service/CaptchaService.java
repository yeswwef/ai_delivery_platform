package com.sky.service;

import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 轻量图形验证码：进程内存储，单机演示足够；生产可换 Redis。
 */
@Service
public class CaptchaService {

    private static final String CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final long TTL_MILLIS = 2 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    public Map<String, String> create() {
        cleanExpired();
        String code = randomCode(4);
        String key = UUID.randomUUID().toString().replace("-", "");
        store.put(key, new Entry(code, System.currentTimeMillis() + TTL_MILLIS));
        Map<String, String> result = new HashMap<>();
        result.put("key", key);
        result.put("image", "data:image/png;base64," + draw(code));
        return result;
    }

    public boolean verify(String key, String code) {
        if (key == null || code == null) {
            return false;
        }
        Entry entry = store.remove(key);
        if (entry == null || entry.expireAt < System.currentTimeMillis()) {
            return false;
        }
        return entry.code.equalsIgnoreCase(code.trim());
    }

    private void cleanExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Entry>> it = store.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().expireAt < now) {
                it.remove();
            }
        }
    }

    private String randomCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return sb.toString();
    }

    private String draw(String code) {
        int width = 120;
        int height = 40;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(255, 248, 230));
            g.fillRect(0, 0, width, height);
            for (int i = 0; i < 6; i++) {
                g.setColor(new Color(200 + RANDOM.nextInt(55), 200 + RANDOM.nextInt(55), 200 + RANDOM.nextInt(55)));
                g.drawLine(RANDOM.nextInt(width), RANDOM.nextInt(height), RANDOM.nextInt(width), RANDOM.nextInt(height));
            }
            g.setFont(new Font("Arial", Font.BOLD, 26));
            for (int i = 0; i < code.length(); i++) {
                g.setColor(new Color(40 + RANDOM.nextInt(80), 40 + RANDOM.nextInt(80), 40 + RANDOM.nextInt(80)));
                g.drawString(String.valueOf(code.charAt(i)), 12 + i * 26, 30 + RANDOM.nextInt(6) - 3);
            }
            for (int i = 0; i < 40; i++) {
                g.setColor(new Color(120 + RANDOM.nextInt(120), 120 + RANDOM.nextInt(120), 120 + RANDOM.nextInt(120)));
                g.fillOval(RANDOM.nextInt(width), RANDOM.nextInt(height), 1, 1);
            }
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("验证码生成失败", e);
        }
    }

    private static class Entry {
        private final String code;
        private final long expireAt;

        private Entry(String code, long expireAt) {
            this.code = code;
            this.expireAt = expireAt;
        }
    }
}
