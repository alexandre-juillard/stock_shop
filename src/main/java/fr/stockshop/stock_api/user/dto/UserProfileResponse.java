package fr.stockshop.stock_api.user.dto;

import java.util.UUID;

public record UserProfileResponse(
    UUID id,
    String email,
    String firstName,
    String lastName,
    String avatarUrl,
    String theme,
    int expirationAlertDays,
    // false pour un compte créé via Google sans mot de passe : l'app ne le demande pas alors.
    boolean hasPassword) {}
