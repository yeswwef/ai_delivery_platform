-- P4.3 主动 Agent：定时任务
CREATE TABLE IF NOT EXISTS agent_schedule (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    title        VARCHAR(100) NOT NULL,
    intent       VARCHAR(32)  NOT NULL,
    message      VARCHAR(500) NOT NULL,
    run_time     VARCHAR(8)   NOT NULL DEFAULT '09:00',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    next_run_at  DATETIME     NOT NULL,
    last_run_id  BIGINT       NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_schedule_due (status, next_run_at),
    KEY idx_schedule_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
