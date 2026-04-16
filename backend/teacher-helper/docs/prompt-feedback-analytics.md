# Prompt Feedback Analytics

This document describes the minimum analytics loop for strict prompt quality tuning.

## Data source

- Table: `custom_prompt_feedback`
- API event: `POST /api/adaptations/custom/feedback`
- Key columns:
  - `created_at`
  - `prompt_version`
  - `preferred_language`
  - `creativity_mode`
  - `verdict`
  - `reason_tags_json`
  - `verification_snapshot_json`

## Starter queries

Approval rate by prompt version:

```sql
select
  prompt_version,
  count(*) as total_feedback,
  sum(case when verdict = 'GOOD' then 1 else 0 end) as good_count,
  round(
    (sum(case when verdict = 'GOOD' then 1 else 0 end)::numeric / nullif(count(*), 0)) * 100,
    2
  ) as approval_rate_percent
from custom_prompt_feedback
group by prompt_version
order by total_feedback desc;
```

Negative feedback by language:

```sql
select
  preferred_language,
  count(*) as negative_feedback
from custom_prompt_feedback
where verdict = 'NEEDS_IMPROVEMENT'
group by preferred_language
order by negative_feedback desc;
```

## Operational checklist

1. Review approval rate trends weekly.
2. Review top negative reason tags weekly.
3. Correlate negative feedback with verification snapshot issues.
4. Update prompt constraints/rubric wording only when trends are stable.
