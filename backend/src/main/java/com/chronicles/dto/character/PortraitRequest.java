package com.chronicles.dto.character;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PortraitRequest {

    @NotBlank(message = "Envie uma imagem para trocar o retrato.")
    private String portraitUrl;
}
