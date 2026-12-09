-- P3 RAG 文档上传
create table if not exists ai_knowledge_doc (
    id bigint not null auto_increment,
    title varchar(200) not null,
    filename varchar(255) not null,
    content_type varchar(100) null,
    status varchar(20) not null default 'READY',
    chunk_count int not null default 0,
    created_at datetime not null default current_timestamp,
    updated_at datetime not null default current_timestamp on update current_timestamp,
    primary key (id),
    key idx_doc_created (created_at)
) engine=InnoDB default charset=utf8mb4;

alter table ai_knowledge_chunk
    add column doc_id bigint null after id,
    add key idx_chunk_doc (doc_id);
