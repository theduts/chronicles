package com.chronicles.ai;

public enum AiTone {
    NEUTRAL("neutro e equilibrado"),
    DARK("sombrio, denso e atmosférico"),
    EPIC("épico, grandioso e heroico"),
    MYSTERIOUS("misterioso, enigmático e cheio de intriga"),
    DRAMATIC("dramático, intenso e emocional"),
    LIGHT("leve, aventuresco e acessível");

    private final String promptInstruction;

    AiTone(String promptInstruction) {
        this.promptInstruction = promptInstruction;
    }

    public String getPromptInstruction() {
        return promptInstruction;
    }
}
