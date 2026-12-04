-- Les adresses email sont désormais toujours enregistrées sans espaces et en minuscules (voir
-- EmailNormalizer) : une même boîte mail ne peut plus correspondre à deux comptes. Cette
-- migration met les comptes existants au même format. Elle échoue (contrainte uq_users_email)
-- si deux comptes ne diffèrent que par la casse : il faut alors en fusionner ou supprimer un.
UPDATE users
SET email = LOWER(TRIM(email))
WHERE email <> LOWER(TRIM(email));

UPDATE oauth_accounts
SET provider_email = LOWER(TRIM(provider_email))
WHERE provider_email <> LOWER(TRIM(provider_email));
