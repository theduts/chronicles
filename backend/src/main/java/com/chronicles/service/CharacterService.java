package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.Character;
import com.chronicles.domain.EntryIntegrityStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.User;
import com.chronicles.domain.jsonb.CharacterSheet;
import com.chronicles.domain.jsonb.StatPoint;
import com.chronicles.domain.jsonb.StatusPoints;
import com.chronicles.domain.jsonb.Treasure;
import com.chronicles.dto.character.CharacterLiveStatsRequest;
import com.chronicles.dto.character.CharacterRequest;
import com.chronicles.dto.character.CharacterResponse;
import com.chronicles.mapper.CharacterMapper;
import com.chronicles.media.ImageScope;
import com.chronicles.media.StoredImageRefService;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.chronicles.domain.NotificationType;

@Service
@RequiredArgsConstructor
public class CharacterService {

    private static final Map<Integer, Integer> XP_BY_LEVEL = Map.ofEntries(
            Map.entry(1, 0),
            Map.entry(2, 5),
            Map.entry(3, 15),
            Map.entry(4, 30),
            Map.entry(5, 50),
            Map.entry(6, 80),
            Map.entry(7, 120),
            Map.entry(8, 180),
            Map.entry(9, 250),
            Map.entry(10, 400),
            Map.entry(11, 550),
            Map.entry(12, 800),
            Map.entry(13, 1100),
            Map.entry(14, 1600),
            Map.entry(15, 2200)
    );

    private final CharacterRepository characterRepository;
    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CharacterMapper characterMapper;
    private final ObjectMapper objectMapper;
    private final ReviewTicketService reviewTicketService;
    private final CharacterBaselineService characterBaselineService;
    private final StoredImageRefService storedImageRefService;
    private final AdminAuditLogger adminAuditLogger;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<CharacterResponse> getCharactersForUser(User user) {
        return getCharactersForUser(user, null);
    }

    @Transactional(readOnly = true)
    public List<CharacterResponse> getCharactersForUser(User user, String role) {
        List<Character> characters;
        if ("dm".equalsIgnoreCase(role) || "mestre".equalsIgnoreCase(role)) {
            characters = characterRepository.findAllForDm(user.getId());
        } else {
            // Default: player sees only their own characters
            characters = characterRepository.findAllByUserId(user.getId());
        }

        return characters.stream()
                .map(characterMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CharacterResponse getCharacterById(UUID id, User user) {
        Character character = characterRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        boolean isOwner = character.getUser().getId().equals(user.getId());
        boolean isAdmin = user.getRole() == Role.ROLE_ADMIN;
        boolean isDm = character.getCampaignId() != null && campaignRepository.existsByIdAndDmId(character.getCampaignId(), user.getId());

        if (!isOwner && !isAdmin && !isDm) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Acesso não autorizado a este personagem");
        }

        return characterMapper.toResponse(character);
    }

    @Transactional
    public CharacterResponse createCharacter(CharacterRequest request, User user) {
        MagicRulesValidator.validate(request);
        Campaign targetCampaign = assertCanLinkCampaign(request.getCampaignId(), user);
        CharacterSheet sheet = characterMapper.extractSheet(request);

        String resolvedPortrait = storedImageRefService.resolve(
                request.getPortraitUrl(),
                null,
                ImageScope.personal(user.getId())
        );

        Character character = Character.builder()
                .user(user)
                .campaignId(request.getCampaignId())
                .name(request.getName().trim())
                .race(request.getRace())
                .classKit(request.getClassKit())
                .currentLevel(request.getLevel() != null ? request.getLevel() : 1)
                .xp(request.getXp() != null ? request.getXp() : 0)
                .portraitUrl(resolvedPortrait)
                .isPendingReview(false)
                .isCampaignEntryPending(false)
                .sheet(sheet)
                .build();

        Character saved = characterRepository.save(character);
        if (targetCampaign != null) {
            if (isAutoApprovedForCampaign(targetCampaign, user)) {
                characterBaselineService.recordApprovedBaseline(saved, targetCampaign.getId());
            } else {
                EntryIntegrityStatus integrity = characterBaselineService.evaluateEntryIntegrity(saved, targetCampaign.getId());
                CharacterSheet entering = reviewTicketService.baselineSheet(saved);
                saved.setIsPendingReview(true);
                saved.setIsCampaignEntryPending(true);
                saved.setProposedSheet(entering);
                saved = characterRepository.save(saved);
                reviewTicketService.openEntryTicket(saved, integrity, user);
            }
        }
        return characterMapper.toResponse(saved);
    }

    @Transactional
    public CharacterResponse updateCharacter(UUID id, CharacterRequest request, User user) {
        com.chronicles.repository.CharacterOwnership ownership = characterRepository.findOwnershipById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!ownership.getUserId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode alterar a ficha");
        }
        MagicRulesValidator.validate(request);

        UUID existingCampaignId = ownership.getCampaignId();
        UUID requestedCampaignId = request.getCampaignId();

        // Trava campanhas antes do personagem em ordem determinística (WR-03).
        Campaign existingCampaign = null;
        Campaign targetCampaign = null;
        if (existingCampaignId != null && requestedCampaignId != null && !existingCampaignId.equals(requestedCampaignId)) {
            if (existingCampaignId.compareTo(requestedCampaignId) < 0) {
                existingCampaign = campaignRepository.findByIdForUpdate(existingCampaignId).orElse(null);
                targetCampaign = assertCanLinkCampaign(requestedCampaignId, user);
            } else {
                targetCampaign = assertCanLinkCampaign(requestedCampaignId, user);
                existingCampaign = campaignRepository.findByIdForUpdate(existingCampaignId).orElse(null);
            }
        } else if (existingCampaignId != null) {
            existingCampaign = campaignRepository.findByIdForUpdate(existingCampaignId).orElse(null);
            targetCampaign = Objects.equals(existingCampaignId, requestedCampaignId) ? existingCampaign : null;
        } else if (requestedCampaignId != null) {
            targetCampaign = assertCanLinkCampaign(requestedCampaignId, user);
        }

        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        UUID currentCampaignId = character.getCampaignId();
        if (currentCampaignId != null) {
            Campaign currentCamp = (existingCampaign != null && existingCampaign.getId().equals(currentCampaignId))
                    ? existingCampaign
                    : campaignRepository.findById(currentCampaignId).orElse(null);
            if (!isAutoApprovedForCampaign(currentCamp, user)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Personagens vinculados a uma campanha precisam passar pela análise do Mestre. Envie para revisão ou desvincule a ficha.");
            }
        }

        // Aplica alterações na ficha (permitido para ficha sem campanha, DM da própria campanha ou ROLE_ADMIN).
        character.setName(request.getName().trim());
        character.setRace(request.getRace());
        character.setClassKit(request.getClassKit());
        if (request.getLevel() != null) character.setCurrentLevel(request.getLevel());
        if (request.getXp() != null) character.setXp(request.getXp());

        CharacterSheet updatedSheet = characterMapper.extractSheet(request);
        character.setSheet(updatedSheet);

        if (!Objects.equals(currentCampaignId, requestedCampaignId)) {
            applyCampaignTransition(character, currentCampaignId, requestedCampaignId, targetCampaign, user);
        } else if (currentCampaignId != null && !Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
            character = characterRepository.save(character);
            characterBaselineService.recordApprovedBaseline(character, currentCampaignId);
            return characterMapper.toResponse(character);
        }

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    /**
     * Endpoint dedicado de vínculo/desvínculo de campanha ({@code PATCH /api/characters/{id}/campaign}).
     * Desvincular é sempre livre para o dono (salva baseline do {@code sheet} aprovado e cancela pendências).
     * Vincular abre ticket {@code ENTRY} com verificação de integridade para jogadores, ou aprova direto para DM/admin.
     */
    @Transactional
    public CharacterResponse updateCharacterCampaign(UUID id, UUID targetCampaignId, User user) {
        com.chronicles.repository.CharacterOwnership ownership = characterRepository.findOwnershipById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!ownership.getUserId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode alterar a campanha do personagem");
        }

        UUID existingCampaignId = ownership.getCampaignId();
        Campaign targetCampaign = null;
        if (existingCampaignId != null && targetCampaignId != null && !existingCampaignId.equals(targetCampaignId)) {
            if (existingCampaignId.compareTo(targetCampaignId) < 0) {
                campaignRepository.findByIdForUpdate(existingCampaignId);
                targetCampaign = assertCanLinkCampaign(targetCampaignId, user);
            } else {
                targetCampaign = assertCanLinkCampaign(targetCampaignId, user);
                campaignRepository.findByIdForUpdate(existingCampaignId);
            }
        } else if (targetCampaignId != null) {
            targetCampaign = assertCanLinkCampaign(targetCampaignId, user);
        } else if (existingCampaignId != null) {
            campaignRepository.findByIdForUpdate(existingCampaignId);
        }

        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        UUID currentCampaignId = character.getCampaignId();
        if (Objects.equals(currentCampaignId, targetCampaignId)) {
            return characterMapper.toResponse(character);
        }

        applyCampaignTransition(character, currentCampaignId, targetCampaignId, targetCampaign, user);
        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    private void applyCampaignTransition(
            Character character,
            UUID currentCampaignId,
            UUID targetCampaignId,
            Campaign targetCampaign,
            User user
    ) {
        // 1. Se estava vinculado a uma campanha anterior, desvincula primeiro salvando baseline do sheet aprovado.
        if (currentCampaignId != null) {
            if (!Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
                characterBaselineService.recordApprovedBaseline(character, currentCampaignId);
            }
            if (Boolean.TRUE.equals(character.getIsPendingReview())
                    || character.getProposedSheet() != null
                    || Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
                character.setProposedSheet(null);
                character.setIsPendingReview(false);
                character.setIsCampaignEntryPending(false);
                reviewTicketService.resolvePending(
                        character.getId(),
                        ReviewTicketStatus.REJECTED,
                        user,
                        CampaignService.DETACH_TICKET_FEEDBACK
                );
            }
            character.setCampaignId(null);
        }

        // 2. Se há campanha de destino, aplica vínculo (auto-aprovado para DM da campanha/admin; ENTRY pendente para jogador).
        if (targetCampaignId != null) {
            Campaign camp = targetCampaign != null
                    ? targetCampaign
                    : assertCanLinkCampaign(targetCampaignId, user);
            character.setCampaignId(targetCampaignId);
            if (isAutoApprovedForCampaign(camp, user)) {
                character.setIsPendingReview(false);
                character.setIsCampaignEntryPending(false);
                character.setProposedSheet(null);
                characterRepository.save(character);
                characterBaselineService.recordApprovedBaseline(character, targetCampaignId);
            } else {
                EntryIntegrityStatus integrity = characterBaselineService.evaluateEntryIntegrity(character, targetCampaignId);
                CharacterSheet entering = reviewTicketService.baselineSheet(character);
                character.setIsPendingReview(true);
                character.setIsCampaignEntryPending(true);
                character.setProposedSheet(entering);
                characterRepository.save(character);
                reviewTicketService.openEntryTicket(character, integrity, user);
            }
        }
    }

    private boolean isAutoApprovedForCampaign(Campaign campaign, User user) {
        if (user.getRole() == Role.ROLE_ADMIN) {
            return true;
        }
        return campaign != null
                && campaign.getDm() != null
                && campaign.getDm().getId().equals(user.getId());
    }

    @Transactional
    public CharacterResponse updatePortrait(UUID id, String key, User user) {
        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!character.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Só o dono do personagem pode trocar o retrato.");
        }

        String resolvedKey = storedImageRefService.resolve(
                key,
                character.getPortraitUrl(),
                ImageScope.personal(character.getUser().getId())
        );

        character.setPortraitUrl(resolvedKey);
        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    private static final Set<String> EQUIPMENT_CATEGORIES = Set.of("armas", "arma", "armadura", "escudo");

    /**
     * Atualiza campos de edição livre em sessão (dano/gasto de atributos vitais, moedas em bolsa,
     * itens da mochila e vestir/desvestir armaduras/escudos já aprovados) diretamente na ficha,
     * sem abrir ticket de revisão do Mestre. Quando existe uma proposta pendente de revisão,
     * os mesmos campos são espelhados em {@code proposedSheet} para que a aprovação futura não
     * sobrescreva os valores atualizados em mesa.
     */
    @Transactional
    public CharacterResponse updateLiveStats(UUID id, CharacterLiveStatsRequest request, User user) {
        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!character.getUser().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode alterar os campos livres da ficha.");
        }

        if (Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aguarde a aprovação de entrada na campanha pelo Mestre antes de alterar a ficha, ou cancele o pedido de entrada.");
        }

        CharacterSheet sheet = character.getSheet() != null ? character.getSheet() : new CharacterSheet();
        applyLiveStats(sheet, request, true);
        character.setSheet(sheet);

        if (character.getProposedSheet() != null) {
            applyLiveStats(character.getProposedSheet(), request, false);
        }

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    private void applyLiveStats(CharacterSheet sheet, CharacterLiveStatsRequest request, boolean strictArmorLookup) {
        if (request.getVidaDanoSofrido() != null
                || request.getSanidadeGasto() != null
                || request.getHeroismoGasto() != null
                || request.getMagiaGasto() != null
                || request.getFeGasto() != null) {
            StatusPoints sp = sheet.getStatusPoints() != null ? sheet.getStatusPoints() : new StatusPoints();
            sheet.setStatusPoints(sp);

            if (request.getVidaDanoSofrido() != null) {
                StatPoint vida = sp.getVida() != null ? sp.getVida() : new StatPoint();
                vida.setDanoSofrido(request.getVidaDanoSofrido());
                sp.setVida(vida);
            }
            if (request.getSanidadeGasto() != null) {
                StatPoint psi = sp.getPsi() != null ? sp.getPsi() : new StatPoint();
                psi.setEsforcoMental(request.getSanidadeGasto());
                int willPts = extractInt(sheet.getAttributes() != null && sheet.getAttributes().getWill() != null
                        ? sheet.getAttributes().getWill().getPontosGastos()
                        : null);
                psi.setEstadoMental(computeMentalStatus(willPts, request.getSanidadeGasto()));
                sp.setPsi(psi);
            }
            if (request.getHeroismoGasto() != null) {
                StatPoint heroicos = sp.getHeroicos() != null ? sp.getHeroicos() : new StatPoint();
                heroicos.setDanoSofrido(request.getHeroismoGasto());
                sp.setHeroicos(heroicos);
            }
            if (request.getMagiaGasto() != null) {
                StatPoint magia = sp.getMagia() != null ? sp.getMagia() : new StatPoint();
                magia.setMagiaExaurida(request.getMagiaGasto());
                sp.setMagia(magia);
            }
            if (request.getFeGasto() != null) {
                StatPoint fe = sp.getFe() != null ? sp.getFe() : new StatPoint();
                fe.setFeExaurida(request.getFeGasto());
                sp.setFe(fe);
            }
        }

        if (request.getTreasureOuro() != null
                || request.getTreasurePrata() != null
                || request.getTreasureBronze() != null) {
            Treasure treasure = sheet.getTreasure() != null ? sheet.getTreasure() : new Treasure();
            sheet.setTreasure(treasure);

            if (request.getTreasureOuro() != null) {
                treasure.setOuro(request.getTreasureOuro());
            }
            if (request.getTreasurePrata() != null) {
                treasure.setPrata(request.getTreasurePrata());
            }
            if (request.getTreasureBronze() != null) {
                treasure.setBronze(request.getTreasureBronze());
            }
        }

        if (request.getBackpackItems() != null) {
            applyBackpackItems(sheet, request.getBackpackItems());
        }

        if (request.getDescricaoEfeitos() != null) {
            sheet.setDescricaoEfeitos(request.getDescricaoEfeitos());
        }

        if (request.getArmorEquipToggle() != null) {
            applyArmorEquipToggle(sheet, request.getArmorEquipToggle(), strictArmorLookup);
        }
    }

    /**
     * Substitui apenas os itens livres da mochila em {@code sheet.items}, preservando intactas
     * todas as armas/armaduras ativas já aprovadas (ou propostas) na ficha. Qualquer item de
     * categoria arma/armadura/escudo enviado na mochila recebe {@code forcarEmItens = true}
     * para garantir que nunca entre no card ativo sem aprovação do Mestre.
     */
    private void applyBackpackItems(CharacterSheet sheet, List<Object> incomingBackpack) {
        List<Object> merged = new ArrayList<>();
        if (sheet.getItems() != null) {
            for (Object existing : sheet.getItems()) {
                if (isActiveEquipmentItem(existing)) {
                    merged.add(existing);
                }
            }
        }

        for (Object raw : incomingBackpack) {
            if (raw == null) {
                continue;
            }
            if (raw instanceof String s) {
                if (!s.isBlank()) {
                    merged.add(s);
                }
            } else if (raw instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() != null) {
                        copy.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
                if (isEquipmentCategory(copy.get("categoria"))) {
                    copy.put("forcarEmItens", true);
                }
                merged.add(copy);
            }
        }
        sheet.setItems(merged);
    }

    /**
     * Alterna {@code isEquipped} de uma armadura/escudo existente na ficha, respeitando a regra
     * de no máximo 1 item equipado por slot ({@code torso}, {@code base}, {@code cabeca}, {@code escudo}).
     */
    private void applyArmorEquipToggle(
            CharacterSheet sheet,
            CharacterLiveStatsRequest.ArmorEquipToggle toggle,
            boolean strictLookup
    ) {
        List<Map<String, Object>> currentArmors = sheet.getArmors();
        if (currentArmors == null || currentArmors.isEmpty()) {
            if (strictLookup) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Armadura ou escudo não encontrado na ficha.");
            }
            return;
        }

        Map<String, Object> target = null;
        for (Map<String, Object> armor : currentArmors) {
            if (armor != null && toggle.getArmorId().equals(String.valueOf(armor.get("id")))) {
                target = armor;
                break;
            }
        }

        if (target == null) {
            if (strictLookup) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Armadura ou escudo não encontrado na ficha.");
            }
            return;
        }

        boolean equip = Boolean.TRUE.equals(toggle.getEquipped());
        String targetSlot = normalizeArmorSlot(target);

        List<Map<String, Object>> updatedArmors = new ArrayList<>(currentArmors.size());
        for (Map<String, Object> armor : currentArmors) {
            if (armor == null) {
                continue;
            }
            Map<String, Object> copy = new LinkedHashMap<>(armor);
            if (toggle.getArmorId().equals(String.valueOf(copy.get("id")))) {
                copy.put("isEquipped", equip);
            } else if (equip && targetSlot.equals(normalizeArmorSlot(copy))) {
                copy.put("isEquipped", false);
            }
            updatedArmors.add(copy);
        }
        sheet.setArmors(updatedArmors);
    }

    /** Retorna true quando o item de {@code sheet.items} é uma arma/armadura ativa (fora da mochila). */
    public static boolean isActiveEquipmentItem(Object item) {
        if (!(item instanceof Map<?, ?> map)) {
            return false;
        }
        if (Boolean.TRUE.equals(map.get("forcarEmItens"))) {
            return false;
        }
        return isEquipmentCategory(map.get("categoria"));
    }

    private static boolean isEquipmentCategory(Object categoria) {
        if (categoria == null) {
            return false;
        }
        String norm = categoria.toString().trim().toLowerCase(Locale.ROOT);
        return EQUIPMENT_CATEGORIES.contains(norm);
    }

    /** Normaliza o slot corporal de uma armadura/escudo para um dos 4 slots canônicos: escudo, cabeca, base ou torso. */
    public static String normalizeArmorSlot(Map<?, ?> armor) {
        if (armor == null) {
            return "torso";
        }
        Object rawSlot = armor.get("slot");
        if (rawSlot != null && !rawSlot.toString().isBlank()) {
            String normalized = stripAccents(rawSlot.toString()).trim().toLowerCase(Locale.ROOT);
            if (normalized.contains("escudo")) return "escudo";
            if (normalized.contains("cabeca") || normalized.contains("elmo") || normalized.contains("capacete")) return "cabeca";
            if (normalized.contains("base")) return "base";
            if (normalized.contains("corpo") || normalized.contains("torso")) return "torso";
            return normalized;
        }
        Object rawName = armor.get("nome") != null ? armor.get("nome") : armor.get("item");
        String nome = rawName != null ? stripAccents(rawName.toString()).toLowerCase(Locale.ROOT) : "";
        if (nome.contains("escudo") || nome.contains("broquel")) return "escudo";
        if (nome.contains("elmo") || nome.contains("capacete")) return "cabeca";
        if (nome.contains("laudel") || nome.contains("acolchoada") || nome.contains("camisao") || nome.contains("tecido")) return "base";
        return "torso";
    }

    private static String stripAccents(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    /** Regra Daemon: calcula o estado mental a partir da sanidade máxima (100 + WILL gastos) menos o esforço mental gasto. */
    public static String computeMentalStatus(int willPontosGastos, int esforcoMental) {
        int loucura = (100 + willPontosGastos) - esforcoMental;
        if (loucura >= 100) return "Saudável";
        if (loucura >= 75) return "Afetado";
        if (loucura >= 50) return "Instável";
        if (loucura >= 25) return "Degenerado";
        if (loucura >= 1) return "Louco";
        return "Suicida";
    }

    private static int extractInt(Object raw) {
        if (raw == null) return 0;
        if (raw instanceof Number num) return num.intValue();
        try {
            return (int) Math.round(Double.parseDouble(raw.toString().trim()));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    @Transactional
    public void removePortrait(UUID id, User actor) {
        com.chronicles.repository.CharacterOwnership ownership = characterRepository.findOwnershipById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        Character character;
        UUID campaignId = ownership.getCampaignId();

        if (ownership.getUserId().equals(actor.getId()) || actor.getRole() == Role.ROLE_ADMIN) {
            character = characterRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));
        } else {
            // Caminho do Mestre (D-05, D-06): a trava da campanha vem antes da trava do personagem (ordem campanha -> personagem -> asset)
            if (campaignId == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado");
            }
            Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

            if (campaign.getDm() == null || !campaign.getDm().getId().equals(actor.getId())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado");
            }

            character = characterRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

            if (character.getCampaignId() == null || !character.getCampaignId().equals(campaignId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado");
            }
        }

        String key = character.getPortraitUrl();
        if (key == null) {
            return;
        }

        storedImageRefService.resolve(null, key, ImageScope.personal(character.getUser().getId()));
        character.setPortraitUrl(null);
        characterRepository.save(character);

        if (!ownership.getUserId().equals(actor.getId())) {
            notificationService.notify(NotificationType.PORTRAIT_REMOVED, ownership.getUserId(), actor.getId(), character.getCampaignId(), id);
            if (actor.getRole() == Role.ROLE_ADMIN) {
                adminAuditLogger.logImageRemoval(
                        "PORTRAIT_REMOVE_ADMIN",
                        actor,
                        "character",
                        id,
                        character.getCampaignId(),
                        character.getUser().getId(),
                        key
                );
            } else {
                adminAuditLogger.logImageRemoval(
                        "PORTRAIT_REMOVE_DM",
                        actor,
                        "character",
                        id,
                        campaignId,
                        character.getUser().getId(),
                        key
                );
            }
        }
    }

    @Transactional
    public void deleteCharacter(UUID id, User user) {
        com.chronicles.repository.CharacterOwnership ownership = characterRepository.findOwnershipById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!ownership.getUserId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode remover o personagem");
        }

        if (ownership.getCampaignId() != null) {
            campaignRepository.findByIdForUpdate(ownership.getCampaignId());
        }

        Character character = characterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        String portraitKey = character.getPortraitUrl();
        if (portraitKey != null && !portraitKey.isBlank()) {
            storedImageRefService.release(portraitKey);
            if (user.getRole() == Role.ROLE_ADMIN && !character.getUser().getId().equals(user.getId())) {
                adminAuditLogger.logImageRemoval(
                        "CHARACTER_DELETE_ADMIN",
                        user,
                        "character",
                        character.getId(),
                        character.getCampaignId(),
                        character.getUser().getId(),
                        portraitKey
                );
            }
        }

        characterRepository.delete(character);
    }

    @Transactional
    public CharacterResponse submitForReview(UUID id, CharacterRequest request, User user) {
        Character character = characterRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (!character.getUser().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o proprietário pode submeter para revisão");
        }
        MagicRulesValidator.validate(request);

        assertCanLinkCampaign(request.getCampaignId(), user);

        // Sem campanha não há Mestre para analisar: o ticket ficaria órfão (FR-INV-09).
        if (character.getCampaignId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vincule o personagem a uma campanha antes de pedir análise.");
        }
        if (Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aguarde a aprovação de entrada na campanha pelo Mestre antes de enviar alterações, ou cancele o pedido de entrada.");
        }
        if (request.getCampaignId() != null
                && !Objects.equals(character.getCampaignId(), request.getCampaignId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Use o vínculo de campanha para trocar a campanha do personagem.");
        }

        CharacterSheet proposed = characterMapper.extractSheet(request);
        reviewTicketService.openTicket(character, proposed, user);
        character.setProposedSheet(proposed);
        character.setIsPendingReview(true);

        Character saved = characterRepository.save(character);
        return characterMapper.toResponse(saved);
    }

    /**
     * D-25: o usuário só pode vincular o personagem a uma campanha da qual participa
     * (Mestre ou jogador inscrito); ROLE_ADMIN é liberado. Impede que um jogador removido
     * ou que saiu religue o personagem à campanha antiga.
     */
    private Campaign assertCanLinkCampaign(UUID campaignId, User user) {
        if (campaignId == null) {
            return null;
        }
        // A existência vem antes do atalho de admin: id desconhecido é 404, não 500 por violação de FK.
        // Trava a campanha, como removePlayer e leaveCampaign: sem isso a remoção do jogador podia confirmar entre
        // esta checagem e o flush do vínculo, e o personagem ficava ligado a uma campanha da qual o dono saiu (WR-03).
        // A ordem é sempre campanha primeiro, personagens depois. A checagem de participação abaixo roda já com a trava.
        Campaign campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));
        if (user.getRole() == Role.ROLE_ADMIN) {
            return campaign;
        }
        boolean isDm = campaign.getDm().getId().equals(user.getId());
        if (!isDm && !campaignPlayerRepository.existsByCampaignIdAndUserId(campaignId, user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não participa desta campanha");
        }
        return campaign;
    }

    /** Evolui um personagem já atrelado à campanha do Mestre e nunca atrela personagem a campanha (CR-01, D-25). */
    @Transactional
    public CharacterResponse levelUpCharacter(UUID characterId, UUID routeCampaignId, CharacterRequest request, User user) {
        Character character = characterRepository.findById(characterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personagem não encontrado"));

        if (character.getCampaignId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este personagem não está atrelado a nenhuma campanha");
        }
        if (Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Aprove a entrada do personagem na campanha antes de evoluí-lo");
        }
        if (routeCampaignId != null && !routeCampaignId.equals(character.getCampaignId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este personagem não pertence a esta campanha");
        }

        Campaign campaign = campaignRepository.findById(character.getCampaignId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Campanha não encontrada"));

        if (!campaign.getDm().getId().equals(user.getId()) && user.getRole() != Role.ROLE_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Apenas o Mestre da campanha em que o personagem está atrelado pode evoluir o personagem");
        }

        if (character.getCurrentLevel() >= 15) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O personagem já atingiu o nível máximo (15)");
        }
        MagicRulesValidator.validate(request);

        int nextLevel = character.getCurrentLevel() + 1;
        int reqXp = XP_BY_LEVEL.getOrDefault(nextLevel, 0);
        int currentXp = character.getXp() != null ? character.getXp() : 0;
        if (request != null && request.getXp() != null) {
            currentXp = Math.max(currentXp, request.getXp());
        }
        int updatedXp = Math.max(currentXp, reqXp);

        // Snapshot current level sheet for rollback capability
        if (character.getSheet() != null) {
            try {
                CharacterSheet snapshot = objectMapper.readValue(
                        objectMapper.writeValueAsString(character.getSheet()),
                        CharacterSheet.class
                );
                character.setSheetLastLevel(snapshot);
            } catch (Exception e) {
                character.setSheetLastLevel(character.getSheet());
            }
        }

        if (request != null) {
            CharacterSheet sheet = characterMapper.extractSheet(request);
            sheet.setLevel(nextLevel);
            sheet.setXp(updatedXp);
            character.setSheet(sheet);
            if (request.getName() != null && !request.getName().isBlank()) {
                character.setName(request.getName().trim());
            }
            if (request.getRace() != null) character.setRace(request.getRace());
            if (request.getClassKit() != null) character.setClassKit(request.getClassKit());
        } else {
            CharacterSheet sheet = character.getSheet();
            if (sheet != null) {
                sheet.setLevel(nextLevel);
                sheet.setXp(updatedXp);
            }
        }

        character.setCurrentLevel(nextLevel);
        character.setXp(updatedXp);
        character.setIsPendingReview(false);
        character.setProposedSheet(null);
        reviewTicketService.resolvePending(character.getId(), ReviewTicketStatus.APPROVED, user, null);

        Character saved = characterRepository.save(character);
        characterBaselineService.recordApprovedBaseline(saved, saved.getCampaignId());
        return characterMapper.toResponse(saved);
    }
}

