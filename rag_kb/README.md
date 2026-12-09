# 真香外卖 RAG 知识库

本目录存放可导入 `ai_knowledge_chunk` 的知识文档，参考智游闽韵 `fuzhou_rag` 的“知识文件 + manifest”组织方式。

## 目录结构

```text
rag_kb/
├─ 00_使用说明.txt
├─ manifest.json                 # 文档清单/哈希/FAQ 元数据
├─ 01_配送与履约问答.txt
├─ 02_退款与售后问答.txt
├─ 03_团购与优惠券问答.txt
├─ 04_下单支付与发票问答.txt
├─ 05_食品安全与投诉问答.txt
├─ 06_账号会员与AI使用问答.txt
└─ _tools/
   └─ import_to_db.py            # 上传到 /admin/rag/docs 并重建 Qdrant
```

## 文本格式

UTF-8，每篇文档：

```text
文档标题

说明：...

## 问题
答：答案

## 问题
答：答案
```

## 导入

```bash
python _tools/import_to_db.py
```

默认：

```text
后端 http://127.0.0.1:8080
管理员 admin/123456
```

导入流程：

```text
读取 manifest.json
→ 删除 rag-test 测试文档
→ 逐篇 POST /admin/rag/docs
→ POST /admin/rag/rebuild
→ 回写 manifest.ingested/imported_documents
```

## 存储位置

```text
正文：MySQL sky_take_out.ai_knowledge_chunk
文档：MySQL sky_take_out.ai_knowledge_doc
向量：Qdrant collection sky_knowledge
```

原始 `.txt` 文件保留在本目录，作为可版本管理的知识源；数据库里的 chunk 是解析后的检索单元。

## 维护约定

- 新增/修改 FAQ 后重新导入；
- `manifest.json` 的 `txt_sha256` 用于判断文件是否变化；
- 不要把真实用户手机号、地址、身份证写进知识库；
- 价格/库存/退款到账时间必须写“以页面/渠道为准”，不要写死承诺。
