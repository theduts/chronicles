package com.chronicles.ai.dto;

import com.chronicles.ai.AiAssistMode;
import com.chronicles.ai.AiProvider;
import com.chronicles.ai.AiStyle;
import com.chronicles.ai.AiTargetType;
import com.chronicles.ai.AiTextLength;
import com.chronicles.ai.AiTone;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;

import java.util.Map;

@Getter
public class AiAssistRequest {

    public static final int MAX_IMPROVE_INPUT_CHARS = 15_000;

    @NotNull(message = "Selecione um provedor de IA.")
    private AiProvider provider;

    @NotBlank(message = "Informe o modelo de IA.")
    @Size(max = 100, message = "O identificador do modelo excede o limite de 100 caracteres.")
    private String model;

    @NotNull(message = "Informe o campo alvo da geração.")
    private AiTargetType targetType;

    @NotNull(message = "Informe o modo (GENERATE ou IMPROVE).")
    private AiAssistMode mode;

    private AiTextLength length = AiTextLength.MEDIUM;
    private AiTone tone = AiTone.NEUTRAL;
    private AiStyle style = AiStyle.NARRATIVE;

    @Size(max = MAX_IMPROVE_INPUT_CHARS, message = "O texto atual excede o limite máximo de 15.000 caracteres para melhoria com IA.")
    private String currentText;

    @Size(max = 300, message = "A instrução adicional não pode exceder 300 caracteres.")
    private String instruction;

    private Map<String, Object> context;

    public void setProvider(AiProvider provider) {
        this.provider = provider;
    }

    public void setModel(String model) {
        this.model = model != null ? model.trim() : null;
    }

    public void setTargetType(AiTargetType targetType) {
        this.targetType = targetType;
    }

    public void setMode(AiAssistMode mode) {
        this.mode = mode;
    }

    public void setLength(AiTextLength length) {
        this.length = length != null ? length : AiTextLength.MEDIUM;
    }

    public void setTone(AiTone tone) {
        this.tone = tone != null ? tone : AiTone.NEUTRAL;
    }

    public void setStyle(AiStyle style) {
        this.style = style != null ? style : AiStyle.NARRATIVE;
    }

    public void setCurrentText(String currentText) {
        this.currentText = currentText;
    }

    public void setInstruction(String instruction) {
        this.instruction = instruction != null ? instruction.trim() : null;
    }

    public void setContext(Map<String, Object> context) {
        this.context = context;
    }
}
