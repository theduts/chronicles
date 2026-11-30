package com.chronicles.controller;

import com.chronicles.domain.User;
import com.chronicles.dto.notification.NotificationPageResponse;
import com.chronicles.dto.notification.UnreadCountResponse;
import com.chronicles.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Tag(name = "Notificações", description = "Endpoints para gerenciamento e consulta de notificações do usuário")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    @Operation(summary = "Lista as notificações visíveis do usuário logado")
    public NotificationPageResponse list(@AuthenticationPrincipal User user) {
        return notificationService.list(user);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Retorna a contagem de notificações não lidas do usuário logado")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal User user) {
        return notificationService.unreadCount(user);
    }
}
