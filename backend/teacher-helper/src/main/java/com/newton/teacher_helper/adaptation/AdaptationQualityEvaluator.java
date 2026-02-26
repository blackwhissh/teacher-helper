package com.newton.teacher_helper.adaptation;

import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AdaptationQualityEvaluator {

    private AdaptationQualityEvaluator() {
    }

    public static QualityEvaluation evaluate(String adaptationSummary,
                                             String adaptedOverview,
                                             List<AdaptedActivity> activities,
                                             List<AdaptedAssessment> assessments,
                                             List<String> recommendations) {
        String summary = normalized(adaptationSummary);
        String overview = normalized(adaptedOverview);
        String allActivities = normalized(joinActivities(activities));
        String allAssessments = normalized(joinAssessments(assessments));
        String allRecommendations = normalized(String.join(" ", recommendations != null ? recommendations : List.of()));
        String combined = summary + " " + overview + " " + allActivities + " " + allAssessments + " " + allRecommendations;

        int satisfied = 0;
        List<String> missing = new ArrayList<>();

        if (containsAny(combined, "strength", "interest", "learning style", "student profile", "diagnosis", "condition")) {
            satisfied++;
        } else {
            missing.add("Fit to learner profile");
        }

        if (containsAny(combined, "step", "chunk", "checklist", "short instruction", "explicit", "clear direction", "numbered")) {
            satisfied++;
        } else {
            missing.add("Cognitive load and clarity");
        }

        if (containsAny(combined, "guided practice", "independent practice", "model", "scaffold", "worked example", "prior knowledge")) {
            satisfied++;
        } else {
            missing.add("Scaffolding progression");
        }

        if (containsAny(combined, "early success", "confidence", "encourag", "low-stakes", "retry", "feedback")) {
            satisfied++;
        } else {
            missing.add("Emotional safety and self-efficacy");
        }

        if (containsAny(combined, "choice", "relevant", "real-life", "authentic context", "engagement", "motivat")) {
            satisfied++;
        } else {
            missing.add("Motivation and relevance");
        }

        if (containsAny(combined, "language support", "vocabulary", "visual", "cultural", "inclusive", "translation")) {
            satisfied++;
        } else {
            missing.add("Cultural and linguistic accessibility");
        }

        if (containsAny(combined, "learning goal", "objective", "assessment alignment", "criterion", "success criteria", "standards")) {
            satisfied++;
        } else {
            missing.add("Learning-goal and assessment alignment");
        }

        int scorePercent = Math.round((satisfied / 7.0f) * 100.0f);
        return new QualityEvaluation(scorePercent, List.copyOf(missing));
    }

    private static String joinActivities(List<AdaptedActivity> activities) {
        if (activities == null || activities.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (AdaptedActivity activity : activities) {
            if (activity == null) {
                continue;
            }
            sb.append(" ").append(normalized(activity.originalActivitySummary()));
            sb.append(" ").append(normalized(activity.adaptedDescription()));
            if (activity.supports() != null && !activity.supports().isEmpty()) {
                sb.append(" ").append(normalized(String.join(" ", activity.supports())));
            }
        }
        return sb.toString();
    }

    private static String joinAssessments(List<AdaptedAssessment> assessments) {
        if (assessments == null || assessments.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (AdaptedAssessment assessment : assessments) {
            if (assessment == null) {
                continue;
            }
            sb.append(" ").append(normalized(assessment.originalAssessmentSummary()));
            sb.append(" ").append(normalized(assessment.adaptedTaskDescription()));
            if (assessment.formatChanges() != null && !assessment.formatChanges().isEmpty()) {
                sb.append(" ").append(normalized(String.join(" ", assessment.formatChanges())));
            }
        }
        return sb.toString();
    }

    private static String normalized(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT).trim();
    }

    private static boolean containsAny(String haystack, String... needles) {
        if (haystack == null || haystack.isBlank()) {
            return false;
        }
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    public record QualityEvaluation(int scorePercent, List<String> missingDimensions) {
    }
}
