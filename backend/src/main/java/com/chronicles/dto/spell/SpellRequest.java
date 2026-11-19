package com.chronicles.dto.spell;

import com.chronicles.validation.MaxJsonSize;
import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SpellRequest {
    @NotBlank(message = "O nome da magia é obrigatório")
    @Size(max = TextLimits.SHORT, message = "O nome da magia não pode exceder 50 caracteres")
    private String name;

    @Size(max = TextLimits.SHORT, message = "A escola ou foco não pode exceder 50 caracteres")
    private String schoolOrFocus;

    private Integer level;

    @Size(max = TextLimits.DESCRIPTION, message = "A descrição não pode exceder 300 caracteres")
    private String description;

    @MaxJsonSize(bytes = TextLimits.DATA_JSON_BYTES)
    private java.util.Map<String, Object> data;

    @Size(max = TextLimits.SHORT, message = "O sistema não pode exceder 50 caracteres")
    private String systemSlug;
}

