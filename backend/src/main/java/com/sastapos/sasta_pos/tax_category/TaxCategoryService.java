package com.sastapos.sasta_pos.tax_category;

import com.sastapos.sasta_pos.events.BeforeDeleteStore;
import com.sastapos.sasta_pos.tax_category.dto.CreateTaxCategoryRequest;
import com.sastapos.sasta_pos.tax_category.dto.TaxCategoryDTO;
import com.sastapos.sasta_pos.tax_category.dto.UpdateTaxCategoryRequest;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import com.sastapos.sasta_pos.util.ReferencedException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class TaxCategoryService {

    private final TaxCategoryRepository taxCategoryRepository;

    @EventListener(BeforeDeleteStore.class)
    public void on(final BeforeDeleteStore event) {
        final ReferencedException referencedException = new ReferencedException();
        final TaxCategory storeTaxCategory = taxCategoryRepository.findFirstByStoreId(event.getId());
        if (storeTaxCategory != null) {
            referencedException.setKey("store.taxCategory.store.referenced");
            referencedException.addParam(storeTaxCategory.getId());
            throw referencedException;
        }
    }

    @Transactional(readOnly = true)
    public List<TaxCategoryDTO> findAll(final Boolean isActive) {
        final List<TaxCategory> categories;
        if (Boolean.TRUE.equals(isActive)) {
            categories = taxCategoryRepository.findAllByIsActiveTrue();
        } else {
            categories = taxCategoryRepository.findAllByOrderByCodeAsc();
        }
        return categories.stream().map(this::mapToDTO).toList();
    }

    @Transactional(readOnly = true)
    public TaxCategoryDTO getById(final UUID id) {
        final TaxCategory category = taxCategoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tax category not found: " + id));
        return mapToDTO(category);
    }

    @Transactional
    public TaxCategoryDTO create(final User user, final CreateTaxCategoryRequest request) {
        requireGlobalAdmin(user);

        final String code = request.getCode().trim();
        final String name = request.getName().trim();

        if (taxCategoryRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("Tax category with code '" + code + "' already exists");
        }
        if (taxCategoryRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Tax category with name '" + name + "' already exists");
        }

        final TaxCategory category = new TaxCategory();
        category.setCode(code);
        category.setName(name);
        category.setRate(request.getRate());
        category.setCalculationType(StringUtils.hasText(request.getCalculationType())
                ? request.getCalculationType().trim() : "PERCENTAGE");
        category.setTaxType(StringUtils.hasText(request.getTaxType())
                ? request.getTaxType().trim() : "SALES_TAX");
        category.setScope(StringUtils.hasText(request.getScope())
                ? request.getScope().trim() : "FEDERAL_FBR");
        category.setIsExempt(Boolean.TRUE.equals(request.getIsExempt()));
        category.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
        category.setEffectiveFrom(request.getEffectiveFrom());
        category.setEffectiveTo(request.getEffectiveTo());

        return mapToDTO(taxCategoryRepository.save(category));
    }

    @Transactional
    public TaxCategoryDTO update(final User user, final UUID id, final UpdateTaxCategoryRequest request) {
        requireGlobalAdmin(user);

        final TaxCategory category = taxCategoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tax category not found: " + id));

        if (StringUtils.hasText(request.getName())) {
            final String newName = request.getName().trim();
            if (taxCategoryRepository.existsByNameIgnoreCaseAndIdNot(newName, id)) {
                throw new ConflictException("Tax category with name '" + newName + "' already exists");
            }
            category.setName(newName);
        }

        if (request.getRate() != null) {
            category.setRate(request.getRate());
        }
        if (StringUtils.hasText(request.getCalculationType())) {
            category.setCalculationType(request.getCalculationType().trim());
        }
        if (StringUtils.hasText(request.getTaxType())) {
            category.setTaxType(request.getTaxType().trim());
        }
        if (StringUtils.hasText(request.getScope())) {
            category.setScope(request.getScope().trim());
        }
        if (request.getIsExempt() != null) {
            category.setIsExempt(request.getIsExempt());
        }
        if (request.getIsActive() != null) {
            category.setIsActive(request.getIsActive());
        }
        if (request.getEffectiveFrom() != null) {
            category.setEffectiveFrom(request.getEffectiveFrom());
        }
        if (request.getEffectiveTo() != null) {
            category.setEffectiveTo(request.getEffectiveTo());
        }

        return mapToDTO(taxCategoryRepository.save(category));
    }

    @Transactional
    public void delete(final User user, final UUID id) {
        requireGlobalAdmin(user);

        final TaxCategory category = taxCategoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tax category not found: " + id));

        taxCategoryRepository.delete(category);
    }

    private void requireGlobalAdmin(final User user) {
        if (user == null || user.getRole() != UserRole.GLOBAL_ADMIN) {
            throw new ForbiddenException("Only a global administrator can perform this action");
        }
    }

    public TaxCategoryDTO mapToDTO(final TaxCategory category) {
        final TaxCategoryDTO dto = new TaxCategoryDTO();
        dto.setId(category.getId());
        dto.setName(category.getName());
        dto.setCode(category.getCode());
        dto.setRate(category.getRate());
        dto.setCalculationType(category.getCalculationType());
        dto.setTaxType(category.getTaxType());
        dto.setScope(category.getScope());
        dto.setIsExempt(category.getIsExempt());
        dto.setIsActive(category.getIsActive());
        dto.setEffectiveFrom(category.getEffectiveFrom());
        dto.setEffectiveTo(category.getEffectiveTo());
        if (category.getStore() != null) {
            dto.setStoreId(category.getStore().getId());
        }
        dto.setDateCreated(category.getDateCreated());
        dto.setLastUpdated(category.getLastUpdated());
        return dto;
    }

}
