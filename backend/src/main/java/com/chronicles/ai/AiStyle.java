package com.chronicles.ai;

public enum AiStyle {
    NARRATIVE("narrativo fluido, como um relato envolvente de RPG"),
    DESCRIPTIVE("descritivo e sensorial, destacando imagens, detalhes e atmosfera"),
    CONCISE("objetivo, direto e prático para consulta rápida em mesa"),
    LITERARY("literário e poético, com vocabulário rico sem perder clareza");

    private final String promptInstruction;

    AiStyle(String promptInstruction) {
        this.promptInstruction = promptInstruction;
    }

    public String getPromptInstruction() {
        return promptInstruction;
    }
}
