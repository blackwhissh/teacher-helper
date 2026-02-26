package com.newton.teacher_helper.unit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;

/**
 * Orchestrates PDF parsing and produces structured content.
 */
@Service
public class PdfUnitParsingService {

    private final UnitPlanPdfParser parser;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PdfUnitParsingService(UnitPlanPdfParser parser) {
        this.parser = parser;
    }

    /**
     * Parse PDF and return structured content.
     */
    public UnitPlanStructuredContent parsePdf(InputStream inputStream) throws IOException {
        return parser.parse(inputStream);
    }

    /**
     * Serialize structured content to JSON.
     */
    public String toJson(UnitPlanStructuredContent content) throws JsonProcessingException {
        return objectMapper.writeValueAsString(content);
    }

    /**
     * Deserialize JSON to structured content.
     */
    public UnitPlanStructuredContent fromJson(String json) throws JsonProcessingException {
        return objectMapper.readValue(json, UnitPlanStructuredContent.class);
    }
}
