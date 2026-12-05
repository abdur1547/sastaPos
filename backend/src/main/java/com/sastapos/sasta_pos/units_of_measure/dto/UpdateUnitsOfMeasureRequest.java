package com.sastapos.sasta_pos.units_of_measure.dto;

import lombok.Getter;
import lombok.Setter;

/** Units are FBR's fixed UOM list: only the display name and local usage flags can change. */
@Getter
@Setter
public class UpdateUnitsOfMeasureRequest {

    private String name;

    private Boolean allowsFraction;

    private Boolean isActive;

}
