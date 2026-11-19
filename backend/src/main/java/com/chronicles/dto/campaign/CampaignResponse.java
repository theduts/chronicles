package com.chronicles.dto.campaign;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CampaignResponse {
    private UUID id;
    private String name;
    private String dmName;
    private UUID dmId;
    private List<PlayerSummary> players;
    private String subtitulo;
    private String universo;
    private String currentAct;
    private String lore;
    private String ilustracao;
    private String illustrationKey;
    private String inviteCode;
    private Boolean isDm;

    @com.fasterxml.jackson.annotation.JsonProperty("illustrationUrl")
    public String getIllustrationUrl() {
        return this.ilustracao;
    }

    @com.fasterxml.jackson.annotation.JsonProperty("ilustration_url")
    public String getIlustrationUrl() {
        return this.ilustracao;
    }
}
