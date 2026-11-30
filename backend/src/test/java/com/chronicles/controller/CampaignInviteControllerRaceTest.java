package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.invite.InviteRequest;
import com.chronicles.dto.invite.InviteSentResponse;
import com.chronicles.service.CampaignInviteService;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;

import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WR-06: só a violação do índice único do PENDING vira a resposta uniforme; o resto precisa falhar. */
class CampaignInviteControllerRaceTest {

    private RuntimeException failure;

    /** Subclasse em vez de mock: o Mockito não instrumenta classes concretas nesta JVM. */
    private final CampaignInviteService service = new CampaignInviteService(null, null, null, null, null, null, null, null) {
        @Override
        public InviteSentResponse invite(UUID campaignId, String rawEmail, User actor) {
            throw failure;
        }
    };
    private final CampaignInviteController controller = new CampaignInviteController(service);

    private ResponseEntity<InviteSentResponse> invite() {
        return controller.invite(UUID.randomUUID(), InviteRequest.builder().email("a@b.com").build(), new User());
    }

    @Test
    @DisplayName("duplicate PENDING (uq_campaign_invites_pending) answers the uniform 200")
    void shouldAnswerUniformOnDuplicatePending() {
        ConstraintViolationException cause = new ConstraintViolationException(
                "duplicate key", new SQLException("duplicate key"), "uq_campaign_invites_pending");
        failure = new DataIntegrityViolationException("could not execute statement", cause);

        ResponseEntity<InviteSentResponse> response = invite();

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo(InviteSentResponse.UNIFORM_MESSAGE);
    }

    @Test
    @DisplayName("any other integrity violation (FK, check constraint) is rethrown, not reported as sent")
    void shouldRethrowOtherIntegrityViolations() {
        ConstraintViolationException cause = new ConstraintViolationException(
                "fk violation", new SQLException("fk violation"), "campaign_invites_invitee_user_id_fkey");
        failure = new DataIntegrityViolationException("could not execute statement", cause);

        assertThatThrownBy(this::invite).isInstanceOf(DataIntegrityViolationException.class);
    }
}
