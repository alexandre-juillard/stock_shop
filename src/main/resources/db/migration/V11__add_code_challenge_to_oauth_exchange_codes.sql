-- =========================================================
-- V11 : code d'échange OAuth2 lié à l'app qui a démarré la connexion (PKCE)
-- L'app mobile transmet l'empreinte SHA-256 (base64url, 43 caractères) d'un
-- secret aléatoire au démarrage du flux Google, puis présente ce secret pour
-- échanger le code reçu par deep link. Une application tierce qui intercepte
-- le deep link ne peut donc pas utiliser le code.
-- Les codes déjà émis (durée de vie de 2 minutes) ne peuvent pas recevoir de
-- challenge : la table est vidée (TRUNCATE, aucune table ne la référence).
-- =========================================================

TRUNCATE TABLE oauth_exchange_codes;

ALTER TABLE oauth_exchange_codes
    ADD COLUMN code_challenge VARCHAR(43) NOT NULL;
