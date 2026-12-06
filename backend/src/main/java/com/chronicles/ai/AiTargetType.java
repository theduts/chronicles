package com.chronicles.ai;

import com.chronicles.validation.TextLimits;

/**
 * Campos de texto livre elegíveis na v1 do Assistente de IA, com teto derivado diretamente
 * de {@link TextLimits} (fonte única de verdade).
 */
public enum AiTargetType {
    CHARACTER_BACKGROUND(
            "Background / História do Personagem",
            "Escreva a história de origem e trajetória de um personagem de RPG (sistema Daemon).",
            TextLimits.LONG
    ),
    CHRONICLE_DIARY(
            "Diário de Relato Detalhado da Crônica",
            "Escreva o relato narrativo de uma sessão de RPG para o diário de crônicas da campanha.",
            TextLimits.LONG
    ),
    CAMPAIGN_HISTORY(
            "História da Campanha",
            "Escreva a história geral, premissa e ambientação de uma campanha de RPG.",
            TextLimits.LONG
    ),
    LORE_DEITY(
            "Descrição de Divindade (Panteão)",
            "Escreva a descrição e mitologia de uma divindade do panteão da campanha.",
            TextLimits.DESCRIPTION
    ),
    LORE_FACTION(
            "Descrição de Facção",
            "Escreva a descrição, propósito e atuação de uma facção/organização da campanha.",
            TextLimits.DESCRIPTION
    ),
    LORE_LOCATION(
            "Descrição de Local (Geografia)",
            "Escreva a descrição geográfica, atmosfera e história de um local da campanha.",
            TextLimits.DESCRIPTION
    ),
    LORE_MAP(
            "Descrição de Mapa",
            "Escreva a descrição de um mapa, destacando rotas, regiões ou marcos importantes.",
            TextLimits.DESCRIPTION
    ),
    LORE_PERSONA(
            "Descrição de Persona",
            "Escreva a descrição e reputação de uma persona marcante da enciclopédia da campanha.",
            TextLimits.DESCRIPTION
    ),
    NPC_DESCRIPTION(
            "Descrição & História de NPC",
            "Escreva a descrição física, comportamento e história de um NPC da campanha.",
            TextLimits.DESCRIPTION
    ),
    BESTIARY_LORE(
            "Descrição Geral & Lore de Besta",
            "Escreva a descrição geral, ecologia e lore de uma criatura do bestiário.",
            TextLimits.DESCRIPTION
    );

    private final String label;
    private final String rolePrompt;
    private final int maxChars;

    AiTargetType(String label, String rolePrompt, int maxChars) {
        this.label = label;
        this.rolePrompt = rolePrompt;
        this.maxChars = maxChars;
    }

    public String getLabel() {
        return label;
    }

    public String getRolePrompt() {
        return rolePrompt;
    }

    public int getMaxChars() {
        return maxChars;
    }

    public boolean isCompactDescription() {
        return maxChars <= TextLimits.DESCRIPTION;
    }

    public CharRange targetRange(AiTextLength length) {
        AiTextLength effective = length != null ? length : AiTextLength.MEDIUM;
        if (isCompactDescription()) {
            return switch (effective) {
                case SHORT -> new CharRange(100, 140, "1 a 2 frases diretas");
                case MEDIUM -> new CharRange(180, 230, "1 parágrafo enxuto");
                case LONG -> new CharRange(250, 285, "1 parágrafo completo próximo ao limite");
            };
        }
        return switch (effective) {
            case SHORT -> new CharRange(600, 1_000, "1 a 2 parágrafos");
            case MEDIUM -> new CharRange(1_500, 2_500, "3 a 4 parágrafos");
            case LONG -> new CharRange(3_500, 5_500, "5 a 8 parágrafos detalhados");
        };
    }

    public int maxOutputTokens(AiTextLength length) {
        AiTextLength effective = length != null ? length : AiTextLength.MEDIUM;
        if (isCompactDescription()) {
            return switch (effective) {
                case SHORT -> 180;
                case MEDIUM -> 240;
                case LONG -> 320;
            };
        }
        return switch (effective) {
            case SHORT -> 600;
            case MEDIUM -> 1_400;
            case LONG -> 2_600;
        };
    }

    public record CharRange(int minChars, int maxChars, String structureHint) {}
}
