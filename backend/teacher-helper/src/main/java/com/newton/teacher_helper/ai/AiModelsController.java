package com.newton.teacher_helper.ai;

import com.newton.teacher_helper.ai.AiModelDtos.AiModelsCatalogResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
public class AiModelsController {

    private final AiModelService aiModelService;

    public AiModelsController(AiModelService aiModelService) {
        this.aiModelService = aiModelService;
    }

    @GetMapping("/models")
    public ResponseEntity<AiModelsCatalogResponse> listModels() {
        return ResponseEntity.ok(aiModelService.getCatalog());
    }
}
