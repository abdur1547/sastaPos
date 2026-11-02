package com.sastapos.sasta_pos.tax_rule;

import com.sastapos.sasta_pos.tax_rule.dto.CreateTaxRuleRequest;
import com.sastapos.sasta_pos.tax_rule.dto.TaxRuleDTO;
import com.sastapos.sasta_pos.tax_rule.dto.UpdateTaxRuleRequest;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class TaxRuleService {

    private final TaxRuleRepository taxRuleRepository;

    @Transactional(readOnly = true)
    public List<TaxRuleDTO> getCurrentRules() {
        return taxRuleRepository.findActiveRulesAsOf(LocalDate.now())
                .stream().map(this::mapToDTO).toList();
    }

    @Transactional(readOnly = true)
    public List<TaxRuleDTO> getRules(final LocalDate asOf) {
        final List<TaxRule> rules;
        if (asOf != null) {
            rules = taxRuleRepository.findActiveRulesAsOf(asOf);
        } else {
            rules = taxRuleRepository.findAllByOrderByCodeAsc();
        }
        return rules.stream().map(this::mapToDTO).toList();
    }

    @Transactional(readOnly = true)
    public TaxRuleDTO getById(final UUID id) {
        final TaxRule rule = taxRuleRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tax rule not found: " + id));
        return mapToDTO(rule);
    }

    @Transactional
    public TaxRuleDTO create(final User user, final CreateTaxRuleRequest request) {
        requireGlobalAdmin(user);

        final String code = request.getCode().trim();
        if (taxRuleRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("Tax rule with code '" + code + "' already exists");
        }

        if (request.getEffectiveTo() != null && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new BadRequestException("effectiveTo must be >= effectiveFrom");
        }

        final TaxRule rule = new TaxRule();
        rule.setCode(code);
        rule.setName(request.getName().trim());
        rule.setTaxType(request.getTaxType().trim());
        rule.setRate(request.getRate());
        rule.setCalculationBasis(StringUtils.hasText(request.getCalculationBasis())
                ? request.getCalculationBasis().trim() : "VALUE");
        rule.setAppliesToUnregisteredOnly(Boolean.TRUE.equals(request.getAppliesToUnregisteredOnly()));
        rule.setAppliesToWithholdingAgentsOnly(Boolean.TRUE.equals(request.getAppliesToWithholdingAgentsOnly()));
        rule.setTaxpayerCategory(StringUtils.hasText(request.getTaxpayerCategory())
                ? request.getTaxpayerCategory().trim() : "ALL");
        rule.setEffectiveFrom(request.getEffectiveFrom());
        rule.setEffectiveTo(request.getEffectiveTo());
        rule.setSroReference(request.getSroReference());
        rule.setJurisdiction(StringUtils.hasText(request.getJurisdiction())
                ? request.getJurisdiction().trim() : "FEDERAL_FBR");
        rule.setIsDefault(Boolean.TRUE.equals(request.getIsDefault()));

        return mapToDTO(taxRuleRepository.save(rule));
    }

    @Transactional
    public TaxRuleDTO update(final User user, final UUID id, final UpdateTaxRuleRequest request) {
        requireGlobalAdmin(user);

        final TaxRule rule = taxRuleRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tax rule not found: " + id));

        final LocalDate effectiveFrom = request.getEffectiveFrom() != null ? request.getEffectiveFrom() : rule.getEffectiveFrom();
        final LocalDate effectiveTo = request.getEffectiveTo() != null ? request.getEffectiveTo() : rule.getEffectiveTo();
        if (effectiveTo != null && effectiveTo.isBefore(effectiveFrom)) {
            throw new BadRequestException("effectiveTo must be >= effectiveFrom");
        }

        if (StringUtils.hasText(request.getName())) {
            rule.setName(request.getName().trim());
        }
        if (StringUtils.hasText(request.getTaxType())) {
            rule.setTaxType(request.getTaxType().trim());
        }
        if (request.getRate() != null) {
            rule.setRate(request.getRate());
        }
        if (StringUtils.hasText(request.getCalculationBasis())) {
            rule.setCalculationBasis(request.getCalculationBasis().trim());
        }
        if (request.getAppliesToUnregisteredOnly() != null) {
            rule.setAppliesToUnregisteredOnly(request.getAppliesToUnregisteredOnly());
        }
        if (request.getAppliesToWithholdingAgentsOnly() != null) {
            rule.setAppliesToWithholdingAgentsOnly(request.getAppliesToWithholdingAgentsOnly());
        }
        if (StringUtils.hasText(request.getTaxpayerCategory())) {
            rule.setTaxpayerCategory(request.getTaxpayerCategory().trim());
        }
        if (request.getEffectiveFrom() != null) {
            rule.setEffectiveFrom(request.getEffectiveFrom());
        }
        if (request.getEffectiveTo() != null) {
            rule.setEffectiveTo(request.getEffectiveTo());
        }
        if (request.getSroReference() != null) {
            rule.setSroReference(request.getSroReference());
        }
        if (StringUtils.hasText(request.getJurisdiction())) {
            rule.setJurisdiction(request.getJurisdiction().trim());
        }
        if (request.getIsDefault() != null) {
            rule.setIsDefault(request.getIsDefault());
        }

        return mapToDTO(taxRuleRepository.save(rule));
    }

    @Transactional
    public void delete(final User user, final UUID id) {
        requireGlobalAdmin(user);

        final TaxRule rule = taxRuleRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tax rule not found: " + id));

        taxRuleRepository.delete(rule);
    }

    private void requireGlobalAdmin(final User user) {
        if (user == null || user.getRole() != UserRole.GLOBAL_ADMIN) {
            throw new ForbiddenException("Only a global administrator can perform this action");
        }
    }

    public TaxRuleDTO mapToDTO(final TaxRule rule) {
        final TaxRuleDTO dto = new TaxRuleDTO();
        dto.setId(rule.getId());
        dto.setCode(rule.getCode());
        dto.setName(rule.getName());
        dto.setTaxType(rule.getTaxType());
        dto.setRate(rule.getRate());
        dto.setCalculationBasis(rule.getCalculationBasis());
        dto.setAppliesToUnregisteredOnly(rule.getAppliesToUnregisteredOnly());
        dto.setAppliesToWithholdingAgentsOnly(rule.getAppliesToWithholdingAgentsOnly());
        dto.setTaxpayerCategory(rule.getTaxpayerCategory());
        dto.setEffectiveFrom(rule.getEffectiveFrom());
        dto.setEffectiveTo(rule.getEffectiveTo());
        dto.setSroReference(rule.getSroReference());
        dto.setJurisdiction(rule.getJurisdiction());
        dto.setIsDefault(rule.getIsDefault());
        dto.setDateCreated(rule.getDateCreated());
        dto.setLastUpdated(rule.getLastUpdated());
        return dto;
    }

}

