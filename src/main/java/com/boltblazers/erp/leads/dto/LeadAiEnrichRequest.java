package com.boltblazers.erp.leads.dto;

import lombok.Data;
import java.util.List;

@Data
public class LeadAiEnrichRequest {
    private String linkedinUrl;
    private String phone;
    private String nameHint;
    private String profileText;
    private String recordType = "LEAD";
    private List<String> tagNames;
    private boolean saveImmediately = false;
}
