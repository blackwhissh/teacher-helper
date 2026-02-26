package com.newton.teacher_helper;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/vertex-ai")
public class VertexAiTestController {

    private final ChatClient chatClient;

    public VertexAiTestController(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    @GetMapping("/test")
    public ResponseEntity<Map<String, Object>> testVertexConnection(
            @RequestParam(name = "prompt", defaultValue = "Say hello to the teacher in one short sentence.") String prompt
    ) {
        Map<String, Object> body = new HashMap<>();
        body.put("prompt", prompt);

        try {
            String response = this.chatClient
                    .prompt()
                    .user(prompt)
                    .call()
                    .content();

            if (response != null && response.length() > 300) {
                body.put("responsePreview", response.substring(0, 300) + "...");
            } else {
                body.put("responsePreview", response);
            }
            body.put("ok", true);
            return ResponseEntity.ok(body);
        } catch (Exception ex) {
            body.put("ok", false);
            body.put("errorType", ex.getClass().getSimpleName());
            body.put("errorMessage", ex.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
        }
    }
}

