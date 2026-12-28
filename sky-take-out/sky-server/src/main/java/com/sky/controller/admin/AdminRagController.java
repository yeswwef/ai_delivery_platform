package com.sky.controller.admin;

import com.sky.ai.rag.RagDocService;
import com.sky.ai.rag.RagHit;
import com.sky.ai.rag.RagRetriever;
import com.sky.entity.AiKnowledgeDoc;
import com.sky.security.RequirePermission;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 管理端：重建向量索引、检索调试、统计。
 * 仅用于演示/运维，正式环境应加管理员权限。
 */
@Slf4j
@RestController
@RequestMapping("/admin/rag")
@RequirePermission("platform:cross-store")
public class AdminRagController {

    @Autowired
    private RagRetriever ragRetriever;

    @Autowired
    private RagDocService ragDocService;

    @PostMapping("/docs")
    public Map<String, Object> uploadDoc(@RequestParam("file") MultipartFile file,
                                         @RequestParam(value = "title", required = false) String title,
                                         @RequestParam(value = "merchantId", required = false) Long merchantId,
                                         @RequestParam(value = "storeId", required = false) Long storeId,
                                         @RequestParam(value = "validFrom", required = false) String validFrom,
                                         @RequestParam(value = "validTo", required = false) String validTo) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            AiKnowledgeDoc doc = ragDocService.upload(file, title, merchantId, storeId,
                    parseTime(validFrom), parseTime(validTo));
            result.put("code", 1);
            result.put("data", doc);
        } catch (Exception e) {
            log.warn("RAG 文档上传失败", e);
            result.put("code", 0);
            result.put("msg", e.getMessage());
        }
        return result;
    }

    @GetMapping("/options")
    public Map<String, Object> options() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        result.put("data", ragDocService.options());
        return result;
    }

    @PutMapping("/docs/{id}/validity")
    public Map<String, Object> updateValidity(@PathVariable("id") Long id,
                                              @RequestBody(required = false) Map<String, String> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            String from = body == null ? null : body.get("validFrom");
            String to = body == null ? null : body.get("validTo");
            ragDocService.updateValidity(id, parseTime(from), parseTime(to));
            result.put("code", 1);
        } catch (Exception e) {
            result.put("code", 0);
            result.put("msg", e.getMessage());
        }
        return result;
    }

    private LocalDateTime parseTime(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String text = value.trim().replace('T', ' ');
        String[] patterns = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"};
        for (String pattern : patterns) {
            try {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(pattern);
                if (pattern.equals("yyyy-MM-dd")) {
                    return java.time.LocalDate.parse(text, formatter).atStartOfDay();
                }
                return LocalDateTime.parse(text, formatter);
            } catch (Exception ignored) {
                // try next pattern
            }
        }
        throw new IllegalArgumentException("时间格式不正确，应为 yyyy-MM-dd HH:mm:ss");
    }

    @GetMapping("/docs")
    public Map<String, Object> listDocs() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        result.put("data", ragDocService.list());
        return result;
    }

    @GetMapping("/chunks")
    public Map<String, Object> listChunks(@RequestParam(value = "docId", required = false) Long docId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        result.put("data", ragDocService.chunks(docId));
        return result;
    }

    @DeleteMapping("/docs/{id}")
    public Map<String, Object> deleteDoc(@PathVariable("id") Long id) {
        ragDocService.delete(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        return result;
    }

    @PostMapping("/rebuild")
    public Map<String, Object> rebuild() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        result.put("data", ragRetriever.rebuild());
        return result;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        Map<String, Object> data = ragRetriever.stats();
        data.put("docs", ragDocService.list().size());
        result.put("data", data);
        return result;
    }

    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam("q") String q,
                                      @RequestParam(value = "topK", defaultValue = "5") int topK,
                                      @RequestParam(value = "storeId", required = false) Long storeId) {
        List<RagHit> hits = ragRetriever.search(q, topK, storeId);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RagHit hit : hits) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", hit.getChunk().getId());
            row.put("title", hit.getChunk().getTitle());
            row.put("content", hit.getChunk().getContent());
            row.put("merchantId", hit.getChunk().getMerchantId());
            row.put("storeId", hit.getChunk().getStoreId());
            row.put("validFrom", hit.getChunk().getValidFrom() == null ? null : hit.getChunk().getValidFrom().toString());
            row.put("validTo", hit.getChunk().getValidTo() == null ? null : hit.getChunk().getValidTo().toString());
            row.put("dense", Math.round(hit.getDenseScore() * 10000d) / 10000d);
            row.put("sparse", Math.round(hit.getSparseScore() * 10000d) / 10000d);
            row.put("rrf", Math.round(hit.getRrfScore() * 100000d) / 100000d);
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 1);
        result.put("query", q);
        result.put("hits", rows);
        return result;
    }
}
