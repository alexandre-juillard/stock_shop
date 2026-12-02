-- Catégorie par défaut ("Sans catégorie") : une par utilisateur, non supprimable. Elle reçoit les
-- produits créés sans catégorie et ceux d'une catégorie supprimée (plus de suppression en cascade).
ALTER TABLE categories ADD COLUMN is_default BOOLEAN NOT NULL DEFAULT FALSE;

CREATE UNIQUE INDEX uq_categories_default_per_user ON categories (user_id) WHERE is_default;

-- Comptes existants : on réutilise une catégorie déjà nommée ainsi, sinon on la crée.
UPDATE categories c
SET is_default = TRUE
WHERE c.id = (
    SELECT c2.id FROM categories c2
    JOIN users u ON u.id = c2.user_id
    WHERE c2.user_id = c.user_id
      AND lower(c2.name) = CASE WHEN u.preferred_locale LIKE 'en%' THEN 'uncategorized' ELSE 'sans catégorie' END
    ORDER BY c2.created_at
    LIMIT 1
);

INSERT INTO categories (id, user_id, name, color, is_default)
SELECT gen_random_uuid(),
       u.id,
       CASE WHEN u.preferred_locale LIKE 'en%' THEN 'Uncategorized' ELSE 'Sans catégorie' END,
       '#9E9E9E',
       TRUE
FROM users u
WHERE NOT EXISTS (SELECT 1 FROM categories c WHERE c.user_id = u.id AND c.is_default);
