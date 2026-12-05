package com.chronicles.service;

import com.chronicles.domain.Character;
import com.chronicles.domain.CharacterCampaignBaseline;
import com.chronicles.domain.CharacterCampaignBaselineId;
import com.chronicles.domain.EntryIntegrityStatus;
import com.chronicles.repository.CharacterCampaignBaselineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Serviço folha que persiste e consulta o hash canônico aprovado por vínculo
 * {@code (character_id, campaign_id)} na tabela {@code character_campaign_baselines}.
 */
@Service
@RequiredArgsConstructor
public class CharacterBaselineService {

    private final CharacterCampaignBaselineRepository baselineRepository;
    private final CharacterSheetHashService hashService;
    private final Clock clock;

    /**
     * Grava ou sobrescreve o baseline aprovado de {@code (character.id, campaignId)}
     * usando sempre o estado oficial {@code character.getSheet()} (nunca {@code proposedSheet}).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordApprovedBaseline(Character character, UUID campaignId) {
        if (character == null || character.getId() == null || campaignId == null) {
            return;
        }
        String hash = hashService.computeHash(character);
        CharacterCampaignBaselineId id = new CharacterCampaignBaselineId(character.getId(), campaignId);
        Instant now = Instant.now(clock);

        CharacterCampaignBaseline baseline = baselineRepository.findById(id)
                .orElseGet(() -> CharacterCampaignBaseline.builder()
                        .id(id)
                        .build());
        baseline.setApprovedHash(hash);
        baseline.setUpdatedAt(now);
        baselineRepository.save(baseline);
    }

    /**
     * Compara o hash atual da ficha com o último hash aprovado para aquela campanha.
     */
    @Transactional(readOnly = true)
    public EntryIntegrityStatus evaluateEntryIntegrity(Character character, UUID targetCampaignId) {
        if (character == null || character.getId() == null || targetCampaignId == null) {
            return EntryIntegrityStatus.FIRST_ENTRY;
        }
        Optional<CharacterCampaignBaseline> existing = baselineRepository.findById(
                new CharacterCampaignBaselineId(character.getId(), targetCampaignId)
        );
        if (existing.isEmpty()) {
            return EntryIntegrityStatus.FIRST_ENTRY;
        }
        String currentHash = hashService.computeHash(character);
        String savedHash = existing.get().getApprovedHash() != null
                ? existing.get().getApprovedHash().trim()
                : "";
        return savedHash.equalsIgnoreCase(currentHash)
                ? EntryIntegrityStatus.UNCHANGED_REENTRY
                : EntryIntegrityStatus.MODIFIED_REENTRY;
    }
}
