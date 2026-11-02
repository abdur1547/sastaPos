package com.sastapos.sasta_pos.product;

import com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure;
import com.sastapos.sasta_pos.util.BadRequestException;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Statutory FBR HS-UoM Validation Service.
 * <p>
 * Under the Pakistan Sales Tax Act 1990 and FBR Digital Invoicing API (PRAL v1.12),
 * each Pakistan Customs Tariff (PCT / HS) code is restricted to permitted statutory units
 * of measurement (UoM). This component verifies that the selected UoM's official FBR description
 * is authorized for the given PCT code.
 */
@Component
public class HsUomSchedule {

    private static final String UOM_OTHERS = "Others";

    // Standard PRAL UoM Code to Description map for fallback resolution
    private static final Map<String, String> PRAL_CODE_TO_DESC = Map.ofEntries(
            Map.entry("U1000003", "MT"),
            Map.entry("U1000005", "SET"),
            Map.entry("U1000006", "KWH"),
            Map.entry("U1000008", "40KG"),
            Map.entry("U1000009", "Liter"),
            Map.entry("U1000011", "Sq Yard"),
            Map.entry("U1000012", "Bag"),
            Map.entry("U1000013", "KG"),
            Map.entry("U1000046", "MMBTU"),
            Map.entry("U1000048", "Meter"),
            Map.entry("U1000053", "Carat"),
            Map.entry("U1000055", "Cubic Metre"),
            Map.entry("U1000057", "Dozen"),
            Map.entry("U1000059", "Gram"),
            Map.entry("U1000061", "Gallon"),
            Map.entry("U1000063", "Kilogram"),
            Map.entry("U1000065", "Pound"),
            Map.entry("U1000067", "Timber Logs"),
            Map.entry("U1000069", "Pieces"),
            Map.entry("U1000071", "Packs"),
            Map.entry("U1000073", "Pair"),
            Map.entry("U1000075", "Square Foot"),
            Map.entry("U1000077", "Square Metre"),
            Map.entry("U1000079", "Thousand Unit"),
            Map.entry("U1000081", "Mega Watt"),
            Map.entry("U1000083", "Foot"),
            Map.entry("U1000085", "Barrels"),
            Map.entry("U1000087", "Number"),
            Map.entry("U1000004", "Bill of lading"),
            Map.entry("U1000088", "Others")
    );

    public void validatePermitted(final String pctCode, final UnitsOfMeasure unit) {
        if (!StringUtils.hasText(pctCode) || unit == null) {
            return;
        }

        final String fbrUomDesc = resolveFbrUomDescription(unit);
        if (!isPermitted(pctCode, fbrUomDesc)) {
            throw new BadRequestException(String.format(
                    "Unit of measure '%s' (%s) is not permitted for PCT code '%s' under the FBR schedule",
                    unit.getName(), fbrUomDesc, pctCode));
        }
    }

    public boolean isPermitted(final String pctCode, final String fbrUomDescription) {
        if (!StringUtils.hasText(fbrUomDescription)) {
            return true;
        }
        if (UOM_OTHERS.equalsIgnoreCase(fbrUomDescription.trim())) {
            return true;
        }

        final String cleanPct = pctCode.replaceAll("[^0-9]", "");
        if (cleanPct.length() < 2) {
            return true;
        }

        final int chapter = Integer.parseInt(cleanPct.substring(0, 2));
        final String heading = cleanPct.length() >= 4 ? cleanPct.substring(0, 4) : "";
        final String desc = fbrUomDescription.trim();

        // 1. Heading-level specific rules (Energy / Utilities / Gases)
        if ("2716".equals(heading)) {
            // Electrical energy
            return Set.of("KWH", "Mega Watt", "Others").contains(desc);
        }
        if ("2711".equals(heading)) {
            // Petroleum gases and other gaseous hydrocarbons / natural gas
            return Set.of("MMBTU", "Cubic Metre", "KG", "Kilogram", "MT", "Others").contains(desc);
        }

        // 2. Chapter-level schedule rules
        if (chapter >= 1 && chapter <= 5) {
            // Live animals, meat, fish, dairy (milk), eggs (0407)
            return Set.of("KG", "Kilogram", "Gram", "Pieces", "Dozen", "Packs", "Liter", "MT", "40KG", "Number", "Others").contains(desc);
        }
        if (chapter >= 6 && chapter <= 14) {
            // Plants, vegetables, edible fruits, cereals (rice 1006), milling products (flour 1101),
            // tea/spices (0902, 0904), oil seeds
            return Set.of("KG", "Kilogram", "Gram", "40KG", "Bag", "MT", "Packs", "Pieces", "Dozen", "Pound", "Others").contains(desc);
        }
        if (chapter == 15) {
            // Animal or vegetable fats and oils (cooking oil, ghee, palm oil)
            return Set.of("Liter", "Gallon", "KG", "Kilogram", "Gram", "Packs", "Pieces", "MT", "40KG", "Others").contains(desc);
        }
        if (chapter >= 16 && chapter <= 24) {
            // Prepared foodstuffs, sugar (1701), cocoa (1806), confectionery, bakery/biscuits (1905),
            // juices (2009), food preparations (2106), beverages (2201 water, 2202 soft drinks), tobacco
            return Set.of("Pieces", "Packs", "Liter", "Gallon", "KG", "Kilogram", "Gram", "Dozen", "40KG", "Bag", "Others").contains(desc);
        }
        if (chapter >= 25 && chapter <= 27) {
            // Mineral products, salt (2501), cement, ores, mineral fuels, petroleum oils (2710)
            return Set.of("MT", "KG", "Kilogram", "Bag", "40KG", "Barrels", "Liter", "Gallon", "Gram", "Packs", "Pieces", "Others").contains(desc);
        }
        if (chapter >= 28 && chapter <= 38) {
            // Chemicals, pharmaceuticals, fertilizers, cosmetics/shampoo (3305), toothpaste (3306),
            // soaps/detergents (3401, 3402), matches (3605), disinfectants (3808)
            return Set.of("Pieces", "Packs", "KG", "Kilogram", "Gram", "Liter", "Gallon", "MT", "Dozen", "Bag", "Others").contains(desc);
        }
        if (chapter >= 39 && chapter <= 40) {
            // Plastics, shopping bags (3923), rubber
            return Set.of("Pieces", "Packs", "KG", "Kilogram", "MT", "Square Metre", "Square Foot", "Thousand Unit", "Others").contains(desc);
        }
        if (chapter >= 41 && chapter <= 43) {
            // Raw hides, skins, leather, fur
            return Set.of("Sq Yard", "Square Foot", "Square Metre", "Pieces", "KG", "Kilogram", "Others").contains(desc);
        }
        if (chapter >= 44 && chapter <= 46) {
            // Wood, timber logs, cork, basketware
            return Set.of("Timber Logs", "Cubic Metre", "Foot", "Meter", "Pieces", "Sq Yard", "Square Metre", "Square Foot", "Others").contains(desc);
        }
        if (chapter >= 47 && chapter <= 49) {
            // Paper, toilet rolls/tissues (4818), books, cartons
            return Set.of("Pieces", "Packs", "KG", "Kilogram", "Thousand Unit", "Number", "Others").contains(desc);
        }
        if (chapter >= 50 && chapter <= 63) {
            // Textiles, silk, wool, cotton, fabrics, apparel, clothing accessories
            return Set.of("Meter", "Sq Yard", "Square Metre", "KG", "Kilogram", "Pieces", "Packs", "Pair", "Others").contains(desc);
        }
        if (chapter >= 64 && chapter <= 67) {
            // Footwear, gaiters, headgear
            return Set.of("Pair", "Pieces", "Packs", "Dozen", "Others").contains(desc);
        }
        if (chapter >= 68 && chapter <= 71) {
            // Stone, plaster, cement, ceramics, glassware, precious metals, gems (7102)
            return Set.of("Bag", "MT", "KG", "Kilogram", "Carat", "Gram", "Square Foot", "Square Metre", "Pieces", "Others").contains(desc);
        }
        if (chapter >= 72 && chapter <= 83) {
            // Base metals, iron, steel, copper, aluminum, tools, cutlery
            return Set.of("MT", "KG", "Kilogram", "Pieces", "Meter", "Foot", "Number", "SET", "Others").contains(desc);
        }
        if (chapter >= 84 && chapter <= 85) {
            // Nuclear reactors, machinery, electrical machinery, sound/TV equipment, smart cards (8523)
            return Set.of("Pieces", "SET", "Number", "Packs", "Thousand Unit", "Others").contains(desc);
        }
        if (chapter >= 86 && chapter <= 89) {
            // Railway, vehicles, aircraft, ships, boats
            return Set.of("Number", "Pieces", "SET", "Bill of lading", "Others").contains(desc);
        }
        if (chapter >= 90 && chapter <= 97) {
            // Optical, photographic, medical instruments, clocks, furniture, toys
            return Set.of("Pieces", "SET", "Pair", "Packs", "Number", "Others").contains(desc);
        }

        // Catch-all for chapter 98-99 or unmapped chapters
        return true;
    }

    public String resolveFbrUomDescription(final UnitsOfMeasure unit) {
        if (StringUtils.hasText(unit.getFbrUomDescription())) {
            return unit.getFbrUomDescription().trim();
        }
        if (unit.getBaseUnit() != null && StringUtils.hasText(unit.getBaseUnit().getFbrUomDescription())) {
            return unit.getBaseUnit().getFbrUomDescription().trim();
        }
        if (StringUtils.hasText(unit.getFbrUomCode())) {
            final String desc = PRAL_CODE_TO_DESC.get(unit.getFbrUomCode().trim());
            if (desc != null) {
                return desc;
            }
        }
        return UOM_OTHERS;
    }
}

