package com.sky.ai.rag;

import com.sky.entity.AiKnowledgeChunk;
import com.sky.entity.AiKnowledgeDoc;
import com.sky.mapper.AiMapper;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class RagDocService {

    private static final int CHUNK_SIZE = 500;
    private static final int OVERLAP = 80;

    private final AiMapper aiMapper;
    private final EmbeddingService embeddingService;
    private final RagRetriever ragRetriever;

    @Transactional
    public AiKnowledgeDoc upload(MultipartFile file, String title) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件为空");
        }
        String filename = file.getOriginalFilename() == null ? "document.txt" : file.getOriginalFilename();
        String text = extractText(file, filename);
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("文档没有可读取的文字");
        }
        String name = (title == null || title.trim().isEmpty()) ? filename : title.trim();
        AiKnowledgeDoc doc = AiKnowledgeDoc.builder()
                .title(name)
                .filename(filename)
                .contentType(file.getContentType())
                .status("READY")
                .chunkCount(0)
                .build();
        aiMapper.insertDoc(doc);

        List<String> chunks = split(text);
        for (int i = 0; i < chunks.size(); i++) {
            String content = chunks.get(i);
            EmbeddingService.Vector vector = embeddingService.embed(content);
            AiKnowledgeChunk chunk = AiKnowledgeChunk.builder()
                    .docId(doc.getId())
                    .title(name + " #" + (i + 1))
                    .content(content)
                    .keywords(keywords(name, content))
                    .embedding(embeddingService.toCsv(vector.getValues()))
                    .embeddingModel(vector.getModel())
                    .contentHash(embeddingService.md5(content))
                    .embeddedAt(LocalDateTime.now())
                    .build();
            aiMapper.insertChunk(chunk);
        }
        doc.setChunkCount(chunks.size());
        aiMapper.updateDocChunkCount(doc.getId(), chunks.size());
        ragRetriever.rebuild();
        return doc;
    }

    public List<AiKnowledgeChunk> chunks(Long docId) {
        List<AiKnowledgeChunk> all = aiMapper.listChunks();
        if (docId == null) {
            return all;
        }
        List<AiKnowledgeChunk> filtered = new ArrayList<>();
        for (AiKnowledgeChunk chunk : all) {
            if (docId.equals(chunk.getDocId())) {
                filtered.add(chunk);
            }
        }
        return filtered;
    }

    public List<AiKnowledgeDoc> list() {
        return aiMapper.listDocs();
    }

    @Transactional
    public void delete(Long id) {
        aiMapper.deleteChunksByDoc(id);
        aiMapper.deleteDoc(id);
        ragRetriever.rebuild();
    }

    private String extractText(MultipartFile file, String filename) throws IOException {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) {
            try (PDDocument document = PDDocument.load(file.getBytes())) {
                return new PDFTextStripper().getText(document);
            }
        }
        if (lower.endsWith(".txt") || lower.endsWith(".md")) {
            return new String(file.getBytes(), StandardCharsets.UTF_8);
        }
        throw new IllegalArgumentException("仅支持 .txt / .md / .pdf");
    }

    private List<String> split(String text) {
        List<String> result = new ArrayList<>();
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        // FAQ 文档按 "## 问题" 一块一块切，避免多个问题挤在同一个向量里。
        if (normalized.contains("\n## ")) {
            String[] blocks = normalized.split("(?m)(?=^## )");
            for (String block : blocks) {
                String part = block.trim();
                if (part.isEmpty() || !part.startsWith("## ")) {
                    continue;
                }
                if (part.length() > CHUNK_SIZE * 2) {
                    result.addAll(splitPlain(part));
                } else {
                    result.add(part);
                }
            }
            if (!result.isEmpty()) {
                return result;
            }
        }
        return splitPlain(normalized);
    }

    private List<String> splitPlain(String normalized) {
        List<String> result = new ArrayList<>();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(normalized.length(), start + CHUNK_SIZE);
            if (end < normalized.length()) {
                int paragraph = normalized.lastIndexOf("\n\n", end);
                int sentence = normalized.lastIndexOf('。', end);
                end = Math.max(end - OVERLAP, Math.max(paragraph, sentence));
                if (end <= start) {
                    end = Math.min(normalized.length(), start + CHUNK_SIZE);
                }
            }
            String part = normalized.substring(start, end).trim();
            if (!part.isEmpty()) {
                result.add(part);
            }
            if (end >= normalized.length()) {
                break;
            }
            start = Math.max(start + 1, end - OVERLAP);
        }
        if (result.isEmpty()) {
            result.add(normalized);
        }
        return result;
    }

    private String keywords(String title, String content) {
        String base = title + " " + content;
        StringBuilder sb = new StringBuilder();
        for (String token : RagTokenizer.tokenize(base)) {
            if (token.length() >= 2 && sb.indexOf(token) < 0) {
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(token);
            }
            if (sb.length() > 180) {
                break;
            }
        }
        return sb.toString();
    }
}
