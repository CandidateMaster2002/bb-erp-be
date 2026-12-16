package com.boltblazers.erp.invoices;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InvoiceCompanyRepository extends JpaRepository<InvoiceCompany, Long> {
    Optional<InvoiceCompany> findByRoleAndDedupKey(String role, String dedupKey);
    List<InvoiceCompany> findByRoleOrderByUpdatedAtDesc(String role);
}
