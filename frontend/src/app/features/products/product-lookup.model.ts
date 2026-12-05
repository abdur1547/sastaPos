import { SearchSelectOption } from "../../shared/components/search-select/search-select.model";

export interface UnitOfMeasureOption {
  readonly id: string;
  readonly name: string;
  readonly code: string;
}

/** Units as searchable choices, labelled "Name (code)" so either can be searched. */
export function toUnitSelectOptions(
  units: readonly UnitOfMeasureOption[],
): readonly SearchSelectOption[] {
  return units.map((unit) => ({
    value: unit.id,
    label: `${unit.name} (${unit.code})`,
  }));
}
