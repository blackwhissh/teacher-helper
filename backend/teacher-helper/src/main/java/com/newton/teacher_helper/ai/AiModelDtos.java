package com.newton.teacher_helper.ai;

import java.util.List;

public final class AiModelDtos {

    private AiModelDtos() {
    }

    public record AiModelProfileResponse(
            String defaultModel,
            List<String> options
    ) {
    }

    public record AiModelsCatalogResponse(
            AiModelProfileResponse analysis,
            AiModelProfileResponse translation
    ) {
    }

    public record ResolvedModel(
            String modelId,
            String role
    ) {
    }
}
