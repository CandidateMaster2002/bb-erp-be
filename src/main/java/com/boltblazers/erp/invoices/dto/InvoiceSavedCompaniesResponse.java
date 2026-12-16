package com.boltblazers.erp.invoices.dto;

import lombok.*;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceSavedCompaniesResponse {
    private List<InvoiceCompanyDto> sellers;
    private List<InvoiceCompanyDto> clients;
}
