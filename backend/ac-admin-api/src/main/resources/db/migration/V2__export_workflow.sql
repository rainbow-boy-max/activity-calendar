-- M5：数据导出申请-审批-单次下载留痕表
CREATE TABLE IF NOT EXISTS sec_export_request (
  id            BIGSERIAL PRIMARY KEY,
  applicant_id  BIGINT       NOT NULL,
  activity_id   BIGINT,
  plaintext     SMALLINT     NOT NULL DEFAULT 0,
  reason        VARCHAR(255) NOT NULL,
  status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
  approver_id   BIGINT,
  decided_at    TIMESTAMPTZ,
  downloaded_at TIMESTAMPTZ,
  watermark     VARCHAR(64)  NOT NULL,
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_export_req_app ON sec_export_request(applicant_id, created_at DESC);
