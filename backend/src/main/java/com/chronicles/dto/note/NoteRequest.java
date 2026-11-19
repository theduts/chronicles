package com.chronicles.dto.note;

import com.chronicles.validation.TextLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NoteRequest {
    @NotBlank(message = "O título da anotação é obrigatório")
    @Size(max = TextLimits.NOTE_TITLE, message = "O título da anotação não pode exceder 200 caracteres")
    private String title;

    @NotBlank(message = "O conteúdo da anotação é obrigatório")
    @Size(max = TextLimits.NOTE_CONTENT, message = "A anotação não pode exceder 10.000 caracteres")
    private String content;

    private UUID campaignId;
}

