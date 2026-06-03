package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptVerificationReport;
import com.newton.teacher_helper.adaptation.AdaptationDtos.VerificationAttemptDiagnostic;
import com.newton.teacher_helper.adaptation.AdaptationDtos.VerificationFinalFailureType;
import com.newton.teacher_helper.adaptation.customprompt.PromptFailureCategory;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CustomPromptVerificationReportSerializationTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void deserializeLegacyJsonWithoutExtendedFields() throws Exception {
        String legacyJson = """
                {
                  "attempts": 2,
                  "passed": false,
                  "deterministicIssues": ["greeting"],
                  "judgeIssues": ["x"],
                  "missingDimensions": [],
                  "lastFeedback": "retry"
                }
                """;

        CustomPromptVerificationReport report = mapper.readValue(legacyJson, CustomPromptVerificationReport.class);

        assertThat(report.attempts()).isEqualTo(2);
        assertThat(report.passed()).isFalse();
        assertThat(report.deterministicIssues()).containsExactly("greeting");
        assertThat(report.judgeIssues()).containsExactly("x");
        assertThat(report.missingDimensions()).isEmpty();
        assertThat(report.lastFeedback()).isEqualTo("retry");
        assertThat(report.attemptDiagnostics()).isNull();
        assertThat(report.failureCategoryCounts()).isNull();
        assertThat(report.topFailureCategories()).isNull();
        assertThat(report.finalFailureType()).isNull();
        assertThat(report.deterministicFailureCount()).isNull();
        assertThat(report.judgeFailureCount()).isNull();
        assertThat(report.modelUsed()).isNull();
        assertThat(report.modelRole()).isNull();
    }

    @Test
    void roundTripFullShape() throws Exception {
        Map<PromptFailureCategory, Integer> counts = new EnumMap<>(PromptFailureCategory.class);
        counts.put(PromptFailureCategory.FORMAT_WRAPPER, 1);
        counts.put(PromptFailureCategory.LANGUAGE_TARGET, 2);

        CustomPromptVerificationReport original = new CustomPromptVerificationReport(
                3,
                false,
                List.of("a"),
                List.of("b"),
                List.of("c"),
                "fb",
                List.of(new VerificationAttemptDiagnostic(1, "generateOrRevise", false,
                        List.of(PromptFailureCategory.FORMAT_WRAPPER))),
                counts,
                List.of(PromptFailureCategory.FORMAT_WRAPPER, PromptFailureCategory.LANGUAGE_TARGET),
                VerificationFinalFailureType.DETERMINISTIC,
                4,
                5,
                "gemini-3.1-pro-preview",
                "analysis"
        );

        String json = mapper.writeValueAsString(original);
        CustomPromptVerificationReport roundTripped = mapper.readValue(json, CustomPromptVerificationReport.class);

        assertThat(roundTripped).isEqualTo(original);
    }

    @Test
    void sixArgConstructorLeavesExtendedFieldsNull() {
        CustomPromptVerificationReport report = new CustomPromptVerificationReport(
                1, true, List.of(), List.of(), List.of(), "ok");

        assertThat(report.attemptDiagnostics()).isNull();
        assertThat(report.failureCategoryCounts()).isNull();
        assertThat(report.topFailureCategories()).isNull();
        assertThat(report.finalFailureType()).isNull();
        assertThat(report.deterministicFailureCount()).isNull();
        assertThat(report.judgeFailureCount()).isNull();
        assertThat(report.modelUsed()).isNull();
        assertThat(report.modelRole()).isNull();
    }
}
