package com.boltblazers.erp.leads.service;

import com.boltblazers.erp.leads.Tag;
import com.boltblazers.erp.leads.TagRepository;
import com.boltblazers.erp.leads.dto.LeadAiEnrichRequest;
import com.boltblazers.erp.leads.dto.LeadAiEnrichResponse;
import com.boltblazers.erp.leads.dto.LeadQuickAddRequest;
import com.boltblazers.erp.leads.dto.LeadResponse;
import com.boltblazers.erp.leads.exception.LeadConflictException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class LeadAiEnrichmentService {

    private static final Logger log = LoggerFactory.getLogger(LeadAiEnrichmentService.class);

    private final LeadService leadService;
    private final TagRepository tagRepository;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    @Value("${app.ai.gemini-api-key:}")
    private String geminiApiKey;

    @Value("${app.ai.gemini-model:gemini-2.5-flash}")
    private String geminiModel;

    @Value("${app.ai.apify-api-token:}")
    private String apifyApiToken;

    @Value("${app.ai.apify-actor-id:dev_fusion~linkedin-profile-scraper}")
    private String apifyActorId;

    public LeadAiEnrichmentService(
            LeadService leadService,
            TagRepository tagRepository,
            ObjectMapper objectMapper
    ) {
        this.leadService = leadService;
        this.tagRepository = tagRepository;
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(15000);
        factory.setReadTimeout(45000);
        this.restTemplate = new RestTemplate(factory);
    }

    public LeadAiEnrichResponse enrich(LeadAiEnrichRequest request) {
        if (geminiApiKey == null || geminiApiKey.isBlank()) {
            throw new IllegalStateException(
                    "GEMINI_API_KEY is not configured on the backend. Add GEMINI_API_KEY in environment variables."
            );
        }

        String normalizedLinkedin = normalizeLinkedinUrl(request.getLinkedinUrl());
        boolean hasProfileText = request.getProfileText() != null && !request.getProfileText().isBlank();
        if (!hasProfileText && normalizedLinkedin == null && (request.getNameHint() == null || request.getNameHint().isBlank())) {
            throw new IllegalArgumentException("Provide a LinkedIn URL/ID or pasted profile text.");
        }

        List<String> existingTags = tagRepository.findAll().stream()
                .map(Tag::getName)
                .filter(Objects::nonNull)
                .limit(40)
                .collect(Collectors.toList());

        String sourceMethod;
        LeadQuickAddRequest extracted;

        // Waterfall:
        // 1. Pasted profile text / 1-click bookmarklet capture -> Gemini structured extraction
        // 2. Apify LinkedIn Scraper (if APIFY_API_TOKEN configured) -> Gemini normalization
        // 3. Gemini + Google Search Grounding (free fallback/primary when no Apify token)
        if (hasProfileText) {
            sourceMethod = "PROFILE_TEXT_AI";
            extracted = extractWithGemini(
                    buildPromptForProfileText(normalizedLinkedin, request.getNameHint(), request.getProfileText(), existingTags),
                    false
            );
        } else {
            String apifyJson = tryFetchFromApify(normalizedLinkedin);
            if (apifyJson != null) {
                sourceMethod = "APIFY_PLUS_AI";
                extracted = extractWithGemini(
                        buildPromptForProfileText(normalizedLinkedin, request.getNameHint(), apifyJson, existingTags),
                        false
                );
            } else {
                sourceMethod = "GEMINI_SEARCH_GROUNDING";
                extracted = extractWithGemini(
                        buildPromptForGoogleSearch(normalizedLinkedin, request.getNameHint(), existingTags),
                        true
                );
            }
        }

        // Preserve explicit user inputs
        if (normalizedLinkedin != null) {
            extracted.setLinkedinUrl(normalizedLinkedin);
        }
        if (request.getPhone() != null && !request.getPhone().isBlank()) {
            extracted.setPhone(request.getPhone().trim());
        }
        if (request.getRecordType() != null && !request.getRecordType().isBlank()) {
            extracted.setRecordType(request.getRecordType());
        } else {
            extracted.setRecordType("LEAD");
        }
        if ((extracted.getName() == null || extracted.getName().isBlank()) && request.getNameHint() != null) {
            extracted.setName(request.getNameHint().trim());
        }

        // Merge any user-specified tagNames with AI-suggested tags
        LinkedHashSet<String> mergedTags = new LinkedHashSet<>();
        if (extracted.getTagNames() != null) {
            extracted.getTagNames().stream().filter(t -> t != null && !t.isBlank()).forEach(t -> mergedTags.add(t.trim()));
        }
        if (request.getTagNames() != null) {
            request.getTagNames().stream().filter(t -> t != null && !t.isBlank()).forEach(t -> mergedTags.add(t.trim()));
        }
        extracted.setTagNames(new ArrayList<>(mergedTags));

        LeadAiEnrichResponse.LeadAiEnrichResponseBuilder responseBuilder = LeadAiEnrichResponse.builder()
                .extracted(extracted)
                .sourceMethod(sourceMethod);

        if (request.isSaveImmediately()) {
            if (extracted.getName() == null || extracted.getName().isBlank()) {
                responseBuilder.message("AI could not determine the person's full name. Please fill in Name manually before saving.");
            } else {
                try {
                    LeadResponse saved = leadService.quickAdd(extracted);
                    responseBuilder.savedLead(saved)
                            .message("Lead enriched and saved successfully.");
                } catch (LeadConflictException ex) {
                    responseBuilder.duplicateLeadId(ex.getLeadId())
                            .message("Lead already exists (" + ex.getLeadName() + ").");
                }
            }
        }

        return responseBuilder.build();
    }

    private String normalizeLinkedinUrl(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        int qIdx = trimmed.indexOf('?');
        if (qIdx != -1) {
            trimmed = trimmed.substring(0, qIdx);
        }
        trimmed = trimmed.replaceAll("/+$", "");

        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        if (trimmed.contains("linkedin.com/")) {
            return "https://" + trimmed.replaceFirst("^/+", "");
        }
        if (trimmed.startsWith("in/")) {
            return "https://www.linkedin.com/" + trimmed;
        }
        // Treat bare slug/ID like "luckyabhi" as LinkedIn /in/ profile
        return "https://www.linkedin.com/in/" + trimmed;
    }

    private String tryFetchFromApify(String linkedinUrl) {
        if (apifyApiToken == null || apifyApiToken.isBlank() || linkedinUrl == null) {
            return null;
        }
        try {
            String url = "https://api.apify.com/v2/acts/" + apifyActorId + "/run-sync-get-dataset-items?token=" + apifyApiToken.trim();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> body = Map.of("profileUrls", List.of(linkedinUrl));
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

            ResponseEntity<String> res = restTemplate.postForEntity(url, entity, String.class);
            if (res.getStatusCode().is2xxSuccessful() && res.getBody() != null && !res.getBody().isBlank() && !res.getBody().equals("[]")) {
                JsonNode items = objectMapper.readTree(res.getBody());
                if (items.isArray() && !items.isEmpty()) {
                    JsonNode first = items.get(0);
                    if (first.has("error") || first.has("errorMessage")) {
                        log.warn("Apify actor returned error item for {}, falling back to Gemini Search Grounding: {}", linkedinUrl, first.toString());
                        return null;
                    }
                    return res.getBody();
                }
            }
        } catch (Exception e) {
            log.warn("Apify fetch failed for {}, falling back to Gemini Search Grounding: {}", linkedinUrl, e.getMessage());
        }
        return null;
    }

    private LeadQuickAddRequest extractWithGemini(String prompt, boolean enableGoogleSearch) {
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + geminiModel + ":generateContent?key=" + geminiApiKey.trim();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contents", List.of(
                Map.of("parts", List.of(Map.of("text", prompt)))
        ));

        if (enableGoogleSearch) {
            payload.put("tools", List.of(Map.of("google_search", Map.of())));
        } else {
            payload.put("generationConfig", Map.of(
                    "temperature", 0.2,
                    "responseMimeType", "application/json"
            ));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        ResponseEntity<String> response = restTemplate.postForEntity(endpoint, entity, String.class);
        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new RuntimeException("Gemini API returned status: " + response.getStatusCode());
        }

        try {
            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new RuntimeException("Gemini API returned no candidates.");
            }
            StringBuilder textBuilder = new StringBuilder();
            JsonNode parts = candidates.get(0).path("content").path("parts");
            for (JsonNode part : parts) {
                if (part.has("text")) {
                    textBuilder.append(part.get("text").asText());
                }
            }
            String jsonText = extractJsonObject(textBuilder.toString());
            Map<String, Object> map = objectMapper.readValue(jsonText, new TypeReference<>() {});

            LeadQuickAddRequest dto = new LeadQuickAddRequest();
            dto.setName(asString(map.get("name")));
            dto.setHeadline(asString(map.get("headline")));
            dto.setSummary(asString(map.get("summary")));
            dto.setJobTitle(asString(map.get("jobTitle")));
            dto.setCompany(asString(map.get("company")));
            dto.setCity(asString(map.get("city")));
            dto.setState(asString(map.get("state")));
            dto.setCountry(asString(map.get("country")));
            dto.setLocation(asString(map.get("location")));
            dto.setPersonalEmail(asString(map.get("personalEmail")));
            dto.setNotes(asString(map.get("notes")));
            dto.setPriority(asString(map.get("priority")));

            Object tagsObj = map.get("tagNames");
            if (tagsObj instanceof List<?> rawList) {
                List<String> tagList = rawList.stream()
                        .filter(Objects::nonNull)
                        .map(Object::toString)
                        .map(String::trim)
                        .filter(s -> !s.isBlank())
                        .collect(Collectors.toList());
                dto.setTagNames(tagList);
            }
            return dto;
        } catch (Exception e) {
            log.error("Failed to parse Gemini response: {}", e.getMessage());
            throw new RuntimeException("Failed to parse AI response: " + e.getMessage(), e);
        }
    }

    private String extractJsonObject(String text) {
        String cleaned = text.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "").trim();
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start != -1 && end > start) {
            return cleaned.substring(start, end + 1);
        }
        return cleaned;
    }

    private String asString(Object val) {
        if (val == null) return null;
        String s = val.toString().trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }

    private String buildPromptForProfileText(String linkedinUrl, String nameHint, String rawText, List<String> existingTags) {
        String truncated = rawText.length() > 14000 ? rawText.substring(0, 14000) : rawText;
        return """
                You are an expert B2B CRM data extractor. Extract structured lead details from the LinkedIn profile content below.
                Return ONLY a valid JSON object matching this exact schema (use null for unknown fields, do not invent facts):
                {
                  "name": "Full Name",
                  "headline": "Short professional headline",
                  "summary": "Concise 2-3 sentence professional background summary",
                  "jobTitle": "Current job title or role",
                  "company": "Current company or startup name",
                  "city": "City",
                  "state": "State/Province",
                  "country": "Country",
                  "location": "Full location string",
                  "personalEmail": "Email if present, else null",
                  "notes": "Education (college, degree, graduation year) and notable past roles/highlights",
                  "priority": "HOT or WARM or COLD (default WARM; HOT for founders/CXOs/investors)",
                  "tagNames": ["2-4 relevant tags"]
                }

                Existing CRM tags to reuse when applicable: %s
                LinkedIn URL: %s
                Name hint (if provided): %s

                Profile Data:
                %s
                """.formatted(
                String.join(", ", existingTags),
                linkedinUrl != null ? linkedinUrl : "N/A",
                nameHint != null ? nameHint : "N/A",
                truncated
        );
    }

    private String buildPromptForGoogleSearch(String linkedinUrl, String nameHint, List<String> existingTags) {
        return """
                You are an expert B2B CRM researcher. Use Google Search to look up public professional details for this person:
                LinkedIn URL: %s
                Name hint: %s

                Search for their current role, company, location, education (e.g. IIT/IIM/college), and startup/career background.
                Return ONLY a valid JSON object (no extra commentary) matching this exact schema (use null if genuinely not found, never fabricate):
                {
                  "name": "Full Name",
                  "headline": "Short professional headline",
                  "summary": "Concise 2-3 sentence professional summary based on verified public info",
                  "jobTitle": "Current job title or role",
                  "company": "Current company or startup name",
                  "city": "City",
                  "state": "State/Province",
                  "country": "Country",
                  "location": "Full location string",
                  "personalEmail": "Public email if found, else null",
                  "notes": "Education (college, degree, batch) and notable career highlights",
                  "priority": "HOT or WARM or COLD (default WARM; HOT for founders/CXOs/investors)",
                  "tagNames": ["2-4 relevant tags"]
                }

                Existing CRM tags to reuse when applicable: %s
                """.formatted(
                linkedinUrl != null ? linkedinUrl : "N/A",
                nameHint != null ? nameHint : "N/A",
                String.join(", ", existingTags)
        );
    }
}
