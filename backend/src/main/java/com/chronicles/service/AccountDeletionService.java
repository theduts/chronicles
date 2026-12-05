package com.chronicles.service;

import com.chronicles.domain.Campaign;
import com.chronicles.domain.CampaignLore;
import com.chronicles.domain.CampaignNpc;
import com.chronicles.domain.Character;
import com.chronicles.domain.ReviewTicketStatus;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.account.AccountDeletionSummaryResponse;
import com.chronicles.dto.account.DeleteAccountRequest;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.media.MediaAssetService;
import com.chronicles.repository.AccountDeletionAttemptRepository;
import com.chronicles.repository.BestiaryMonsterRepository;
import com.chronicles.repository.CampaignChronicleRepository;
import com.chronicles.repository.CampaignInviteRepository;
import com.chronicles.repository.CampaignLoreRepository;
import com.chronicles.repository.CampaignNpcRepository;
import com.chronicles.repository.CampaignPlayerRepository;
import com.chronicles.repository.CampaignRepository;
import com.chronicles.repository.CharacterRepository;
import com.chronicles.repository.CharacterReviewTicketRepository;
import com.chronicles.repository.ContractRepository;
import com.chronicles.repository.CredentialChangeAttemptRepository;
import com.chronicles.repository.InviteAttemptRepository;
import com.chronicles.repository.JoinAttemptRepository;
import com.chronicles.repository.LoginAttemptRepository;
import com.chronicles.repository.MediaUploadAttemptRepository;
import com.chronicles.repository.NoteRepository;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountDeletionService {

    static final String DM_ACCOUNT_DELETED_FEEDBACK =
            "Campanha encerrada devido à exclusão da conta do Mestre.";

    private final UserRepository userRepository;
    private final CharacterRepository characterRepository;
    private final CampaignRepository campaignRepository;
    private final CampaignPlayerRepository campaignPlayerRepository;
    private final CampaignChronicleRepository campaignChronicleRepository;
    private final CampaignLoreRepository campaignLoreRepository;
    private final CampaignNpcRepository campaignNpcRepository;
    private final BestiaryMonsterRepository bestiaryMonsterRepository;
    private final ContractRepository contractRepository;
    private final NoteRepository noteRepository;
    private final CharacterReviewTicketRepository ticketRepository;
    private final CampaignInviteRepository campaignInviteRepository;
    private final NotificationRepository notificationRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final JoinAttemptRepository joinAttemptRepository;
    private final InviteAttemptRepository inviteAttemptRepository;
    private final MediaUploadAttemptRepository mediaUploadAttemptRepository;
    private final AccountDeletionAttemptRepository accountDeletionAttemptRepository;
    private final CredentialChangeAttemptRepository credentialChangeAttemptRepository;
    private final ReviewTicketService reviewTicketService;
    private final MediaAssetService mediaAssetService;
    private final AccountDeletionRateLimitService rateLimitService;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public AccountDeletionSummaryResponse getDeletionSummary(User currentUser) {
        UUID userId = currentUser.getId();
        User freshUser = userRepository.findById(userId).orElse(currentUser);

        List<AccountDeletionSummaryResponse.CharacterItem> characters = characterRepository.findAllByUserId(userId)
                .stream()
                .sorted(Comparator
                        .comparing((Character c) -> c.getName() != null ? c.getName() : "", String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Character::getId))
                .map(c -> AccountDeletionSummaryResponse.CharacterItem.builder()
                        .id(c.getId())
                        .name(c.getName())
                        .level(c.getCurrentLevel() != null ? c.getCurrentLevel() : 1)
                        .build())
                .toList();

        List<Campaign> dmCampaigns = campaignRepository.findAllByDmId(userId).stream()
                .sorted(Comparator
                        .comparing(Campaign::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Campaign::getId))
                .toList();

        List<AccountDeletionSummaryResponse.CampaignItem> campaignItems = new ArrayList<>();
        long totalNpcsCount = 0;
        long totalCustomBeastsCount = 0;

        for (Campaign campaign : dmCampaigns) {
            UUID campaignId = campaign.getId();
            long linkedPlayersCount = campaignPlayerRepository.countByCampaignId(campaignId);
            long chroniclesCount = campaignChronicleRepository.countByCampaignId(campaignId);
            long contractsCount = contractRepository.countByCampaignId(campaignId);
            long customBeastsCount = bestiaryMonsterRepository.countByCampaignIdAndIsOfficialFalse(campaignId);

            List<CampaignLore> loreEntries = campaignLoreRepository.findByCampaignId(campaignId);
            long galleryCount = 0;
            long deitiesCount = 0;
            long locationsCount = 0;
            long mapsCount = 0;
            long factionsCount = 0;
            List<CampaignLore> lorePersonas = new ArrayList<>();

            for (CampaignLore lore : loreEntries) {
                String cat = lore.getCategory() == null ? "" : lore.getCategory().trim().toLowerCase(Locale.ROOT);
                switch (cat) {
                    case "galeria" -> galleryCount++;
                    case "deidade" -> deitiesCount++;
                    case "geografia", "local" -> locationsCount++;
                    case "mapa" -> mapsCount++;
                    case "faccao" -> factionsCount++;
                    case "persona" -> lorePersonas.add(lore);
                    default -> {
                        // Outras categorias legadas não contabilizadas separadamente
                    }
                }
            }

            List<CampaignNpc> npcs = campaignNpcRepository.findByCampaignIdOrderByCreatedAtDesc(campaignId);
            long npcsCount = npcs.size();
            long personasCount = countDeduplicatedPersonas(lorePersonas, npcs);

            totalNpcsCount += npcsCount;
            totalCustomBeastsCount += customBeastsCount;

            campaignItems.add(AccountDeletionSummaryResponse.CampaignItem.builder()
                    .id(campaignId)
                    .name(campaign.getName())
                    .createdAt(campaign.getCreatedAt())
                    .linkedPlayersCount(linkedPlayersCount)
                    .chroniclesCount(chroniclesCount)
                    .galleryCount(galleryCount)
                    .personasCount(personasCount)
                    .deitiesCount(deitiesCount)
                    .locationsCount(locationsCount)
                    .mapsCount(mapsCount)
                    .factionsCount(factionsCount)
                    .npcsCount(npcsCount)
                    .customBeastsCount(customBeastsCount)
                    .contractsCount(contractsCount)
                    .build());
        }

        long notesCount = noteRepository.countByUserId(userId);

        return AccountDeletionSummaryResponse.builder()
                .email(freshUser.getEmail())
                .characters(characters)
                .campaigns(campaignItems)
                .notesCount(notesCount)
                .totalNpcsCount(totalNpcsCount)
                .totalCustomBeastsCount(totalCustomBeastsCount)
                .build();
    }

    /**
     * Orquestrador não-transacional: reserva a tentativa de rate limit em transação isolada (REQUIRES_NEW)
     * antes de validar a senha, para que falhas sobrevivam ao rollback e protejam contra força bruta.
     */
    public void deleteOwnAccount(User currentUser, DeleteAccountRequest request) {
        UUID userId = currentUser.getId();
        int attemptCount = rateLimitService.reserveAttempt(userId);

        User freshUser = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));

        if (!passwordEncoder.matches(request.password(), freshUser.getPasswordHash())) {
            OptionalLong blockSeconds = rateLimitService.blockSecondsAfterFailure(attemptCount);
            if (blockSeconds.isPresent()) {
                throw new RateLimitedActionException(AccountDeletionRateLimitService.BLOCK_DETAIL, blockSeconds.getAsLong());
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Senha atual incorreta.");
        }

        String expectedEmail = freshUser.getEmail().trim().toLowerCase(Locale.ROOT);
        String providedEmail = request.confirmationEmail().trim().toLowerCase(Locale.ROOT);
        if (!expectedEmail.equals(providedEmail)) {
            rateLimitService.releaseAttempt(userId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O e-mail de confirmação não corresponde ao e-mail da conta.");
        }

        boolean checkAdminGuard = freshUser.getRole() == Role.ROLE_ADMIN;
        transactionTemplate.executeWithoutResult(status -> performHardDelete(userId, checkAdminGuard));
    }

    private void performHardDelete(UUID userId, boolean checkAdminGuard) {
        List<UUID> dmCampaignIds = campaignRepository.findAllByDmId(userId).stream()
                .map(Campaign::getId)
                .sorted()
                .toList();
        Set<UUID> dmCampaignIdSet = new HashSet<>(dmCampaignIds);

        List<UUID> playerCampaignIds = campaignRepository.findAllByPlayerUserId(userId).stream()
                .map(Campaign::getId)
                .toList();

        List<Character> ownCharacters = characterRepository.findAllByUserId(userId);

        // Ordem canônica de locks (Seção 3.3 / Fase 12):
        // 1. campaigns (ORDER BY UUID ASC)
        // 2. characters (ORDER BY UUID ASC)
        // 3. media_assets (ORDER BY storageKey ASC)
        // 4. users (admins ativos por ID ASC somente quando aplicável, depois o próprio User)
        Set<UUID> allCampaignIds = new TreeSet<>(dmCampaignIds);
        allCampaignIds.addAll(playerCampaignIds);
        for (Character ownChar : ownCharacters) {
            if (ownChar.getCampaignId() != null) {
                allCampaignIds.add(ownChar.getCampaignId());
            }
        }
        for (UUID campaignId : allCampaignIds) {
            campaignRepository.findByIdForUpdate(campaignId);
        }

        Set<UUID> allCharacterIds = new TreeSet<>();
        for (Character ownChar : ownCharacters) {
            allCharacterIds.add(ownChar.getId());
        }
        for (UUID campaignId : dmCampaignIds) {
            for (Character campaignChar : characterRepository.findAllByCampaignId(campaignId)) {
                allCharacterIds.add(campaignChar.getId());
            }
        }
        List<Character> lockedCharacters = allCharacterIds.isEmpty()
                ? List.of()
                : characterRepository.findAllByIdInOrderByIdForUpdate(allCharacterIds);

        List<String> lockedMediaKeys = mediaAssetService.lockStorageKeysByOwnerAndCampaigns(userId, dmCampaignIds);

        List<User> activeAdmins = checkAdminGuard ? userRepository.findActiveAdminsForUpdate() : null;
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));

        if (user.getRole() == Role.ROLE_ADMIN) {
            if (activeAdmins == null) {
                activeAdmins = userRepository.findActiveAdminsForUpdate();
            }
            boolean isOnlyActiveAdmin = activeAdmins.size() <= 1
                    && activeAdmins.stream().anyMatch(admin -> admin.getId().equals(userId));
            if (isOnlyActiveAdmin) {
                rateLimitService.recordSuccess(userId);
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Não é possível remover o último administrador ativo da plataforma."
                );
            }
        }

        // Desvincula personagens de outros jogadores nas campanhas onde o usuário é Mestre,
        // passando reviewer = null para evitar referência em memória a entidade User removida no flush.
        for (Character character : lockedCharacters) {
            if (character.getCampaignId() != null
                    && dmCampaignIdSet.contains(character.getCampaignId())
                    && character.getUser() != null
                    && !userId.equals(character.getUser().getId())) {
                if (Boolean.TRUE.equals(character.getIsPendingReview())
                        || character.getProposedSheet() != null
                        || Boolean.TRUE.equals(character.getIsCampaignEntryPending())) {
                    character.setProposedSheet(null);
                    character.setIsPendingReview(false);
                    character.setIsCampaignEntryPending(false);
                }
                reviewTicketService.resolvePending(
                        character.getId(),
                        ReviewTicketStatus.REJECTED,
                        null,
                        DM_ACCOUNT_DELETED_FEEDBACK
                );
                character.setCampaignId(null);
                characterRepository.save(character);
            }
        }

        // Remove notificações órfãs ligadas a tickets e convites do usuário em campanhas de terceiros
        List<UUID> playerTicketIds = ticketRepository.findIdsByPlayerId(userId);
        if (!playerTicketIds.isEmpty()) {
            notificationRepository.deleteReviewRequestedByRefIds(playerTicketIds);
        }

        List<UUID> userInviteIds = campaignInviteRepository.findIdsByInviteeOrInvitedBy(userId);
        if (!userInviteIds.isEmpty()) {
            notificationRepository.deleteInviteNotificationsByRefIds(userInviteIds);
        }

        // Limpa PIIs residuais nas tabelas de rate limiting (sem FK)
        Set<String> loginIdentifiers = new HashSet<>();
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            loginIdentifiers.add(user.getEmail().trim().toLowerCase(Locale.ROOT));
        }
        if (user.getActualUsername() != null && !user.getActualUsername().isBlank()) {
            loginIdentifiers.add(user.getActualUsername().trim().toLowerCase(Locale.ROOT));
        }
        if (!loginIdentifiers.isEmpty()) {
            loginAttemptRepository.deleteByIdentifierInIgnoreCase(loginIdentifiers);
        }
        joinAttemptRepository.findById(userId).ifPresent(joinAttemptRepository::delete);
        inviteAttemptRepository.deleteByUserId(userId);
        mediaUploadAttemptRepository.deleteByUserId(userId);
        accountDeletionAttemptRepository.findById(userId).ifPresent(accountDeletionAttemptRepository::delete);
        credentialChangeAttemptRepository.deleteByUserId(userId);

        // Remove linhas de media_assets já travadas e agenda expurgo único por chave no MinIO pós-commit
        mediaAssetService.deleteLockedByOwnerAndCampaigns(userId, dmCampaignIds, lockedMediaKeys);

        // Flush e limpa o contexto de persistência antes do DELETE final em users,
        // deixando as FKs ON DELETE CASCADE / SET NULL do PostgreSQL agirem sem conflito com entidades gerenciadas.
        entityManager.flush();
        entityManager.clear();

        userRepository.findById(userId).ifPresent(userRepository::delete);
        entityManager.flush();

        log.info("[AccountDeletionService] Conta removida permanentemente: userId={}", userId);
    }

    private long countDeduplicatedPersonas(List<CampaignLore> lorePersonas, List<CampaignNpc> npcs) {
        Set<String> existingNpcIds = new HashSet<>();
        Set<String> existingNames = new HashSet<>();

        for (CampaignLore lore : lorePersonas) {
            if (lore.getData() != null && lore.getData().get("npcId") != null) {
                existingNpcIds.add(String.valueOf(lore.getData().get("npcId")));
            }
            if (lore.getTitle() != null) {
                existingNames.add(lore.getTitle().trim().toLowerCase(Locale.ROOT));
            }
        }

        long directNpcPersonas = npcs.stream()
                .filter(npc -> Boolean.TRUE.equals(npc.getIsPersona()))
                .filter(npc -> !existingNpcIds.contains(npc.getId().toString()))
                .filter(npc -> npc.getName() == null || !existingNames.contains(npc.getName().trim().toLowerCase(Locale.ROOT)))
                .count();

        return lorePersonas.size() + directNpcPersonas;
    }
}
