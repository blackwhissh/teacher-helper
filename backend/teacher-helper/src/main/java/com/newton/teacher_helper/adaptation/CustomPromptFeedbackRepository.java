package com.newton.teacher_helper.adaptation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface CustomPromptFeedbackRepository extends JpaRepository<CustomPromptFeedback, Long> {
    List<CustomPromptFeedback> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);
    Page<CustomPromptFeedback> findByTeacherIdOrderByCreatedAtDesc(Long teacherId, Pageable pageable);
    java.util.Optional<CustomPromptFeedback> findByIdAndTeacherId(Long id, Long teacherId);

    interface ApprovalRateRow {
        String getPromptVersion();
        long getTotalFeedback();
        long getGoodCount();
    }

    interface NegativeByLanguageRow {
        String getPreferredLanguage();
        long getNegativeFeedback();
    }

    interface NegativeReasonTagRow {
        String getReasonTag();
        long getNegativeFeedback();
    }

    @Query("""
            select
                f.promptVersion as promptVersion,
                count(f) as totalFeedback,
                sum(case when f.verdict = 'GOOD' then 1 else 0 end) as goodCount
            from CustomPromptFeedback f
            group by f.promptVersion
            order by count(f) desc
            """)
    List<ApprovalRateRow> findApprovalRateByPromptVersion();

    @Query("""
            select
                f.preferredLanguage as preferredLanguage,
                count(f) as negativeFeedback
            from CustomPromptFeedback f
            where f.verdict = 'NEEDS_IMPROVEMENT'
            group by f.preferredLanguage
            order by count(f) desc
            """)
    List<NegativeByLanguageRow> findNegativeFeedbackByLanguage();

    @Query("""
            select count(f)
            from CustomPromptFeedback f
            where f.verdict = 'NEEDS_IMPROVEMENT'
              and f.reasonTagsJson like concat('%', :reasonTag, '%')
            """)
    long countNegativeByReasonTag(@Param("reasonTag") String reasonTag);
}
