package com.newton.teacher_helper.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vertexai.gemini.VertexAiGeminiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.boot.context.event.ApplicationReadyEvent;

import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class AiConnectionCheckService {

    private static final Logger log = LoggerFactory.getLogger(AiConnectionCheckService.class);

    private final ChatClient chatClient;

    private final boolean enabled;
    private final String userPrompt;
    private final long timeoutMs;
    private final String analysisModel;
    private final String translationModel;

    private final AtomicReference<AiConnectionCheckResult> lastResult =
            new AtomicReference<>(AiConnectionCheckResult.unknown());

    public AiConnectionCheckService(
            ChatClient.Builder chatClientBuilder,
            @Value("${app.ai.connection-check.enabled:true}") boolean enabled,
            @Value("${app.ai.connection-check.user-prompt:Connection check. Reply with OK only.}") String userPrompt,
            @Value("${app.ai.connection-check.timeout-ms:8000}") long timeoutMs,
            @Value("${app.ai.models.analysis:gemini-3.1-pro-preview}") String analysisModel,
            @Value("${app.ai.models.translation:gemini-2.5-flash}") String translationModel
    ) {
        this.chatClient = chatClientBuilder.build();
        this.enabled = enabled;
        this.userPrompt = userPrompt;
        this.timeoutMs = Math.max(0L, timeoutMs);
        this.analysisModel = safeModel(analysisModel);
        this.translationModel = safeModel(translationModel);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (!enabled) {
            log.info("AI connection check disabled via app.ai.connection-check.enabled=false");
            return;
        }

        // Run once at startup so every "app run" gets a fresh connectivity signal.
        try {
            AiConnectionCheckResult analysisResult = checkOnce(analysisModel);
            lastResult.set(analysisResult);
            logResult("analysis", analysisModel, analysisResult);

            AiConnectionCheckResult translationResult = checkOnce(translationModel);
            logResult("translation", translationModel, translationResult);
        } catch (Exception ex) {
            // Extremely defensive: don't block app startup.
            lastResult.set(AiConnectionCheckResult.down(ex.getClass().getSimpleName(), safeMessage(ex)));
            log.warn("AI connection check threw unexpectedly; app startup continues. errorType={} message={}",
                    ex.getClass().getSimpleName(), safeMessage(ex), ex);
        }
    }

    public AiConnectionCheckResult getLastResult() {
        return lastResult.get();
    }

    AiConnectionCheckResult checkOnce(String model) {
        Callable<String> call = () ->
                chatClient
                        .prompt()
                        .options(VertexAiGeminiChatOptions.builder()
                                .model(model)
                                .build())
                        .system("Reply only with OK (no punctuation).")
                        .user(userPrompt)
                        .call()
                        .content();

        String content;
        try {
            content = executeWithTimeout(call);
        } catch (TimeoutException ex) {
            throw new RuntimeException("AI connection check timed out after " + timeoutMs + "ms", ex);
        }

        String preview = preview(content, 180);
        boolean containsOk = content != null && content.toLowerCase(Locale.ROOT).contains("ok");
        if (!containsOk) {
            // Even if the output isn't exactly what we asked, the connectivity still works.
            // We still treat it as UP because we only need to know the API call succeeds.
            log.debug("AI connection check: response didn't contain 'ok'. responsePreview={}", preview);
        }
        return AiConnectionCheckResult.up(preview);
    }

    private void logResult(String checkType, String model, AiConnectionCheckResult result) {
        if (result.up()) {
            log.info("AI connection check OK. checkType={} model={} checkedAt={} modelResponsePreview={}",
                    checkType, model, result.checkedAt(), result.responsePreview());
        } else {
            log.warn("AI connection check FAILED. checkType={} model={} checkedAt={} errorType={} message={}",
                    checkType, model, result.checkedAt(), result.errorType(), result.message());
        }
    }

    private String executeWithTimeout(Callable<String> call) throws TimeoutException {
        if (timeoutMs <= 0L) {
            try {
                return call.call();
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        }

        ThreadFactory daemonThreads = r -> {
            Thread t = new Thread(r, "ai-connection-check");
            t.setDaemon(true);
            return t;
        };
        ExecutorService executor = Executors.newSingleThreadExecutor(daemonThreads);

        try {
            Future<String> future = executor.submit(call);
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(cause);
        } catch (TimeoutException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        } finally {
            executor.shutdownNow();
        }
    }

    private static String safeMessage(Exception ex) {
        String m = ex.getMessage();
        if (m == null || m.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return preview(m, 300);
    }

    private static String preview(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLen) {
            return trimmed;
        }
        return trimmed.substring(0, maxLen) + "...";
    }

    private static String safeModel(String value) {
        if (value == null || value.isBlank()) {
            return "gemini-3.1-pro-preview";
        }
        return value.trim();
    }

    public record AiConnectionCheckResult(
            Status status,
            Instant checkedAt,
            String message,
            String errorType,
            String responsePreview
    ) {
        public boolean up() {
            return status == Status.UP;
        }

        public static AiConnectionCheckResult up(String responsePreview) {
            return new AiConnectionCheckResult(
                    Status.UP,
                    Instant.now(),
                    null,
                    null,
                    responsePreview
            );
        }

        public static AiConnectionCheckResult down(String errorType, String message) {
            return new AiConnectionCheckResult(
                    Status.DOWN,
                    Instant.now(),
                    message,
                    errorType,
                    null
            );
        }

        public static AiConnectionCheckResult unknown() {
            return new AiConnectionCheckResult(
                    Status.UNKNOWN,
                    null,
                    "Not checked yet",
                    null,
                    null
            );
        }
    }

    public enum Status {
        UP, DOWN, UNKNOWN
    }
}

