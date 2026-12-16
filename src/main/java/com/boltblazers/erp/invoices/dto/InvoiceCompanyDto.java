package com.boltblazers.erp.invoices.dto;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceCompanyDto {
    private Long id;
    private String role;
    private String companyName;
    private String contactName;
    private String gstin;
    private String address;
    private String city;
    private String state;
    private String stateCode;
    private String pincode;
    private String country;
    private String placeOfSupply;
    private String phone;
    private String email;
    private String accountHolderName;
    private String bankName;
    private String accountNumber;
    private String ifscCode;
    private String upiId;
}
