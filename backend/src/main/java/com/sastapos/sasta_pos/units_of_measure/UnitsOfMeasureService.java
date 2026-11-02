package com.sastapos.sasta_pos.units_of_measure;

import com.sastapos.sasta_pos.product.ProductRepository;
import com.sastapos.sasta_pos.product.dto.PageResponse;
import com.sastapos.sasta_pos.units_of_measure.dto.CreateUnitsOfMeasureRequest;
import com.sastapos.sasta_pos.units_of_measure.dto.UnitsOfMeasureDTO;
import com.sastapos.sasta_pos.units_of_measure.dto.UpdateUnitsOfMeasureRequest;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class UnitsOfMeasureService {

    static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "name",
            "code", "code",
            "allowsFraction", "allowsFraction",
            "isActive", "isActive",
            "isFbrStandard", "isFbrStandard",
            "conversionFactor", "conversionFactor",
            "dateCreated", "dateCreated",
            "lastUpdated", "lastUpdated");

    private final UnitsOfMeasureRepository unitsOfMeasureRepository;
    private final ProductRepository productRepository;

    public record UnitsOfMeasureFilter(String search, String name, String code, Boolean isActive,
            Boolean allowsFraction, Boolean isFbrStandard, String fbrUomCode,
            OffsetDateTime createdFrom, OffsetDateTime createdTo,
            OffsetDateTime updatedFrom, OffsetDateTime updatedTo) {
    }

    @Transactional(readOnly = true)
    public PageResponse<UnitsOfMeasureDTO> findAll(final UnitsOfMeasureFilter filter, final int page,
            final int size, final String sortBy, final String sortDir) {
        validateRange("createdFrom", filter.createdFrom(), "createdTo", filter.createdTo());
        validateRange("updatedFrom", filter.updatedFrom(), "updatedTo", filter.updatedTo());
        if (page < 0) {
            throw new BadRequestException("page must be >= 0");
        }
        if (size < 1) {
            throw new BadRequestException("size must be >= 1");
        }
        final String sortField = SORTABLE_FIELDS.get(sortBy);
        if (sortField == null) {
            throw new BadRequestException("sortBy must be one of " + SORTABLE_FIELDS.keySet().stream().sorted().toList());
        }
        final Sort.Direction direction = switch (sortDir.toLowerCase(Locale.ROOT)) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw new BadRequestException("sortDir must be 'asc' or 'desc'");
        };

        final PageRequest pageable = PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE),
                Sort.by(direction, sortField).and(Sort.by("id")));
        return PageResponse.of(unitsOfMeasureRepository.findAll(buildSpecification(filter), pageable)
                .map(this::mapToDTO));
    }

    @Transactional(readOnly = true)
    public UnitsOfMeasureDTO getById(final UUID id) {
        final UnitsOfMeasure unit = unitsOfMeasureRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Unit of measure not found: " + id));
        return mapToDTO(unit);
    }

    @Transactional
    public UnitsOfMeasureDTO create(final User user, final CreateUnitsOfMeasureRequest request) {
        requireGlobalAdmin(user);

        final String code = request.getCode().trim();
        final String name = request.getName().trim();

        if (unitsOfMeasureRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("Unit with code '" + code + "' already exists");
        }
        if (unitsOfMeasureRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Unit with name '" + name + "' already exists");
        }

        final UnitsOfMeasure unit = new UnitsOfMeasure();
        unit.setCode(code);
        unit.setName(name);
        unit.setAllowsFraction(request.getAllowsFraction() != null ? request.getAllowsFraction() : true);
        unit.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        final boolean isFbr = Boolean.TRUE.equals(request.getIsFbrStandard());
        unit.setIsFbrStandard(isFbr);

        if (isFbr) {
            if (request.getBaseUnitId() != null) {
                throw new BadRequestException("Statutory FBR base unit cannot have a base unit");
            }
            unit.setBaseUnit(null);
            unit.setConversionFactor(BigDecimal.ONE.setScale(6));
            unit.setFbrUomCode(request.getFbrUomCode());
            unit.setFbrUomDescription(request.getFbrUomDescription());
        } else {
            // Packaging unit
            if (request.getBaseUnitId() == null) {
                throw new BadRequestException("Wholesale packaging unit must specify a baseUnitId");
            }
            final UnitsOfMeasure baseUnit = unitsOfMeasureRepository.findById(request.getBaseUnitId())
                    .orElseThrow(() -> new BadRequestException("Base unit not found: " + request.getBaseUnitId()));
            unit.setBaseUnit(baseUnit);

            final BigDecimal factor = request.getConversionFactor() != null ? request.getConversionFactor() : BigDecimal.ONE;
            if (factor.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("Conversion factor must be greater than zero");
            }
            unit.setConversionFactor(factor.setScale(6));

            unit.setFbrUomCode(StringUtils.hasText(request.getFbrUomCode())
                    ? request.getFbrUomCode().trim() : baseUnit.getFbrUomCode());
            unit.setFbrUomDescription(StringUtils.hasText(request.getFbrUomDescription())
                    ? request.getFbrUomDescription().trim() : baseUnit.getFbrUomDescription());
        }

        return mapToDTO(unitsOfMeasureRepository.save(unit));
    }

    @Transactional
    public UnitsOfMeasureDTO update(final User user, final UUID id, final UpdateUnitsOfMeasureRequest request) {
        requireGlobalAdmin(user);

        final UnitsOfMeasure unit = unitsOfMeasureRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Unit of measure not found: " + id));

        if (Boolean.TRUE.equals(unit.getIsFbrStandard())) {
            // Statutory base units have locked immutable statutory properties
            if (request.getBaseUnitId() != null) {
                throw new BadRequestException("Cannot assign a baseUnit to statutory FBR base unit");
            }
            if (request.getConversionFactor() != null && request.getConversionFactor().compareTo(BigDecimal.ONE) != 0) {
                throw new BadRequestException("Conversion factor of statutory FBR base unit must remain 1.0");
            }
            if (request.getFbrUomCode() != null && !request.getFbrUomCode().equals(unit.getFbrUomCode())) {
                throw new BadRequestException("Cannot alter official FBR UoM code of statutory base unit");
            }
            if (request.getFbrUomDescription() != null && !request.getFbrUomDescription().equals(unit.getFbrUomDescription())) {
                throw new BadRequestException("Cannot alter official FBR UoM description of statutory base unit");
            }
        } else {
            // Commercial packaging unit
            if (request.getBaseUnitId() != null) {
                final UnitsOfMeasure baseUnit = unitsOfMeasureRepository.findById(request.getBaseUnitId())
                        .orElseThrow(() -> new BadRequestException("Base unit not found: " + request.getBaseUnitId()));
                if (baseUnit.getId().equals(unit.getId())) {
                    throw new BadRequestException("Unit cannot be its own base unit");
                }
                unit.setBaseUnit(baseUnit);
            }
            if (request.getConversionFactor() != null) {
                if (request.getConversionFactor().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BadRequestException("Conversion factor must be greater than zero");
                }
                unit.setConversionFactor(request.getConversionFactor().setScale(6));
            }
            if (request.getFbrUomCode() != null) {
                unit.setFbrUomCode(request.getFbrUomCode().trim());
            }
            if (request.getFbrUomDescription() != null) {
                unit.setFbrUomDescription(request.getFbrUomDescription().trim());
            }
        }

        if (StringUtils.hasText(request.getName())) {
            final String newName = request.getName().trim();
            if (unitsOfMeasureRepository.existsByNameIgnoreCaseAndIdNot(newName, id)) {
                throw new ConflictException("Unit with name '" + newName + "' already exists");
            }
            unit.setName(newName);
        }
        if (request.getAllowsFraction() != null) {
            unit.setAllowsFraction(request.getAllowsFraction());
        }
        if (request.getIsActive() != null) {
            unit.setIsActive(request.getIsActive());
        }

        return mapToDTO(unitsOfMeasureRepository.save(unit));
    }

    @Transactional
    public void delete(final User user, final UUID id) {
        requireGlobalAdmin(user);

        final UnitsOfMeasure unit = unitsOfMeasureRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Unit of measure not found: " + id));

        if (Boolean.TRUE.equals(unit.getIsFbrStandard())) {
            throw new BadRequestException("Statutory FBR base units cannot be deleted");
        }

        if (unitsOfMeasureRepository.existsByBaseUnitId(id)) {
            throw new BadRequestException("Cannot delete unit referenced as a base unit by packaging units");
        }

        if (productRepository.existsByUnitsOfMeasureId(id)) {
            throw new BadRequestException("Cannot delete unit referenced by products");
        }

        unitsOfMeasureRepository.delete(unit);
    }

    private void requireGlobalAdmin(final User user) {
        if (user == null || user.getRole() != UserRole.GLOBAL_ADMIN) {
            throw new ForbiddenException("Only a global administrator can perform this action");
        }
    }

    private Specification<UnitsOfMeasure> buildSpecification(final UnitsOfMeasureFilter filter) {
        return (root, query, cb) -> {
            final List<Predicate> predicates = new ArrayList<>();
            if (StringUtils.hasText(filter.search())) {
                final String pattern = "%" + escapeLike(filter.search().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("code")), pattern, '\\'),
                        cb.like(cb.lower(root.get("fbrUomCode")), pattern, '\\'),
                        cb.like(cb.lower(root.get("fbrUomDescription")), pattern, '\\')));
            }
            if (StringUtils.hasText(filter.name())) {
                predicates.add(cb.like(cb.lower(root.get("name")),
                        "%" + escapeLike(filter.name().trim().toLowerCase(Locale.ROOT)) + "%", '\\'));
            }
            if (StringUtils.hasText(filter.code())) {
                predicates.add(cb.like(cb.lower(root.get("code")),
                        "%" + escapeLike(filter.code().trim().toLowerCase(Locale.ROOT)) + "%", '\\'));
            }
            if (StringUtils.hasText(filter.fbrUomCode())) {
                predicates.add(cb.like(cb.lower(root.get("fbrUomCode")),
                        "%" + escapeLike(filter.fbrUomCode().trim().toLowerCase(Locale.ROOT)) + "%", '\\'));
            }
            if (filter.isActive() != null) {
                predicates.add(cb.equal(root.get("isActive"), filter.isActive()));
            }
            if (filter.allowsFraction() != null) {
                predicates.add(cb.equal(root.get("allowsFraction"), filter.allowsFraction()));
            }
            if (filter.isFbrStandard() != null) {
                predicates.add(cb.equal(root.get("isFbrStandard"), filter.isFbrStandard()));
            }
            if (filter.createdFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("dateCreated"), filter.createdFrom()));
            }
            if (filter.createdTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("dateCreated"), filter.createdTo()));
            }
            if (filter.updatedFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("lastUpdated"), filter.updatedFrom()));
            }
            if (filter.updatedTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("lastUpdated"), filter.updatedTo()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escapeLike(final String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static void validateRange(final String fromName, final OffsetDateTime from, final String toName,
            final OffsetDateTime to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException(fromName + " must be <= " + toName);
        }
    }

    public UnitsOfMeasureDTO mapToDTO(final UnitsOfMeasure unit) {
        final UnitsOfMeasureDTO dto = new UnitsOfMeasureDTO();
        dto.setId(unit.getId());
        dto.setName(unit.getName());
        dto.setCode(unit.getCode());
        dto.setAllowsFraction(unit.getAllowsFraction());
        dto.setIsActive(unit.getIsActive());
        dto.setFbrUomCode(unit.getFbrUomCode());
        dto.setFbrUomDescription(unit.getFbrUomDescription());
        dto.setIsFbrStandard(unit.getIsFbrStandard());
        if (unit.getBaseUnit() != null) {
            dto.setBaseUnitId(unit.getBaseUnit().getId());
            dto.setBaseUnitCode(unit.getBaseUnit().getCode());
        }
        dto.setConversionFactor(unit.getConversionFactor());
        dto.setDateCreated(unit.getDateCreated());
        dto.setLastUpdated(unit.getLastUpdated());
        return dto;
    }

}
