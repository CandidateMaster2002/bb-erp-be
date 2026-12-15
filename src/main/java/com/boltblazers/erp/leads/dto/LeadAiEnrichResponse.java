package com.boltblazers.erp.leads.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeadAiEnrichResponse {
    private LeadQuickAddRequest extracted;
    private String sourceMethod;
    private LeadResponse savedLead;
    private Long duplicateLeadId;
    private String message;
}
