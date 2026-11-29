package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignLore;
import com.chronicles.domain.CampaignNpc;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.CampaignLoreCreateDTO;
import com.chronicles.dto.CampaignLoreDTO;
import com.chronicles.media.ImageScope;
import com.chronicles.media.MediaAssetService;
import com.chronicles.media.MediaUrlBuilder;
import com.chronicles.media.StoredImageRefService;
import com.chronicles.repository.CampaignLoreRepository;
import com.chronicles.repository.CampaignNpcRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CampaignLoreService {

    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CampaignLoreRepository campaignLoreRepository;
    private final CampaignNpcRepository campaignNpcRepository;
    private final StoredImageRefService storedImageRefService;
    private final MediaUrlBuilder mediaUrlBuilder;
    private final AdminAuditLogger adminAuditLogger;

    private String linkedNpcId(String category, Map<String, Object> data) {
        if ("persona".equalsIgnoreCase(category) && data != null && data.get("npcId") != null) {
            String s = data.get("npcId").toString().trim();
            if (!s.isBlank()) {
                return s;
            }
        }
        return null;
    }

    @Transactional(readOnly = true)
    public List<CampaignLoreDTO> getLoreByCampaign(UUID campaignId, User user) {
        Campaign campaign = validateCampaignAccess(campaignId, user, false);
        boolean isDm = campaign.getDm().getId().equals(user.getId()) || user.getRole() == Role.ROLE_ADMIN;

        List<CampaignLore> items = isDm
                ? campaignLoreRepository.findByCampaignId(campaignId)
                : campaignLoreRepository.findByCampaignIdAndIsVisibleTrue(campaignId);

        Map<String, String> npcPortraits = campaignNpcRepository.findByCampaignIdOrderByCreatedAtDesc(campaignId)
                .stream()
                .filter(n -> n.getPortraitUrl() != null)
                .collect(Collectors.toMap(n -> n.getId().toString(), CampaignNpc::getPortraitUrl, (existing, replace) -> existing));

        return items.stream().map(item -> toDTO(item, isDm, npcPortraits)).toList();
    }

    @Transactional(readOnly = true)
    public CampaignLoreDTO getLoreById(UUID campaignId, UUID loreId, User user) {
        Campaign campaign = validateCampaignAccess(campaignId, user, false);
        boolean isDm = campaign.getDm().getId().equals(user.getId()) || user.getRole() == Role.ROLE_ADMIN;

        CampaignLore lore = campaignLoreRepository.findByIdAndCampaignId(loreId, campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artigo de Lore não encontrado"));

        if (!isDm && Boolean.FALSE.equals(lore.getIsVisible())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Artigo de Lore não encontrado");
        }

        return toDTO(lore, isDm);
    }

    @Transactional
    public CampaignLoreDTO createLore(UUID campaignId, CampaignLoreCreateDTO request, User user) {
        Campaign campaign = validateCampaignAccess(campaignId, user, true);

        String category = request.getCategory().trim().toLowerCase();
        Map<String, Object> data = request.getData() != null ? request.getData() : Collections.emptyMap();
        String npcIdStr = linkedNpcId(category, data);

        String resolvedImage;
        if (npcIdStr != null) {
            resolvedImage = null; // D-11: persona ligada não possui imagem própria
        } else {
            resolvedImage = storedImageRefService.resolve(
                    request.getImageUrl(),
                    null,
                    ImageScope.campaign(campaignId)
            );
        }

        CampaignLore lore = CampaignLore.builder()
                .campaign(campaign)
                .category(category)
                .title(request.getTitle().trim())
                .description(request.getDescription())
                .imageUrl(resolvedImage)
                .isVisible(request.getIsVisible() != null ? request.getIsVisible() : true)
                .data(data)
                .build();

        CampaignLore saved = campaignLoreRepository.save(lore);
        return toDTO(saved, true);
    }

    @Transactional
    public CampaignLoreDTO updateLore(UUID campaignId, UUID loreId, CampaignLoreCreateDTO request, User user) {
        Campaign campaign = validateCampaignAccess(campaignId, user, true);

        CampaignLore lore = campaignLoreRepository.findByIdAndCampaignIdForUpdate(loreId, campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artigo de Lore não encontrado"));

        String previous = lore.getImageUrl();
        String category = request.getCategory().trim().toLowerCase();
        Map<String, Object> data = request.getData() != null ? request.getData() : Collections.emptyMap();
        String npcIdStr = linkedNpcId(category, data);

        String resolvedImage;
        if (npcIdStr != null) {
            CampaignNpc npc = null;
            try {
                UUID parsedNpcId = UUID.fromString(npcIdStr);
                npc = campaignNpcRepository.findByIdAndCampaignId(parsedNpcId, campaignId).orElse(null);
            } catch (IllegalArgumentException ignored) {
            }

            if (previous != null && npc != null && previous.equals(npc.getPortraitUrl())) {
                resolvedImage = null;
            } else {
                resolvedImage = storedImageRefService.resolve(null, previous, ImageScope.campaign(campaignId));
            }
        } else {
            resolvedImage = storedImageRefService.resolve(
                    request.getImageUrl(),
                    previous,
                    ImageScope.campaign(campaignId)
            );
        }

        if (previous != null && !previous.equals(resolvedImage)) {
            adminAuditLogger.logImageRemovalIfForeignAdmin(
                    "ENTITY_IMAGE_REMOVE_ADMIN",
                    user,
                    campaign,
                    "lore",
                    lore.getId(),
                    previous
            );
        }

        lore.setCategory(category);
        lore.setTitle(request.getTitle().trim());
        lore.setDescription(request.getDescription());
        lore.setImageUrl(resolvedImage);
        if (request.getIsVisible() != null) {
            lore.setIsVisible(request.getIsVisible());
        }
        lore.setData(data);

        return toDTO(campaignLoreRepository.save(lore), true);
    }

    @Transactional
    public CampaignLoreDTO updateLoreVisibility(UUID campaignId, UUID loreId, Boolean isVisible, User user) {
        validateCampaignAccess(campaignId, user, true);

        CampaignLore lore = campaignLoreRepository.findByIdAndCampaignIdForUpdate(loreId, campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artigo de Lore não encontrado"));

        lore.setIsVisible(isVisible != null ? isVisible : true);
        return toDTO(campaignLoreRepository.save(lore), true);
    }

    @Transactional
    public void deleteLore(UUID campaignId, UUID loreId, User user) {
        Campaign campaign = validateCampaignAccess(campaignId, user, true);

        CampaignLore lore = campaignLoreRepository.findByIdAndCampaignIdForUpdate(loreId, campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artigo de Lore não encontrado"));

        String previous = lore.getImageUrl();
        String npcIdStr = linkedNpcId(lore.getCategory(), lore.getData());

        if (previous != null && !previous.isBlank()) {
            boolean isLegacyNpcCopy = false;
            if (npcIdStr != null) {
                try {
                    UUID parsedNpcId = UUID.fromString(npcIdStr);
                    CampaignNpc npc = campaignNpcRepository.findByIdAndCampaignId(parsedNpcId, campaignId).orElse(null);
                    if (npc != null && previous.equals(npc.getPortraitUrl())) {
                        isLegacyNpcCopy = true;
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }

            if (!isLegacyNpcCopy) {
                storedImageRefService.release(previous);
                adminAuditLogger.logImageRemovalIfForeignAdmin(
                        "ENTITY_IMAGE_REMOVE_ADMIN",
                        user,
                        campaign,
                        "lore",
                        lore.getId(),
                        previous
                );
            }
        }

        campaignLoreRepository.delete(lore);
    }

    private Campaign validateCampaignAccess(UUID campaignId, User user, boolean dmOnly) {
        Campaign campaign = campaignRepository.findById(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        boolean isDm = campaign.getDm().getId().equals(user.getId()) || user.getRole() == Role.ROLE_ADMIN;

        if (dmOnly) {
            if (!isDm) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre pode realizar esta operação");
            }
            return campaignRepository.findByIdForUpdate(campaignId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        }

        boolean isPlayer = campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, user.getId());
        if (!isDm && !isPlayer) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não participa desta campanha");
        }

        return campaign;
    }

    private CampaignLoreDTO toDTO(CampaignLore lore, boolean isDm) {
        String npcIdStr = linkedNpcId(lore.getCategory(), lore.getData());
        String portraitKey = null;
        if (npcIdStr != null) {
            try {
                UUID parsedNpcId = UUID.fromString(npcIdStr);
                portraitKey = campaignNpcRepository.findByIdAndCampaignId(parsedNpcId, lore.getCampaign().getId())
                        .map(CampaignNpc::getPortraitUrl)
                        .orElse(null);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return toDTOInternal(lore, isDm, npcIdStr != null, portraitKey);
    }

    private CampaignLoreDTO toDTO(CampaignLore lore, boolean isDm, Map<String, String> npcPortraits) {
        String npcIdStr = linkedNpcId(lore.getCategory(), lore.getData());
        String portraitKey = (npcIdStr != null && npcPortraits != null) ? npcPortraits.get(npcIdStr) : null;
        return toDTOInternal(lore, isDm, npcIdStr != null, portraitKey);
    }

    private CampaignLoreDTO toDTOInternal(CampaignLore lore, boolean isDm, boolean isLinkedPersona, String linkedNpcPortraitKey) {
        Map<String, Object> data = lore.getData();
        if (!isDm && data != null && data.containsKey("secrets")) {
            data = new HashMap<>(data);
            data.remove("secrets");
        }

        String imageKey;
        String imageUrl;
        if (isLinkedPersona) {
            imageKey = null;
            imageUrl = mediaUrlBuilder.publicUrlOrNull(linkedNpcPortraitKey);
        } else {
            String col = lore.getImageUrl();
            imageKey = (col != null && MediaAssetService.STORAGE_KEY_PATTERN.matcher(col).matches()) ? col : null;
            imageUrl = mediaUrlBuilder.publicUrlOrNull(col);
        }

        return CampaignLoreDTO.builder()
                .id(lore.getId())
                .campaignId(lore.getCampaign().getId())
                .category(lore.getCategory())
                .title(lore.getTitle())
                .description(lore.getDescription())
                .imageUrl(imageUrl)
                .imageKey(imageKey)
                .isVisible(lore.getIsVisible())
                .data(data)
                .createdAt(lore.getCreatedAt())
                .updatedAt(lore.getUpdatedAt())
                .build();
    }
}
