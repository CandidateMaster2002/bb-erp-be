package com.boltblazers.erp.invoices.service;

import com.boltblazers.erp.invoices.Invoice;
import com.boltblazers.erp.invoices.InvoiceCompany;
import com.boltblazers.erp.invoices.InvoiceCompanyRepository;
import com.boltblazers.erp.invoices.InvoiceRepository;
import com.boltblazers.erp.invoices.dto.InvoiceCompanyDto;
import com.boltblazers.erp.invoices.dto.InvoiceRequest;
import com.boltblazers.erp.invoices.dto.InvoiceResponse;
import com.boltblazers.erp.invoices.dto.InvoiceSavedCompaniesResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceCompanyRepository invoiceCompanyRepository;

    public InvoiceService(InvoiceRepository invoiceRepository, InvoiceCompanyRepository invoiceCompanyRepository) {
        this.invoiceRepository = invoiceRepository;
        this.invoiceCompanyRepository = invoiceCompanyRepository;
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> getAllInvoices() {
        return invoiceRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public InvoiceResponse getInvoiceById(Long id) {
        Invoice invoice = invoiceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Invoice not found with id: " + id));
        return mapToResponse(invoice);
    }

    public InvoiceResponse createInvoice(InvoiceRequest request) {
        Invoice invoice = new Invoice();
        applyRequestToEntity(invoice, request);
        Invoice saved = invoiceRepository.save(invoice);
        upsertCompanyProfilesFromInvoice(saved);
        return mapToResponse(saved);
    }

    public InvoiceResponse updateInvoice(Long id, InvoiceRequest request) {
        Invoice invoice = invoiceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Invoice not found with id: " + id));
        applyRequestToEntity(invoice, request);
        Invoice updated = invoiceRepository.save(invoice);
        upsertCompanyProfilesFromInvoice(updated);
        return mapToResponse(updated);
    }

    public InvoiceSavedCompaniesResponse getSavedCompanies() {
        if (invoiceCompanyRepository.count() == 0) {
            List<Invoice> existing = invoiceRepository.findAllByOrderByCreatedAtDesc();
            // Process oldest -> newest so latest invoice details win on upsert
            for (int i = existing.size() - 1; i >= 0; i--) {
                upsertCompanyProfilesFromInvoice(existing.get(i));
            }
        }

        List<InvoiceCompanyDto> sellers = invoiceCompanyRepository.findByRoleOrderByUpdatedAtDesc("SELLER")
                .stream()
                .map(this::mapCompanyToDto)
                .collect(Collectors.toList());

        List<InvoiceCompanyDto> clients = invoiceCompanyRepository.findByRoleOrderByUpdatedAtDesc("CLIENT")
                .stream()
                .map(this::mapCompanyToDto)
                .collect(Collectors.toList());

        return InvoiceSavedCompaniesResponse.builder()
                .sellers(sellers)
                .clients(clients)
                .build();
    }

    public void deleteInvoice(Long id) {
        if (!invoiceRepository.existsById(id)) {
            throw new RuntimeException("Invoice not found with id: " + id);
        }
        invoiceRepository.deleteById(id);
    }

    private void applyRequestToEntity(Invoice invoice, InvoiceRequest req) {
        invoice.setInvoiceNumber(req.getInvoiceNumber());
        invoice.setInvoiceDate(req.getInvoiceDate());
        invoice.setDueDate(req.getDueDate());
        invoice.setTerms(req.getTerms());
        invoice.setStatus(req.getStatus() != null ? req.getStatus() : "SAVED");

        // Biller
        invoice.setBillerName(req.getBillerName());
        invoice.setBillerCompany(req.getBillerCompany());
        invoice.setBillerAddress(req.getBillerAddress());
        invoice.setBillerCity(req.getBillerCity());
        invoice.setBillerState(req.getBillerState());
        invoice.setBillerPincode(req.getBillerPincode());
        invoice.setBillerCountry(req.getBillerCountry());
        invoice.setBillerGstin(req.getBillerGstin());
        invoice.setBillerPhone(req.getBillerPhone());
        invoice.setBillerEmail(req.getBillerEmail());

        // Client
        invoice.setClientName(req.getClientName());
        invoice.setClientCompany(req.getClientCompany());
        invoice.setClientAddress(req.getClientAddress());
        invoice.setClientCity(req.getClientCity());
        invoice.setClientState(req.getClientState());
        invoice.setClientPincode(req.getClientPincode());
        invoice.setClientCountry(req.getClientCountry());
        invoice.setClientGstin(req.getClientGstin());
        invoice.setClientPhone(req.getClientPhone());
        invoice.setClientEmail(req.getClientEmail());
        invoice.setPlaceOfSupply(req.getPlaceOfSupply());

        // Bank
        invoice.setAccountHolderName(req.getAccountHolderName());
        invoice.setBankName(req.getBankName());
        invoice.setAccountNumber(req.getAccountNumber());
        invoice.setIfscCode(req.getIfscCode());
        invoice.setUpiId(req.getUpiId());

        // Calculations
        invoice.setCurrency(req.getCurrency() != null ? req.getCurrency() : "INR");
        invoice.setSubtotal(req.getSubtotal());
        invoice.setTaxType(req.getTaxType());
        invoice.setTaxRate(req.getTaxRate());
        invoice.setTaxAmount(req.getTaxAmount());
        invoice.setTotalAmount(req.getTotalAmount());
        invoice.setBalanceDue(req.getBalanceDue());
        invoice.setTotalInWords(req.getTotalInWords());
        invoice.setNotes(req.getNotes());
        invoice.setTermsAndConditions(req.getTermsAndConditions());

        invoice.setItemsJson(req.getItemsJson() != null ? req.getItemsJson() : "[]");
    }

    private InvoiceResponse mapToResponse(Invoice invoice) {
        return InvoiceResponse.builder()
                .id(invoice.getId())
                .invoiceNumber(invoice.getInvoiceNumber())
                .invoiceDate(invoice.getInvoiceDate())
                .dueDate(invoice.getDueDate())
                .terms(invoice.getTerms())
                .status(invoice.getStatus())
                .billerName(invoice.getBillerName())
                .billerCompany(invoice.getBillerCompany())
                .billerAddress(invoice.getBillerAddress())
                .billerCity(invoice.getBillerCity())
                .billerState(invoice.getBillerState())
                .billerPincode(invoice.getBillerPincode())
                .billerCountry(invoice.getBillerCountry())
                .billerGstin(invoice.getBillerGstin())
                .billerPhone(invoice.getBillerPhone())
                .billerEmail(invoice.getBillerEmail())
                .clientName(invoice.getClientName())
                .clientCompany(invoice.getClientCompany())
                .clientAddress(invoice.getClientAddress())
                .clientCity(invoice.getClientCity())
                .clientState(invoice.getClientState())
                .clientPincode(invoice.getClientPincode())
                .clientCountry(invoice.getClientCountry())
                .clientGstin(invoice.getClientGstin())
                .clientPhone(invoice.getClientPhone())
                .clientEmail(invoice.getClientEmail())
                .placeOfSupply(invoice.getPlaceOfSupply())
                .accountHolderName(invoice.getAccountHolderName())
                .bankName(invoice.getBankName())
                .accountNumber(invoice.getAccountNumber())
                .ifscCode(invoice.getIfscCode())
                .upiId(invoice.getUpiId())
                .currency(invoice.getCurrency())
                .subtotal(invoice.getSubtotal())
                .taxType(invoice.getTaxType())
                .taxRate(invoice.getTaxRate())
                .taxAmount(invoice.getTaxAmount())
                .totalAmount(invoice.getTotalAmount())
                .balanceDue(invoice.getBalanceDue())
                .totalInWords(invoice.getTotalInWords())
                .notes(invoice.getNotes())
                .termsAndConditions(invoice.getTermsAndConditions())
                .itemsJson(invoice.getItemsJson())
                .createdAt(invoice.getCreatedAt())
                .updatedAt(invoice.getUpdatedAt())
                .build();
    }

    private void upsertCompanyProfilesFromInvoice(Invoice inv) {
        String sellerName = firstNonBlank(inv.getBillerCompany(), inv.getBillerName());
        String sellerGstin = normalizeUpper(inv.getBillerGstin());
        String sellerKey = buildDedupKey(sellerGstin, sellerName);
        if (sellerKey != null) {
            InvoiceCompany seller = invoiceCompanyRepository
                    .findByRoleAndDedupKey("SELLER", sellerKey)
                    .orElseGet(() -> InvoiceCompany.builder().role("SELLER").dedupKey(sellerKey).build());

            seller.setCompanyName(sellerName);
            seller.setContactName(trimOrNull(inv.getBillerName()));
            seller.setGstin(sellerGstin);
            seller.setAddress(trimOrNull(inv.getBillerAddress()));
            seller.setCity(trimOrNull(inv.getBillerCity()));
            seller.setState(trimOrNull(inv.getBillerState()));
            seller.setStateCode(extractStateCode(sellerGstin));
            seller.setPincode(trimOrNull(inv.getBillerPincode()));
            seller.setCountry(trimOrNull(inv.getBillerCountry()));
            seller.setPhone(trimOrNull(inv.getBillerPhone()));
            seller.setEmail(trimOrNull(inv.getBillerEmail()));
            seller.setAccountHolderName(trimOrNull(inv.getAccountHolderName()));
            seller.setBankName(trimOrNull(inv.getBankName()));
            seller.setAccountNumber(trimOrNull(inv.getAccountNumber()));
            seller.setIfscCode(normalizeUpper(inv.getIfscCode()));
            seller.setUpiId(trimOrNull(inv.getUpiId()));
            invoiceCompanyRepository.save(seller);
        }

        String clientCompany = firstNonBlank(inv.getClientCompany(), inv.getClientName());
        String clientGstin = normalizeUpper(inv.getClientGstin());
        String clientKey = buildDedupKey(clientGstin, clientCompany);
        if (clientKey != null) {
            InvoiceCompany client = invoiceCompanyRepository
                    .findByRoleAndDedupKey("CLIENT", clientKey)
                    .orElseGet(() -> InvoiceCompany.builder().role("CLIENT").dedupKey(clientKey).build());

            client.setCompanyName(trimOrNull(inv.getClientCompany()));
            client.setContactName(trimOrNull(inv.getClientName()));
            client.setGstin(clientGstin);
            client.setAddress(trimOrNull(inv.getClientAddress()));
            client.setCity(trimOrNull(inv.getClientCity()));
            client.setState(trimOrNull(inv.getClientState()));
            client.setStateCode(extractStateCode(clientGstin));
            client.setPincode(trimOrNull(inv.getClientPincode()));
            client.setCountry(trimOrNull(inv.getClientCountry()));
            client.setPlaceOfSupply(trimOrNull(inv.getPlaceOfSupply()));
            client.setPhone(trimOrNull(inv.getClientPhone()));
            client.setEmail(trimOrNull(inv.getClientEmail()));
            invoiceCompanyRepository.save(client);
        }
    }

    private InvoiceCompanyDto mapCompanyToDto(InvoiceCompany c) {
        return InvoiceCompanyDto.builder()
                .id(c.getId())
                .role(c.getRole())
                .companyName(c.getCompanyName())
                .contactName(c.getContactName())
                .gstin(c.getGstin())
                .address(c.getAddress())
                .city(c.getCity())
                .state(c.getState())
                .stateCode(c.getStateCode())
                .pincode(c.getPincode())
                .country(c.getCountry())
                .placeOfSupply(c.getPlaceOfSupply())
                .phone(c.getPhone())
                .email(c.getEmail())
                .accountHolderName(c.getAccountHolderName())
                .bankName(c.getBankName())
                .accountNumber(c.getAccountNumber())
                .ifscCode(c.getIfscCode())
                .upiId(c.getUpiId())
                .build();
    }

    private String buildDedupKey(String gstin, String companyName) {
        if (gstin != null && !gstin.isBlank()) {
            return "GSTIN:" + gstin.trim().toUpperCase();
        }
        if (companyName != null && !companyName.isBlank()) {
            return "NAME:" + companyName.trim().toLowerCase().replaceAll("\\s+", " ");
        }
        return null;
    }

    private String extractStateCode(String gstin) {
        if (gstin != null && gstin.length() >= 2 && Character.isDigit(gstin.charAt(0)) && Character.isDigit(gstin.charAt(1))) {
            return gstin.substring(0, 2);
        }
        return null;
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return null;
    }

    private String trimOrNull(String val) {
        if (val == null || val.isBlank()) return null;
        return val.trim();
    }

    private String normalizeUpper(String val) {
        if (val == null || val.isBlank()) return null;
        return val.trim().toUpperCase();
    }
}
