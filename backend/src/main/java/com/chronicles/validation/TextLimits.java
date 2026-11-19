package com.chronicles.validation;

/**
 * Escala única de limites de tamanho de textos e estruturas JSON no backend.
 * O arquivo frontend/src/constants/textLimits.ts espelha esses valores (plano 05);
 * qualquer alteração deve ser realizada em ambos simultaneamente.
 */
public final class TextLimits {

    private TextLimits() {
    }

    public static final int CODE = 20;
    public static final int SHORT = 50;
    public static final int REWARD_ITEM = 100;
    public static final int NOTE_TITLE = 200;
    public static final int DESCRIPTION = 300;
    public static final int FEEDBACK = 2_000;
    public static final int LINK = 2_048;
    public static final int NOTE_CONTENT = 10_000;
    public static final int LONG = 50_000;
    public static final int CURRENCY = 10;
    public static final int CONTRACT_STATUS = 20;

    public static final int DATA_JSON_BYTES = 65_536;      // 64 KB
    public static final int SHEET_JSON_BYTES = 524_288;    // 512 KB
}
