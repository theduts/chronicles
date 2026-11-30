package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.notification.NotificationPageResponse;
import com.chronicles.dto.notification.UnreadCountResponse;
import com.chronicles.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Tag(name = "Notificações", description = "Endpoints para gerenciamento e consulta de notificações do usuário")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    @Operation(summary = "Lista as notificações visíveis do usuário logado com paginação por cursor")
    public NotificationPageResponse list(
            @AuthenticationPrincipal User user,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        return notificationService.list(user, cursor, size);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Retorna a contagem de notificações não lidas do usuário logado")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal User user) {
        return notificationService.unreadCount(user);
    }

    @PatchMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Marca uma notificação informativa como lida")
    public void markRead(@PathVariable UUID id, @AuthenticationPrincipal User user) {
        notificationService.markInformationalRead(id, user);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Marca todas as notificações informativas não lidas do usuário como lidas")
    public void markAllRead(@AuthenticationPrincipal User user) {
        notificationService.markAllInformationalRead(user);
    }
}
