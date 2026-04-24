-- Custom prompt feedback integrity and analytics indexes.
-- This script is written to be idempotent for manual execution.

create table if not exists custom_prompt_run (
  id bigserial primary key,
  teacher_id bigint not null,
  correlation_id varchar(120) not null,
  student_profile_id bigint null,
  preferred_language varchar(10) null,
  creativity_mode varchar(20) null,
  prompt_version varchar(60) not null,
  prompt_hash varchar(120) not null,
  output_hash varchar(120) not null,
  created_at timestamp not null default now()
);

create index if not exists idx_custom_prompt_run_teacher_corr
  on custom_prompt_run (teacher_id, correlation_id, created_at desc);

alter table custom_prompt_run
  add column if not exists task_prompt_text text;

alter table custom_prompt_run
  add column if not exists generated_content_text text;

create index if not exists idx_custom_prompt_feedback_created_at
  on custom_prompt_feedback (created_at);

create index if not exists idx_custom_prompt_feedback_prompt_version
  on custom_prompt_feedback (prompt_version);

create index if not exists idx_custom_prompt_feedback_verdict
  on custom_prompt_feedback (verdict);

create index if not exists idx_custom_prompt_feedback_preferred_language
  on custom_prompt_feedback (preferred_language);

